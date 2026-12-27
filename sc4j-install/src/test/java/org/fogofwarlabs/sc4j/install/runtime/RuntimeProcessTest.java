package org.fogofwarlabs.sc4j.install.runtime;

import org.fogofwarlabs.sc4j.base.system.OperatingSystemUtils;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.base.work.WorkService;
import org.fogofwarlabs.sc4j.base.work.WorkSettings;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Checks that the close of the scope a runtime process was started in stops reading its output at once and leaves the runtime running.
 */
final class RuntimeProcessTest {
    private static final @NotNull String READY_LINE = "ready";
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


    private final @NotNull WorkService service;

    RuntimeProcessTest() {
        this.service = WorkService.create(WorkSettings.builder().setStopTimeout(STOP_TIMEOUT).build());
    }

    @AfterEach
    void closeService() {
        this.service.close();
    }

    @Test
    void closing_the_parent_scope_stops_reading_the_output_of_a_running_runtime() throws IOException, InterruptedException {
        List<Path> classPath = new ArrayList<>();

        for (String entry : System.getProperty("java.class.path").split(File.pathSeparator)) {
            classPath.add(Path.of(entry));
        }

        boolean windows = OperatingSystemUtils.isCurrentSystemWindows();
        ClasspathRuntimeProgram program = ClasspathRuntimeProgram.create(RuntimeProgram.getCurrentJavaHome(), windows, List.of(),
                                                                         classPath, IdleProgram.class.getName());
        WorkScope parent = this.service.getRoot().openChild("launcher");
        CountDownLatch ready = new CountDownLatch(1);
        AtomicBoolean exited = new AtomicBoolean();
        RuntimeProcess runtime = RuntimeProcess.start(new RuntimeCommand.Builder(program).build(), parent, new RuntimeListener() {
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
}
