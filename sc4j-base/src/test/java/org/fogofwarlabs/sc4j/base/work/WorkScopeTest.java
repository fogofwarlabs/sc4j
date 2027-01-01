package org.fogofwarlabs.sc4j.base.work;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.LockSupport;

/**
 * Checks that a work scope stops what it started at its close: children first, queued tasks cancelled, blocking tasks interrupted, background
 * and durable tasks left to end.
 */
final class WorkScopeTest {
    private static final @NotNull Duration STOP_TIMEOUT = Duration.ofSeconds(2);
    private static final @NotNull Duration RUN_TIME = Duration.ofMillis(200);
    private static final long WAIT_SECONDS = 5L;
    private static final int BACKGROUND_THREADS = 2;
    private static final int COMPUTE_THREADS = 2;

    private final @NotNull WorkService service;

    WorkScopeTest() {
        this.service = WorkService.create(new WorkSettings.Builder().setBackgroundThreads(BACKGROUND_THREADS).setComputeThreads(COMPUTE_THREADS)
                                                                    .setStopTimeout(STOP_TIMEOUT).build());
    }

    @AfterEach
    void closeService() {
        this.service.close();
    }

    @Test
    void open_child_should_name_the_child_by_its_path() {
        WorkScope child = this.service.getRoot().openChild("mod").openChild("client");

        Assertions.assertEquals("process/mod/client", child.getName());
    }

    @Test
    void close_should_interrupt_running_blocking_tasks() throws InterruptedException {
        WorkScope scope = this.service.getRoot().openChild("game");
        CountDownLatch started = new CountDownLatch(1);
        AtomicBoolean interrupted = new AtomicBoolean();
        CompletableFuture<Object> future = scope.getBlocking().submit("sleeper", () -> {
            started.countDown();

            try {
                Thread.sleep(Duration.ofMinutes(1));
            } catch (InterruptedException exception) {
                interrupted.set(true);
            }

            return null;
        });

        Assertions.assertTrue(started.await(WAIT_SECONDS, TimeUnit.SECONDS));

        scope.close();

        Assertions.assertTrue(interrupted.get());
        Assertions.assertTrue(future.isCancelled());
        Assertions.assertTrue(scope.isClosed());
    }

    @Test
    void close_should_cancel_queued_background_tasks_without_interrupting_running_ones() throws InterruptedException {
        WorkScope scope = this.service.getRoot().openChild("loader");
        WorkLane serial = scope.getBackground().createSerial("images");
        CountDownLatch started = new CountDownLatch(1);
        AtomicBoolean interrupted = new AtomicBoolean();
        AtomicBoolean queuedRan = new AtomicBoolean();

        serial.execute("running", () -> {
            started.countDown();
            LockSupport.parkNanos(RUN_TIME.toNanos());
            interrupted.set(Thread.currentThread().isInterrupted());
        });

        CompletableFuture<Object> queued = serial.submit("queued", () -> {
            queuedRan.set(true);

            return null;
        });

        Assertions.assertTrue(started.await(WAIT_SECONDS, TimeUnit.SECONDS));

        scope.close();

        Assertions.assertFalse(interrupted.get());
        Assertions.assertFalse(queuedRan.get());
        Assertions.assertTrue(queued.isCancelled());
    }

    @Test
    void close_should_wait_for_durable_tasks() {
        WorkScope scope = this.service.getRoot().openChild("game");
        AtomicBoolean written = new AtomicBoolean();

        scope.getBlocking().executeDurable("dump", () -> {
            LockSupport.parkNanos(RUN_TIME.toNanos());
            written.set(!Thread.currentThread().isInterrupted());
        });

        scope.close();

        Assertions.assertTrue(written.get());
    }

    @Test
    void close_should_close_children_in_reverse_open_order() {
        WorkScope scope = this.service.getRoot().openChild("client");
        List<String> closed = new CopyOnWriteArrayList<>();

        for (String name : List.of("first", "second", "third")) {
            WorkScope child = scope.openChild(name);

            child.getBlocking().executeDurable(name, () -> {
                while (!child.isClosed()) {
                    LockSupport.parkNanos(Duration.ofMillis(1).toNanos());
                }

                closed.add(name);
            });
        }

        scope.close();

        Assertions.assertEquals(List.of("third", "second", "first"), closed);
    }

    @Test
    void close_should_leave_the_parent_open() {
        WorkScope parent = this.service.getRoot().openChild("mod");
        WorkScope child = parent.openChild("game");

        child.close();

        Assertions.assertFalse(parent.isClosed());
        Assertions.assertDoesNotThrow(() -> parent.openChild("next").close());
    }

    @Test
    void closed_scope_refuses_tasks_children_and_threads() {
        WorkScope scope = this.service.getRoot().openChild("closed");

        scope.close();

        Assertions.assertThrows(IllegalStateException.class, () -> scope.getBlocking().execute("late", () -> {
        }));
        Assertions.assertThrows(RejectedExecutionException.class, () -> scope.getBlocking().execute(() -> {
        }));
        Assertions.assertThrows(IllegalStateException.class, () -> scope.openChild("late"));
        Assertions.assertThrows(IllegalStateException.class, () -> scope.startThread(ThreadSpec.named("late"), () -> {
        }));
    }

    @Test
    void close_should_stop_service_threads() throws InterruptedException {
        WorkScope scope = this.service.getRoot().openChild("network");
        ServiceThread thread = scope.startThread(ThreadSpec.named("pump"), () -> {
            try {
                Thread.sleep(Duration.ofMinutes(1));
            } catch (InterruptedException exception) {
                // The scope's close interrupts the thread.
            }
        });

        scope.close();

        Assertions.assertTrue(thread.isStopRequested());
        Assertions.assertTrue(thread.join(STOP_TIMEOUT));
        Assertions.assertFalse(thread.isAlive());
    }
}
