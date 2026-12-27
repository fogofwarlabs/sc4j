package org.fogofwarlabs.sc4j.base.work;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Checks that a dedicated executor runs its calls on its own thread, inline from that thread, keeps the caller's interrupt flag and waits for its
 * thread at the close.
 */
final class DedicatedExecutorTest {
    private static final long STACK_SIZE = 64L * 1024 * 1024;

    private final @NotNull WorkService service;

    DedicatedExecutorTest() {
        this.service = WorkService.create(WorkSettings.createDefault());
    }

    @AfterEach
    void closeService() {
        this.service.close();
    }

    @Test
    void call_should_run_on_the_executor_thread_and_inline_from_it() {
        ThreadSpec spec = ThreadSpec.named("script-machine").withNumbering().withStackSize(STACK_SIZE);

        try (DedicatedExecutor executor = this.service.getRoot().startExecutor(spec)) {
            String name = executor.call(() -> executor.call(() -> Thread.currentThread().getName()));

            Assertions.assertEquals("script-machine-1", name);
            Assertions.assertFalse(executor.isCurrentThread());
        }
    }

    @Test
    void call_should_rethrow_the_task_failure() {
        try (DedicatedExecutor executor = this.service.getRoot().startExecutor(ThreadSpec.named("failing"))) {
            IOException failure = Assertions.assertThrows(IOException.class, () -> executor.call(() -> {
                throw Exceptions.newIOException("The store is broken.");
            }));

            Assertions.assertEquals("The store is broken.", failure.getMessage());
        }
    }

    @Test
    void call_should_keep_the_interrupt_flag_of_the_caller() {
        try (DedicatedExecutor executor = this.service.getRoot().startExecutor(ThreadSpec.named("interrupted"))) {
            Thread.currentThread().interrupt();

            int result = executor.call(() -> 1);

            Assertions.assertEquals(1, result);
            Assertions.assertTrue(Thread.interrupted());
        }
    }

    @Test
    void close_should_run_the_tasks_given_before_it_wait_for_the_thread_and_refuse_later_ones() {
        DedicatedExecutor executor = this.service.getRoot().startExecutor(ThreadSpec.named("closing"));
        AtomicBoolean ran = new AtomicBoolean();

        executor.execute(() -> ran.set(true));
        executor.close();

        Assertions.assertFalse(executor.getThread().isAlive());
        Assertions.assertTrue(ran.get());
        Assertions.assertThrows(IllegalStateException.class, () -> executor.execute(() -> {
        }));
    }

    @Test
    void close_should_not_wait_when_called_from_the_executor_thread() throws InterruptedException {
        DedicatedExecutor executor = this.service.getRoot().startExecutor(ThreadSpec.named("self-closing"));

        executor.call(() -> {
            executor.close();

            return null;
        });

        Assertions.assertTrue(executor.getThread().join(Duration.ofSeconds(10)));
    }

    @Test
    void close_should_keep_the_interrupt_flag_of_the_caller() {
        DedicatedExecutor executor = this.service.getRoot().startExecutor(ThreadSpec.named("interrupted-closing"));

        Thread.currentThread().interrupt();
        executor.close();

        Assertions.assertTrue(Thread.interrupted());
        Assertions.assertFalse(executor.getThread().isAlive());
    }
}
