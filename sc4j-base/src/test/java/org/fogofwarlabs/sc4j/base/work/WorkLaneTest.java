package org.fogofwarlabs.sc4j.base.work;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;

/**
 * Checks the tasks of a work lane: their futures and labels, the order and limit of its views and its scheduled tasks.
 */
final class WorkLaneTest {
    private static final int TASK_COUNT = 24;
    private static final int PERMITS = 2;
    private static final int BACKGROUND_THREADS = 4;
    private static final int COMPUTE_THREADS = 2;
    private static final long WAIT_SECONDS = 10L;
    private static final @NotNull Duration TASK_TIME = Duration.ofMillis(2);
    private static final @NotNull Duration PERIOD = Duration.ofMillis(100);

    private final @NotNull WorkService service;

    WorkLaneTest() {
        this.service = WorkService.create(new WorkSettings.Builder().setBackgroundThreads(BACKGROUND_THREADS).setComputeThreads(COMPUTE_THREADS)
                                                                    .build());
    }

    @AfterEach
    void closeService() {
        this.service.close();
    }

    @Test
    void submit_should_put_the_failure_into_the_future() {
        WorkScope scope = new DirectWorkService().getRoot();
        CompletableFuture<Object> future = scope.getBlocking().submit("failing", () -> {
            throw Exceptions.newIOException("The file is missing.");
        });

        ExecutionException exception = Assertions.assertThrows(ExecutionException.class, future::get);

        Assertions.assertEquals("The file is missing.", exception.getCause().getMessage());
    }

    @Test
    void supply_should_name_the_blocking_thread_by_the_label() throws Exception {
        CompletableFuture<String> name = this.service.getRoot().getBlocking().supply("firewall-check", () -> Thread.currentThread().getName());

        Assertions.assertEquals("firewall-check", name.get(WAIT_SECONDS, TimeUnit.SECONDS));
    }

    @Test
    void create_serial_should_run_one_task_at_a_time_in_order() throws Exception {
        WorkLane serial = this.service.getRoot().getBackground().createSerial("portrait");
        List<Integer> order = new CopyOnWriteArrayList<>();
        AtomicInteger running = new AtomicInteger();
        AtomicInteger mostRunning = new AtomicInteger();
        List<CompletableFuture<Object>> futures = new ArrayList<>();

        for (int index = 0; index < TASK_COUNT; index++) {
            int taskIndex = index;

            futures.add(serial.submit("portrait", () -> {
                mostRunning.accumulateAndGet(running.incrementAndGet(), Math::max);
                LockSupport.parkNanos(TASK_TIME.toNanos());
                order.add(taskIndex);
                running.decrementAndGet();

                return null;
            }));
        }

        CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new)).get(WAIT_SECONDS, TimeUnit.SECONDS);

        List<Integer> expected = new ArrayList<>();

        for (int index = 0; index < TASK_COUNT; index++) {
            expected.add(index);
        }

        Assertions.assertEquals(expected, order);
        Assertions.assertEquals(1, mostRunning.get());
    }

    @Test
    void create_limited_should_run_at_most_its_permits_at_a_time() throws Exception {
        WorkLane limited = this.service.getRoot().getBackground().createLimited("hd-images", PERMITS);
        AtomicInteger running = new AtomicInteger();
        AtomicInteger mostRunning = new AtomicInteger();
        List<CompletableFuture<Object>> futures = new ArrayList<>();

        for (int index = 0; index < TASK_COUNT; index++) {
            futures.add(limited.submit("hd-image", () -> {
                mostRunning.accumulateAndGet(running.incrementAndGet(), Math::max);
                LockSupport.parkNanos(TASK_TIME.toNanos());
                running.decrementAndGet();

                return null;
            }));
        }

        CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new)).get(WAIT_SECONDS, TimeUnit.SECONDS);

        Assertions.assertTrue(mostRunning.get() <= PERMITS, "at most " + PERMITS + " tasks ran at a time, not " + mostRunning.get());
    }

    @Test
    void get_parallelism_should_give_the_pool_threads_or_the_smaller_limit() {
        WorkScope root = this.service.getRoot();

        Assertions.assertEquals(BACKGROUND_THREADS, root.getBackground().getParallelism());
        Assertions.assertEquals(PERMITS, root.getBackground().createLimited("hd-images", PERMITS).getParallelism());
        Assertions.assertEquals(BACKGROUND_THREADS, root.getBackground().createLimited("wide", BACKGROUND_THREADS + 1).getParallelism());
        Assertions.assertEquals(1, root.getBackground().createSerial("portrait").getParallelism());
        Assertions.assertEquals(Integer.MAX_VALUE, root.getBlocking().getParallelism());
    }

    @Test
    void schedule_repeating_should_run_after_each_delay_until_cancelled() {
        DirectWorkService direct = new DirectWorkService();
        AtomicInteger runs = new AtomicInteger();
        ScheduledWork work = direct.getRoot().getBlocking().scheduleRepeating("discovery", Duration.ZERO, PERIOD, runs::incrementAndGet);

        direct.advance(Duration.ZERO);

        Assertions.assertEquals(1, runs.get());

        direct.advance(PERIOD.multipliedBy(3));

        Assertions.assertEquals(4, runs.get());

        work.cancel();
        direct.advance(PERIOD.multipliedBy(3));

        Assertions.assertEquals(4, runs.get());
        Assertions.assertTrue(work.isCancelled());
    }

    @Test
    void schedule_should_not_run_tasks_of_a_closed_scope() {
        DirectWorkService direct = new DirectWorkService();
        WorkScope scope = direct.getRoot().openChild("lobby");
        AtomicInteger runs = new AtomicInteger();

        scope.getBlocking().schedule("announce", PERIOD, runs::incrementAndGet);
        scope.close();
        direct.advance(PERIOD);

        Assertions.assertEquals(0, runs.get());
    }

    @Test
    void open_group_should_cancel_unfinished_tasks_at_its_close() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CompletableFuture<Object> slow;
        CompletableFuture<Integer> fast;

        try (TaskGroup group = this.service.getRoot().getBlocking().openGroup("port-mapping-search")) {
            fast = group.fork(() -> 1);
            slow = group.fork(() -> {
                started.countDown();
                Thread.sleep(Duration.ofMinutes(1));

                return null;
            });

            Assertions.assertTrue(started.await(WAIT_SECONDS, TimeUnit.SECONDS));
            Assertions.assertFalse(group.join(PERIOD));
        }

        Assertions.assertEquals(1, fast.get());
        Assertions.assertTrue(slow.isCancelled());
    }
}
