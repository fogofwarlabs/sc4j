package org.fogofwarlabs.sc4j.install.runtime;

import org.fogofwarlabs.sc4j.base.system.OperatingSystemUtils;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.base.work.WorkService;
import org.fogofwarlabs.sc4j.base.work.WorkSettings;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Checks that the close of the scope a runtime process was started in stops reading its output at once and leaves the runtime running, and that
 * its output is read in the encoding the runtime writes.
 */
final class RuntimeProcessTest {
    private static final @NotNull String READY_LINE = "ready";
    /**
     * A line with characters that the code page of a Windows system outside Korea lacks.
     */
    private static final @NotNull String KOREAN_LINE = "\uc9c0\ub3c4";
    private static final @NotNull Duration STOP_TIMEOUT = Duration.ofSeconds(10);
    private static final @NotNull Duration CLOSE_LIMIT = Duration.ofSeconds(5);
    private static final long WAIT_SECONDS = 60L;

    /**
     * The program the test starts: prints {@value #READY_LINE}, then waits a minute.
     */
    static final class IdleProgram {
        public static void main(@NotNull String @NotNull [] arguments) throws InterruptedException {
            System.out.println(READY_LINE);
            System.out.flush();
            Thread.sleep(Duration.ofMinutes(1));
        }
    }

    /**
     * The program the test starts: prints {@link #KOREAN_LINE} in UTF-8 as the runtime does on Windows.
     */
    static final class KoreanProgram {
        public static void main(@NotNull String @NotNull [] arguments) {
            new PrintStream(new FileOutputStream(FileDescriptor.out), true, StandardCharsets.UTF_8).println(KOREAN_LINE);
        }
    }

    private static @NotNull RuntimeCommand createCommand(@NotNull Class<?> program) {
        boolean windows = OperatingSystemUtils.isCurrentSystemWindows();
        List<Path> classPath = new ArrayList<>();

        for (String entry : System.getProperty("java.class.path").split(File.pathSeparator)) {
            classPath.add(Path.of(entry));
        }

        return new RuntimeCommand.Builder(ClasspathRuntimeProgram.create(RuntimeProgram.getCurrentJavaHome(), windows, List.of(), classPath,
                                                                         program.getName())).build();
    }


    private final @NotNull WorkService service;

    RuntimeProcessTest() {
        this.service = WorkService.create(new WorkSettings.Builder().setStopTimeout(STOP_TIMEOUT).build());
    }

    @AfterEach
    void closeService() {
        this.service.close();
    }

    @Test
    void closing_the_parent_scope_stops_reading_the_output_of_a_running_runtime() throws IOException, InterruptedException {
        WorkScope parent = this.service.getRoot().openChild("launcher");
        CountDownLatch ready = new CountDownLatch(1);
        AtomicBoolean exited = new AtomicBoolean();
        RuntimeProcess runtime = RuntimeProcess.start(createCommand(IdleProgram.class), parent, new RuntimeListener() {
            @Override
            public void onOutput(@NotNull String line) {
                if (line.equals(READY_LINE)) {
                    ready.countDown();
                }
            }

            @Override
            public void onExit(int status) {
                exited.set(true);
            }
        });

        try {
            Assertions.assertTrue(ready.await(WAIT_SECONDS, TimeUnit.SECONDS), "the runtime prints its first line");

            long startNanos = System.nanoTime();

            parent.close();

            Duration closing = Duration.ofNanos(System.nanoTime() - startNanos);

            Assertions.assertTrue(closing.compareTo(CLOSE_LIMIT) < 0, "the close took " + closing.toMillis() + " ms");
            Assertions.assertFalse(exited.get(), "the listener receives no exit status");
            Assertions.assertFalse(runtime.waitFor(Duration.ZERO), "the runtime keeps running");

            runtime.stop();

            Assertions.assertTrue(runtime.waitFor(Duration.ofSeconds(WAIT_SECONDS)), "the stopped runtime ends");
        } finally {
            runtime.stop();
        }
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void the_output_of_a_runtime_is_read_as_utf_8_on_windows() throws IOException, InterruptedException {
        List<String> lines = new CopyOnWriteArrayList<>();
        CountDownLatch exited = new CountDownLatch(1);

        RuntimeProcess.start(createCommand(KoreanProgram.class), this.service.getRoot(), new RuntimeListener() {
            @Override
            public void onOutput(@NotNull String line) {
                lines.add(line);
            }

            @Override
            public void onExit(int status) {
                exited.countDown();
            }
        });

        Assertions.assertTrue(exited.await(WAIT_SECONDS, TimeUnit.SECONDS), "the runtime ends");
        Assertions.assertEquals(List.of(KOREAN_LINE), lines);
    }
}
