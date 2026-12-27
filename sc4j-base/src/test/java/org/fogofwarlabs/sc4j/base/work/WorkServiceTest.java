package org.fogofwarlabs.sc4j.base.work;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Checks that the shutdown of the JVM closes a work service whose close on shutdown was asked, and that a closed service keeps nothing open.
 */
final class WorkServiceTest {
    private static final @NotNull String READY_LINE = "ready";
    private static final @NotNull String STOPPED_LINE = "stopped";
    private static final @NotNull String JAVA_HOME_PROPERTY = "java.home";
    private static final @NotNull String CLASS_PATH_PROPERTY = "java.class.path";
    private static final long PROCESS_SECONDS = 60L;

    /**
     * Runs a work service whose close on shutdown is asked twice, with a blocking task that waits until it is interrupted, then lets the JVM
     * exit: prints {@value #READY_LINE} once the task runs and {@value #STOPPED_LINE} when the close of the shutdown interrupts it.
     */
    static final class ShutdownProgram {
        public static void main(@NotNull String @NotNull [] arguments) throws InterruptedException {
            WorkService service = WorkService.create(WorkSettings.createDefault());
            CountDownLatch started = new CountDownLatch(1);

            service.getRoot().getBlocking().execute("waiter", () -> {
                started.countDown();

                try {
                    Thread.sleep(Duration.ofMinutes(1));
                } catch (InterruptedException exception) {
                    System.out.println(STOPPED_LINE);
                    System.out.flush();
                }
            });

            service.closeOnShutdown();
            service.closeOnShutdown();

            started.await();
            System.out.println(READY_LINE);
            System.out.flush();
        }
    }


    @Test
    void close_on_shutdown_should_close_the_service_once_when_the_jvm_exits() throws IOException, InterruptedException {
        Path java = Path.of(System.getProperty(JAVA_HOME_PROPERTY), "bin", "java");
        Process process = new ProcessBuilder(java.toString(), "-cp", System.getProperty(CLASS_PATH_PROPERTY), ShutdownProgram.class.getName())
                .redirectErrorStream(true)
                .start();

        process.getOutputStream().close();

        Assertions.assertTrue(process.waitFor(PROCESS_SECONDS, TimeUnit.SECONDS), "the program exits");

        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);

        Assertions.assertEquals(0, process.exitValue(), output);
        Assertions.assertEquals(List.of(READY_LINE, STOPPED_LINE), output.lines().toList(), output);
    }

    @Test
    void close_should_close_the_root_scope_after_close_on_shutdown() {
        WorkService service = WorkService.create(WorkSettings.createDefault());

        service.closeOnShutdown();
        service.close();

        Assertions.assertTrue(service.getRoot().isClosed());
        Assertions.assertThrows(IllegalStateException.class, () -> service.getRoot().openChild("late"));
    }
}
