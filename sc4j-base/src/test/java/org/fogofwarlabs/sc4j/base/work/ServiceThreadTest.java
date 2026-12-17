package org.fogofwarlabs.sc4j.base.work;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Checks the dedicated threads and loops of a work scope: names, priority, bound state, failed steps and the stop.
 */
final class ServiceThreadTest {
    private static final @NotNull Duration PERIOD = Duration.ofMillis(1);
    private static final @NotNull Duration WAIT = Duration.ofSeconds(10);
    private static final int STEPS = 5;

    private final @NotNull WorkService service;

    ServiceThreadTest() {
        this.service = WorkService.create(WorkSettings.createDefault());
    }

    @AfterEach
    void closeService() {
        this.service.close();
    }

    @Test
    void start_thread_should_use_the_spec_and_attach_the_binding_around_the_body() throws InterruptedException {
        List<String> events = new CopyOnWriteArrayList<>();
        ThreadBinding binding = new ThreadBinding() {
            @Override
            public void attach() {
                events.add("attach " + Thread.currentThread().getName());
            }

            @Override
            public void detach() {
                events.add("detach");
            }
        };
        ThreadSpec spec = ThreadSpec.named("hd-image-upload").withPriority(WorkPriority.MINIMUM).withBinding(binding).withNumbering();
        ServiceThread thread = this.service.getRoot().startThread(spec, () -> {
            Thread current = Thread.currentThread();

            events.add("body " + current.isDaemon() + " " + current.getPriority());
        });

        Assertions.assertTrue(thread.join(WAIT));
        Assertions.assertEquals("hd-image-upload-1", thread.getName());
        Assertions.assertEquals(List.of("attach hd-image-upload-1", "body true " + WorkPriority.MINIMUM.getValue(), "detach"), events);
    }

    @Test
    void start_loop_should_go_on_after_a_failed_step_until_stopped() throws InterruptedException {
        AtomicInteger steps = new AtomicInteger();
        CountDownLatch stepped = new CountDownLatch(STEPS);
        ServiceThread loop = this.service.getRoot().startLoop(ThreadSpec.named("lan-network"), PERIOD, () -> {
            stepped.countDown();

            if (steps.incrementAndGet() == 1) {
                throw Exceptions.newIllegalStateException("The first step fails.");
            }
        });

        Assertions.assertTrue(stepped.await(WAIT.toSeconds(), TimeUnit.SECONDS));

        loop.stop();

        Assertions.assertFalse(loop.isAlive());
        Assertions.assertTrue(loop.isStopRequested());
    }

    @Test
    void start_loop_should_end_when_a_step_is_interrupted() throws InterruptedException {
        ServiceThread loop = this.service.getRoot().startLoop(ThreadSpec.named("watchdog"), PERIOD, () -> {
            throw new InterruptedException();
        });

        Assertions.assertTrue(loop.join(WAIT));
        Assertions.assertFalse(loop.isStopRequested());
    }

    @Test
    void step_loops_should_run_one_step_of_each_loop_of_the_direct_service() {
        try (DirectWorkService direct = new DirectWorkService()) {
            AtomicInteger first = new AtomicInteger();
            AtomicInteger second = new AtomicInteger();
            ServiceThread firstLoop = direct.getRoot().startLoop(ThreadSpec.named("first"), PERIOD, first::incrementAndGet);

            direct.getRoot().startLoop(ThreadSpec.named("second"), PERIOD, second::incrementAndGet);

            direct.stepLoops();
            direct.stepLoops();
            firstLoop.stop();
            direct.stepLoops();

            Assertions.assertEquals(2, first.get());
            Assertions.assertEquals(3, second.get());
            Assertions.assertFalse(firstLoop.isAlive());
        }
    }
}
