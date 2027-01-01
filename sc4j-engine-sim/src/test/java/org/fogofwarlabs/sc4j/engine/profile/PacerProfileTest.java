package org.fogofwarlabs.sc4j.engine.profile;

import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Tests that a {@link PacerProfile} measures the ticks, the waits and the updates that fell behind of a {@link SimulationPacer}.
 */
final class PacerProfileTest {
    private static final @NotNull Duration REPORT_INTERVAL = Duration.ofSeconds(100);
    private static final int TICK_MILLIS = 10;
    private static final int MAXIMUM_TICKS_PER_UPDATE = 2;
    private static final long WAIT_MILLIS = 30L;
    private static final long ELAPSED_TICKS = 4L;
    private static final long TICK_WORK_NANOS = 100_000L;

    private static final long ELAPSED_LIMIT_MILLIS = 100L;
    private static final long ELAPSED_STEP_MILLIS = 7L;

    @Test
    void a_profiled_pacer_counts_the_ticks_that_ran_and_the_wait_for_a_tick_that_could_not_run() {
        long[] now = {0L};
        Profile profile = new Profile("test", REPORT_INTERVAL, () -> now[0]);
        ProfileSection update = profile.addSection("update");
        PacerProfile pacerProfile = new PacerProfile(profile, update);
        SimulationPacer pacer = new SimulationPacer(TickRate.ofMillis(TICK_MILLIS), MAXIMUM_TICKS_PER_UPDATE);
        boolean[] ready = {false};

        pacer.setObserver(pacerProfile);
        profile.startSession();

        profile.beginFrame();
        Assertions.assertEquals(0, pacer.update(TICK_MILLIS, () -> ready[0]), "the tick waits for its inputs");
        profile.endFrame();

        now[0] += TimeUnit.MILLISECONDS.toNanos(WAIT_MILLIS);
        ready[0] = true;

        profile.beginFrame();
        Assertions.assertEquals(MAXIMUM_TICKS_PER_UPDATE, pacer.update(TICK_MILLIS * ELAPSED_TICKS, () -> {
            now[0] += TICK_WORK_NANOS;

            return true;
        }));
        profile.endFrame();

        ProfileReport report = profile.endSession();

        Assertions.assertNotNull(report);

        CounterStatistics ticksRun = report.findCounter(PacerProfile.TICKS_RUN_COUNTER);
        CounterStatistics behind = report.findCounter(PacerProfile.BEHIND_COUNTER);
        CounterStatistics waiting = report.findCounter(PacerProfile.WAITING_COUNTER);

        Assertions.assertNotNull(ticksRun);
        Assertions.assertNotNull(behind);
        Assertions.assertNotNull(waiting);
        Assertions.assertEquals(MAXIMUM_TICKS_PER_UPDATE, ticksRun.getTotal());
        Assertions.assertEquals(1, behind.getTotal(), "the update ran its most ticks with time owed");
        Assertions.assertEquals(WAIT_MILLIS, waiting.getTotal());

        SectionStatistics ticks = report.findSection(PacerProfile.TICKS_SECTION);

        Assertions.assertNotNull(ticks);
        Assertions.assertEquals(MAXIMUM_TICKS_PER_UPDATE * TICK_WORK_NANOS, ticks.getTotalNanos());
        Assertions.assertEquals(MAXIMUM_TICKS_PER_UPDATE * TICK_WORK_NANOS, report.getTotal().getMaximumNanos(),
                                "the wait is no part of the frame that ends it");
        Assertions.assertEquals(Set.of(pacerProfile.getTicks()), report.getWorstFrameSections().keySet(), "the wait is no section of a frame");
        Assertions.assertSame(update, pacerProfile.getTicks().findParent());
        Assertions.assertEquals(TimeUnit.MILLISECONDS.toNanos(TICK_MILLIS), profile.getTickBudgetNanos());
    }

    @Test
    void a_profile_does_not_change_the_ticks_a_pacer_runs() {
        SimulationPacer measured = new SimulationPacer(TickRate.ofMillis(TICK_MILLIS));
        SimulationPacer plain = new SimulationPacer(TickRate.ofMillis(TICK_MILLIS));

        measured.setObserver(new PacerProfile(new Profile("test", REPORT_INTERVAL), null));

        for (long elapsed = 0; elapsed < ELAPSED_LIMIT_MILLIS; elapsed += ELAPSED_STEP_MILLIS) {
            Assertions.assertEquals(plain.update(elapsed, () -> true), measured.update(elapsed, () -> true));
            Assertions.assertEquals(plain.getOwedMicroseconds(), measured.getOwedMicroseconds());
        }
    }
}
