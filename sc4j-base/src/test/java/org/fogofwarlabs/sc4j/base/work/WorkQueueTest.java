package org.fogofwarlabs.sc4j.base.work;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Tests that a queue runs the tasks of its lanes on the thread that runs it, within the budget.
 */
final class WorkQueueTest {
    private static final @NotNull Duration NO_TIME = Duration.ZERO;
    private static final @NotNull Duration ENOUGH = Duration.ofMinutes(1L);
    private static final long WAIT_SECONDS = 10L;

    private final @NotNull WorkService service;
    private final @NotNull WorkQueue queue;
    private final @NotNull List<@NotNull String> ran;
    private final @NotNull Thread thread;

    WorkQueueTest() {
        this.service = WorkService.create(new WorkSettings.Builder().setBackgroundThreads(1).setComputeThreads(1).build());
        this.queue   = new WorkQueue();
        this.ran     = new ArrayList<>();
        this.thread  = Thread.currentThread();
    }

    @AfterEach
    void closeService() {
        this.service.close();
    }

    @Test
    void run_should_keep_the_order_on_the_calling_thread() {
        WorkLane lane = this.queue.getLane(this.service.getRoot());

        lane.execute(() -> this.ran.add("a " + (Thread.currentThread() == this.thread)));
        lane.execute(() -> this.ran.add("b"));

        Assertions.assertEquals(List.of(), this.ran);
        Assertions.assertFalse(this.queue.run(ENOUGH));
        Assertions.assertEquals(List.of("a true", "b"), this.ran);
        Assertions.assertFalse(this.queue.run(ENOUGH));
    }

    @Test
    void run_should_start_one_task_at_least_and_none_after_the_budget() {
        WorkLane lane = this.queue.getLane(this.service.getRoot());

        for (String name : List.of("a", "b", "c")) {
            lane.execute(() -> this.ran.add(name));
        }

        Assertions.assertTrue(this.queue.run(NO_TIME));
        Assertions.assertEquals(List.of("a"), this.ran);
        Assertions.assertTrue(this.queue.run(NO_TIME));
        Assertions.assertFalse(this.queue.run(NO_TIME));
        Assertions.assertEquals(List.of("a", "b", "c"), this.ran);
    }

    @Test
    void run_should_leave_a_task_queued_meanwhile_for_the_next_call() {
        WorkLane lane = this.queue.getLane(this.service.getRoot());

        lane.execute(() -> lane.execute(() -> this.ran.add("later")));

        Assertions.assertTrue(this.queue.run(ENOUGH));
        Assertions.assertEquals(List.of(), this.ran);
        Assertions.assertFalse(this.queue.run(ENOUGH));
        Assertions.assertEquals(List.of("later"), this.ran);
    }

    @Test
    void views_should_keep_the_budget() {
        WorkLane lane = this.queue.getLane(this.service.getRoot());

        for (WorkLane view : List.of(lane.createSerial("serial"), lane.createLimited("limited", 2))) {
            view.execute(() -> this.ran.add(view.getName()));
            view.execute(() -> this.ran.add(view.getName()));
        }

        Assertions.assertTrue(this.queue.run(NO_TIME));
        Assertions.assertEquals(List.of("serial"), this.ran);
        Assertions.assertFalse(this.queue.run(ENOUGH));
        Assertions.assertEquals(List.of("serial", "serial", "limited", "limited"), this.ran);
        Assertions.assertEquals(1, lane.getParallelism());
    }

    @Test
    void a_closed_scope_should_drop_its_tasks_only() {
        WorkScope scope = this.service.getRoot().openChild("scene");

        this.queue.getLane(scope).execute(() -> this.ran.add("scene"));
        this.queue.getLane(scope).executeDurable("save", () -> this.ran.add("save"));
        this.queue.getLane(this.service.getRoot()).execute(() -> this.ran.add("root"));
        scope.close();

        while (this.queue.run(ENOUGH)) {
            Thread.onSpinWait();
        }

        Assertions.assertEquals(List.of("root"), this.ran);
    }

    @Test
    void a_failing_task_should_not_stop_the_next_one() {
        WorkLane lane = this.queue.getLane(this.service.getRoot());
        CompletableFuture<Object> failed = lane.supply("failing", () -> {
            throw Exceptions.newIllegalStateException("The task is broken.");
        });

        lane.execute(() -> {
            throw Exceptions.newIllegalStateException("The task is broken.");
        });
        lane.execute(() -> this.ran.add("next"));
        this.queue.run(ENOUGH);

        Assertions.assertTrue(failed.isCompletedExceptionally());
        Assertions.assertEquals(List.of("next"), this.ran);
    }

    @Test
    void a_future_of_a_pool_should_continue_on_the_queue() throws Exception {
        CompletableFuture<String> loaded = this.service.getRoot().getBackground().supply("load", () -> "loaded");
        CompletableFuture<Void> shown = loaded.thenAcceptAsync(text -> this.ran.add(text + " " + (Thread.currentThread() == this.thread)),
                                                               this.queue.getLane(this.service.getRoot()));

        loaded.get(WAIT_SECONDS, TimeUnit.SECONDS);

        while (!shown.isDone()) {
            this.queue.run(ENOUGH);
            Thread.onSpinWait();
        }

        Assertions.assertEquals(List.of("loaded true"), this.ran);
    }
}
