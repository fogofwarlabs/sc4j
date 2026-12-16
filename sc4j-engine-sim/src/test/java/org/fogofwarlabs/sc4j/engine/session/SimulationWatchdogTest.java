package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.work.WorkService;
import org.fogofwarlabs.sc4j.base.work.WorkSettings;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Tests that the {@link SimulationWatchdog} runs the stall listener once per stalled tick on its own thread.
 */
final class SimulationWatchdogTest {
    private static final long STALL_MILLISECONDS = 50;
    private static final long CHECK_MILLISECONDS = 10;
    /**
     * The longest wait for the listener, far above the stall time.
     */
    private static final long LISTENER_TIMEOUT_SECONDS = 10;
    /**
     * The time a stalled tick stays open after its report, several check periods.
     */
    private static final long AFTER_REPORT_MILLISECONDS = 200;
    private static final long STALLED_TICK = 42;
    /**
     * A stall time no test tick reaches.
     */
    private static final long LONG_STALL_MILLISECONDS = 10_000;

    private @NotNull WorkService service;

    @BeforeEach
    void createService() {
        this.service = WorkService.create(WorkSettings.createDefault());
    }

    @AfterEach
    void closeService() {
        this.service.close();
    }

    @Test
    void a_stalled_tick_runs_the_listener_once_on_the_watchdog_thread() throws InterruptedException {
        CountDownLatch reported = new CountDownLatch(1);
        AtomicInteger calls = new AtomicInteger();
        String[] threadName = new String[1];

        try (SimulationWatchdog watchdog = new SimulationWatchdog(this.service.getRoot(), STALL_MILLISECONDS, CHECK_MILLISECONDS)) {
            watchdog.setStallListener(() -> {
                threadName[0] = Thread.currentThread().getName();
                calls.incrementAndGet();
                reported.countDown();
            });
            watchdog.begin(STALLED_TICK);

            Assertions.assertTrue(reported.await(LISTENER_TIMEOUT_SECONDS, TimeUnit.SECONDS));

            Thread.sleep(AFTER_REPORT_MILLISECONDS);
            watchdog.end();

            Assertions.assertEquals(1, calls.get(), "one report per stalled tick");
            Assertions.assertNotEquals(Thread.currentThread().getName(), threadName[0]);
        }
    }

    @Test
    void ticks_that_end_in_time_run_nothing() throws InterruptedException {
        AtomicInteger calls = new AtomicInteger();

        try (SimulationWatchdog watchdog = new SimulationWatchdog(this.service.getRoot(), LONG_STALL_MILLISECONDS, CHECK_MILLISECONDS)) {
            watchdog.setStallListener(calls::incrementAndGet);

            for (int tick = 0; tick < STALLED_TICK; tick++) {
                watchdog.begin(tick);
                watchdog.end();
            }

            Thread.sleep(AFTER_REPORT_MILLISECONDS);
        }

        Assertions.assertEquals(0, calls.get());
    }

    @Test
    void constructor_should_refuse_times_that_are_not_positive() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> new SimulationWatchdog(this.service.getRoot(), 0, CHECK_MILLISECONDS));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new SimulationWatchdog(this.service.getRoot(), STALL_MILLISECONDS, -1));
    }

    @Test
    void a_closed_watchdog_starts_no_thread() {
        SimulationWatchdog watchdog = new SimulationWatchdog(this.service.getRoot());

        watchdog.close();
        watchdog.begin(0);
        watchdog.end();
        watchdog.close();
    }
}
