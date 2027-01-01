package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.game.tick.GameClock;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Tests that a {@link SimulationPacer} runs the ticks due at its tick rate, speed, owed time policy and untimed ticks.
 */
final class SimulationPacerTest {
    private static final int NOMINAL_MILLIS = 50;
    private static final int FAST_MILLIS = 20;
    private static final int SLOW_MILLIS = 84;
    private static final int ELAPSED_MILLIS = 100;
    private static final int DOUBLE_SPEED = 2;

    private static final int LIVE_MILLIS = 40;
    private static final int LIVE_TICKS_PER_UPDATE = 4;
    private static final long LAG_LIMIT_MILLIS = 200;
    private static final long WAIT_MILLIS = 200;
    private static final long STALL_MILLIS = 1000;
    private static final int LAG_TICKS = 3;

    private static final int UNPACED_TICKS_PER_UPDATE = 10;
    private static final int RUNNABLE_TICKS = 7;
    private static final int UNTIMED_TICKS_PER_UPDATE = 2;
    private static final int TIMED_TICKS = 3;

    private static final int SIXTY_TICKS_PER_SECOND = 60;
    private static final int THIRTY_TICKS_PER_SECOND = 30;
    private static final long SECOND_MILLIS = 1000L;
    private static final int SECOND_COUNT = 3;

    private static final int FILM_TICKS_PER_SECOND = 24;

    /**
     * Reports untimed ticks while the test sets {@link #untimed}.
     */
    private static final class SwitchedUntimedTicks implements UntimedTicks {
        private final int ticksPerUpdate;

        private boolean untimed;

        /**
         * Creates a {@link SwitchedUntimedTicks} instance with timed ticks.
         *
         * @param ticksPerUpdate the most untimed ticks one update runs
         */
        private SwitchedUntimedTicks(int ticksPerUpdate) {
            this.ticksPerUpdate = ticksPerUpdate;

            this.untimed = false;
        }

        /**
         * @return {@code true} if the game's next tick takes no time, {@code false} if it takes the time of the pacer's tick rate
         */
        @Override
        public boolean isNextTickUntimed() {
            return this.untimed;
        }

        /**
         * @return the most untimed ticks one update runs at normal speed, at least {@code 1}; at a higher speed the most is that many times the speed
         */
        @Override
        public int getTicksPerUpdate() {
            return this.ticksPerUpdate;
        }
    }

    @Test
    void a_tick_at_sixty_ticks_per_second_uses_its_share_of_the_period_in_microseconds() {
        SimulationPacer pacer = new SimulationPacer(TickRate.ofTicksPerSecond(SIXTY_TICKS_PER_SECOND));

        Assertions.assertEquals(1, pacer.update(17, () -> true));
        Assertions.assertEquals(17_000 - 16_666, pacer.getOwedMicroseconds(), "the first tick of the period uses 16 666 us");
        Assertions.assertEquals(0, pacer.update(16, () -> true), "the second tick of the period uses 16 667 us");
        Assertions.assertEquals(1, pacer.update(1, () -> true));
        Assertions.assertEquals(17_000 + 16_000 + 1_000 - 16_666 - 16_667, pacer.getOwedMicroseconds());
    }

    @Test
    void the_ticks_of_a_whole_number_of_ticks_per_second_use_exactly_one_second_per_second() {
        for (int ticksPerSecond : new int[]{SIXTY_TICKS_PER_SECOND, THIRTY_TICKS_PER_SECOND}) {
            SimulationPacer pacer = new SimulationPacer(TickRate.ofTicksPerSecond(ticksPerSecond));
            int ran = 0;

            for (long millisecond = 0; millisecond < SECOND_COUNT * SECOND_MILLIS; millisecond++) {
                ran += pacer.update(1, () -> true);
            }

            Assertions.assertEquals(SECOND_COUNT * ticksPerSecond, ran, ticksPerSecond + " ticks per second");
            Assertions.assertEquals(0, pacer.getOwedMicroseconds(), ticksPerSecond + " ticks per second");
        }

        SimulationPacer lagging = new SimulationPacer(TickRate.ofTicksPerSecond(THIRTY_TICKS_PER_SECOND), THIRTY_TICKS_PER_SECOND);

        lagging.setOwedTimePolicy(OwedTimePolicy.withinLagLimit(SECOND_MILLIS));

        Assertions.assertEquals(THIRTY_TICKS_PER_SECOND, lagging.update(SECOND_MILLIS, () -> true), "one update of a second runs thirty ticks");
        Assertions.assertEquals(0, lagging.getOwedMicroseconds());
    }

    @Test
    void the_tick_rate_may_change_at_run_time() {
        SimulationPacer pacer = new SimulationPacer(TickRate.ofMillis(NOMINAL_MILLIS));

        Assertions.assertEquals(ELAPSED_MILLIS / NOMINAL_MILLIS, pacer.update(ELAPSED_MILLIS, () -> true));

        pacer.setTickRate(TickRate.ofMillis(FAST_MILLIS));

        Assertions.assertEquals(TickRate.ofMillis(FAST_MILLIS), pacer.getTickRate());
        Assertions.assertEquals(ELAPSED_MILLIS / FAST_MILLIS, pacer.update(ELAPSED_MILLIS, () -> true));

        pacer.setSpeed(DOUBLE_SPEED);
        pacer.setTickRate(TickRate.ofMillis(SLOW_MILLIS));

        Assertions.assertEquals(DOUBLE_SPEED * ELAPSED_MILLIS / SLOW_MILLIS, pacer.update(ELAPSED_MILLIS, () -> true),
                                "the speed multiplies the current tick rate");
    }

    @Test
    void a_shorter_tick_rate_keeps_at_most_one_tick_of_pending_time() {
        SimulationPacer pacer = new SimulationPacer(TickRate.ofMillis(NOMINAL_MILLIS));

        Assertions.assertEquals(0, pacer.update(NOMINAL_MILLIS - 1, () -> true));

        pacer.setTickRate(TickRate.ofMillis(FAST_MILLIS));

        Assertions.assertEquals(1, pacer.update(0, () -> true), "the pending time is limited to one new tick duration");

        pacer.setPaused(true);

        Assertions.assertEquals(0, pacer.update(ELAPSED_MILLIS, () -> true));
    }

    @Test
    void a_pacer_following_a_game_clock_runs_the_ticks_after_a_speed_change_at_the_new_tick_rate() {
        GameClock clock = new GameClock(TickRate.ofMillis(NOMINAL_MILLIS));
        SimulationPacer pacer = new SimulationPacer(TickRate.ofMillis(SLOW_MILLIS));

        pacer.setGameClock(clock);

        Assertions.assertSame(clock, pacer.findGameClock());
        Assertions.assertEquals(TickRate.ofMillis(NOMINAL_MILLIS), pacer.getTickRate(), "the pacer applies the clock's tick rate");

        int ran = pacer.update(ELAPSED_MILLIS, () -> {
            clock.setTickRate(TickRate.ofMillis(FAST_MILLIS));

            return true;
        });

        Assertions.assertEquals(1 + (ELAPSED_MILLIS - NOMINAL_MILLIS) / FAST_MILLIS, ran,
                                "the ticks after the one that changed the speed run at the new tick rate within the same update");
        Assertions.assertEquals(TickRate.ofMillis(FAST_MILLIS), pacer.getTickRate());
        Assertions.assertEquals(TimeUnit.MILLISECONDS.toMicros((ELAPSED_MILLIS - NOMINAL_MILLIS) % FAST_MILLIS), pacer.getOwedMicroseconds());
    }

    @Test
    void a_pacer_following_a_game_clock_takes_a_change_made_between_updates() {
        GameClock clock = new GameClock(TickRate.ofMillis(NOMINAL_MILLIS));
        SimulationPacer pacer = new SimulationPacer(TickRate.ofMillis(NOMINAL_MILLIS));

        pacer.setGameClock(clock);
        clock.setTickRate(TickRate.ofMillis(SLOW_MILLIS));

        Assertions.assertEquals(ELAPSED_MILLIS / SLOW_MILLIS, pacer.update(ELAPSED_MILLIS, () -> true),
                                "a rewind or a restore changes the clock between updates");
        Assertions.assertEquals(TickRate.ofMillis(SLOW_MILLIS), pacer.getTickRate());

        pacer.setGameClock(null);
        clock.setTickRate(TickRate.ofMillis(FAST_MILLIS));
        pacer.update(ELAPSED_MILLIS, () -> true);

        Assertions.assertEquals(TickRate.ofMillis(SLOW_MILLIS), pacer.getTickRate(), "without a clock the pacer keeps its tick rate");
    }

    @Test
    void the_default_policy_drops_the_owed_time_of_a_tick_that_could_not_run_to_one_tick() {
        SimulationPacer pacer = new SimulationPacer(TickRate.ofMillis(LIVE_MILLIS));

        Assertions.assertSame(OwedTimePolicy.ONE_TICK, pacer.getOwedTimePolicy());
        Assertions.assertEquals(0, pacer.update(WAIT_MILLIS, () -> false));
        Assertions.assertEquals(TimeUnit.MILLISECONDS.toMicros(LIVE_MILLIS), pacer.getOwedMicroseconds());
        Assertions.assertEquals(1, pacer.update(0, () -> true));
    }

    @Test
    void a_lag_limit_policy_keeps_the_owed_time_until_it_exceeds_the_limit() {
        SimulationPacer pacer = new SimulationPacer(TickRate.ofMillis(LIVE_MILLIS), LIVE_TICKS_PER_UPDATE);

        pacer.setOwedTimePolicy(OwedTimePolicy.withinLagLimit(LAG_LIMIT_MILLIS));

        Assertions.assertEquals(ELAPSED_MILLIS / LIVE_MILLIS, pacer.update(ELAPSED_MILLIS, () -> true));
        Assertions.assertEquals(0, pacer.update(WAIT_MILLIS, () -> false), "the tick cannot run");
        Assertions.assertEquals(TimeUnit.MILLISECONDS.toMicros(ELAPSED_MILLIS % LIVE_MILLIS + WAIT_MILLIS),
                                pacer.getOwedMicroseconds(), "the time of the tick that could not run stays owed");
        Assertions.assertEquals(LIVE_TICKS_PER_UPDATE, pacer.update(0, () -> true), "the owed ticks catch up, at most the most per update");
        Assertions.assertEquals(1, pacer.update(0, () -> true));
        Assertions.assertEquals(1, pacer.update(STALL_MILLIS, () -> true), "owed time beyond the lag limit starts again at one tick");
        Assertions.assertEquals(0, pacer.getOwedMicroseconds());
        Assertions.assertThrows(IllegalArgumentException.class, () -> OwedTimePolicy.withinLagLimit(-1));
    }

    @Test
    void a_lag_ticks_policy_keeps_the_owed_time_up_to_its_ticks_at_the_current_tick_rate() {
        SimulationPacer pacer = new SimulationPacer(TickRate.ofMillis(LIVE_MILLIS));

        pacer.setOwedTimePolicy(OwedTimePolicy.withinLagTicks(LAG_TICKS));

        Assertions.assertEquals(0, pacer.update((long) LIVE_MILLIS * (LAG_TICKS + 1), () -> false), "the tick cannot run");
        Assertions.assertEquals(LAG_TICKS + 1, pacer.update(0, () -> true), "the owed ticks up to the lag limit catch up");
        Assertions.assertEquals(1, pacer.update((long) LIVE_MILLIS * (LAG_TICKS + 2), () -> true),
                                "owed time beyond the lag limit starts again at one tick");

        pacer.setTickRate(TickRate.ofMillis(FAST_MILLIS));

        Assertions.assertEquals(0, pacer.update((long) FAST_MILLIS * (LAG_TICKS + 1), () -> false));
        Assertions.assertEquals(LAG_TICKS + 1, pacer.update(0, () -> true), "the lag limit follows the tick rate");
        Assertions.assertThrows(IllegalArgumentException.class, () -> OwedTimePolicy.withinLagTicks(-1));
    }

    @Test
    void skip_tick_should_use_the_time_of_the_next_tick_without_running_it() {
        SimulationPacer pacer = new SimulationPacer(TickRate.ofMillis(LIVE_MILLIS));
        SimulationPacer periodic = new SimulationPacer(TickRate.ofTicksPerSecond(SIXTY_TICKS_PER_SECOND));

        pacer.setOwedTimePolicy(OwedTimePolicy.withinLagTicks(LAG_TICKS));

        Assertions.assertEquals(0, pacer.update(LIVE_MILLIS, () -> false), "a held tick stops the update");
        Assertions.assertEquals(TimeUnit.MILLISECONDS.toMicros(LIVE_MILLIS), pacer.getOwedMicroseconds(), "and keeps its time");

        pacer.skipTick();

        Assertions.assertEquals(0, pacer.getOwedMicroseconds(), "the skipped tick used its time");
        Assertions.assertEquals(0, pacer.update(LIVE_MILLIS - 1, () -> true), "the next tick runs one tick duration later");
        Assertions.assertEquals(1, pacer.update(1, () -> true));

        pacer.skipTick();

        Assertions.assertEquals(0, pacer.getOwedMicroseconds(), "a skip drops the owed time at least to none");

        periodic.skipTick();

        Assertions.assertEquals(0, periodic.update(16, () -> true), "the skipped tick took the first share of the period");
        Assertions.assertEquals(1, periodic.update(1, () -> true));
        Assertions.assertEquals(17_000 - 16_667, periodic.getOwedMicroseconds(), "the next tick uses the second share of the period");
    }

    @Test
    void skip_tick_should_do_nothing_while_the_pacer_is_held() {
        SimulationPacer pacer = new SimulationPacer(TickRate.ofTicksPerSecond(SIXTY_TICKS_PER_SECOND));
        long length = pacer.getNextTickMicroseconds();

        pacer.setHeld(true);
        pacer.grantTick();

        for (int tick = 0; tick < SIXTY_TICKS_PER_SECOND; tick++) {
            pacer.skipTick();

            Assertions.assertEquals(length, pacer.getNextTickMicroseconds());
        }

        Assertions.assertTrue(pacer.isTickGranted());
    }

    @Test
    void an_untimed_tick_runs_regardless_of_the_time_up_to_its_ticks_per_update_and_drops_the_owed_time() {
        SimulationPacer pacer = new SimulationPacer(TickRate.ofMillis(LIVE_MILLIS), LIVE_TICKS_PER_UPDATE);
        SwitchedUntimedTicks untimed = new SwitchedUntimedTicks(UNTIMED_TICKS_PER_UPDATE);
        int[] runs = {0};

        pacer.setOwedTimePolicy(OwedTimePolicy.withinLagLimit(LAG_LIMIT_MILLIS));
        pacer.setUntimedTicks(untimed);

        Assertions.assertSame(untimed, pacer.findUntimedTicks());
        Assertions.assertEquals(0, pacer.update(LIVE_MILLIS / 2, () -> true), "a timed tick does not run before its time is owed");

        untimed.untimed = true;

        Assertions.assertEquals(UNTIMED_TICKS_PER_UPDATE, pacer.update(0, () -> true), "untimed ticks run without time");
        Assertions.assertEquals(0, pacer.getOwedMicroseconds(), "an untimed update drops the owed time");
        Assertions.assertEquals(UNTIMED_TICKS_PER_UPDATE, pacer.update(STALL_MILLIS, () -> true), "elapsed time adds no untimed ticks");
        Assertions.assertEquals(0, pacer.update(0, () -> false), "an untimed tick that cannot run stops the update");

        untimed.untimed = false;

        Assertions.assertEquals(1, pacer.update(LIVE_MILLIS, () -> true), "the timed ticks start from no owed time");
        Assertions.assertEquals(TIMED_TICKS, pacer.update((long) LIVE_MILLIS * LIVE_TICKS_PER_UPDATE, () -> {
            untimed.untimed = ++runs[0] == TIMED_TICKS;

            return true;
        }), "a timed update stops before an untimed tick");
        Assertions.assertEquals(UNTIMED_TICKS_PER_UPDATE, pacer.update(0, () -> true));
        Assertions.assertThrows(IllegalArgumentException.class, () -> pacer.setUntimedTicks(new SwitchedUntimedTicks(0)));
    }

    @Test
    void an_unpaced_pacer_runs_ticks_until_one_cannot_run_or_the_most_per_update_ran() {
        SimulationPacer pacer = new SimulationPacer(TickRate.ofMillis(NOMINAL_MILLIS), UNPACED_TICKS_PER_UPDATE);
        int[] runs = {0};

        pacer.setUnpaced(true);

        Assertions.assertTrue(pacer.isUnpaced());
        Assertions.assertEquals(RUNNABLE_TICKS, pacer.update(0, () -> ++runs[0] <= RUNNABLE_TICKS), "the update stops at a tick that cannot run");
        Assertions.assertEquals(UNPACED_TICKS_PER_UPDATE, pacer.update(0, () -> true));
        Assertions.assertEquals(0, pacer.getOwedMicroseconds(), "an unpaced pacer adds no owed time");

        pacer.setUnpaced(false);

        Assertions.assertEquals(0, pacer.update(NOMINAL_MILLIS - 1, () -> true), "paced again from no owed time");
    }

    @Test
    void the_most_ticks_per_update_and_the_owed_time_change_at_run_time() {
        SimulationPacer pacer = new SimulationPacer(TickRate.ofMillis(LIVE_MILLIS));

        pacer.setOwedTimePolicy(OwedTimePolicy.withinLagLimit(LAG_LIMIT_MILLIS));
        pacer.setMaximumTicksPerUpdate(1);

        Assertions.assertEquals(1, pacer.getMaximumTicksPerUpdate());
        Assertions.assertEquals(1, pacer.update(ELAPSED_MILLIS, () -> true));
        Assertions.assertEquals(TimeUnit.MILLISECONDS.toMicros(ELAPSED_MILLIS - LIVE_MILLIS), pacer.getOwedMicroseconds());

        pacer.reset();

        Assertions.assertEquals(0, pacer.getOwedMicroseconds());
        Assertions.assertEquals(0, pacer.update(LIVE_MILLIS - 1, () -> true));
        Assertions.assertThrows(IllegalArgumentException.class, () -> pacer.setMaximumTicksPerUpdate(0));
    }

    @Test
    void update_should_run_one_granted_tick_when_held() {
        SimulationPacer pacer = new SimulationPacer(TickRate.ofMillis(LIVE_MILLIS));
        SwitchedUntimedTicks untimed = new SwitchedUntimedTicks(UNTIMED_TICKS_PER_UPDATE);

        untimed.untimed = true;

        Assertions.assertThrows(IllegalStateException.class, pacer::grantTick, "a tick cannot be granted while the pacer is not held");

        pacer.setHeld(true);
        pacer.setSpeed(DOUBLE_SPEED);

        Assertions.assertTrue(pacer.isHeld());
        Assertions.assertFalse(pacer.isTickRequested());
        Assertions.assertEquals(0, pacer.update(STALL_MILLIS, () -> true), "no tick runs without a grant");
        Assertions.assertTrue(pacer.isTickRequested());

        for (boolean unpaced : new boolean[]{false, true}) {
            pacer.setUnpaced(unpaced);
            pacer.setUntimedTicks(unpaced ? untimed : null);
            pacer.grantTick();
            pacer.reset();

            Assertions.assertTrue(pacer.isTickGranted());
            Assertions.assertFalse(pacer.isTickRequested());
            Assertions.assertEquals(1, pacer.update(STALL_MILLIS, () -> true));
            Assertions.assertFalse(pacer.isTickGranted());
            Assertions.assertTrue(pacer.isTickRequested());
            Assertions.assertEquals(0, pacer.update(STALL_MILLIS, () -> true));
        }

        Assertions.assertEquals(0, pacer.getOwedMicroseconds(), "a held pacer adds no owed time");
    }

    @Test
    void update_should_remove_the_grant_when_the_tick_does_not_run() {
        SimulationPacer pacer = new SimulationPacer(TickRate.ofMillis(LIVE_MILLIS));

        pacer.setHeld(true);
        pacer.setPaused(true);
        pacer.grantTick();

        Assertions.assertEquals(0, pacer.update(0, () -> Assertions.fail("a paused pacer runs no tick")));
        Assertions.assertFalse(pacer.isTickGranted());

        pacer.setPaused(false);
        pacer.grantTick();

        Assertions.assertEquals(0, pacer.update(0, () -> false));
        Assertions.assertFalse(pacer.isTickGranted());

        pacer.grantTick();

        Assertions.assertThrows(IllegalStateException.class, () -> pacer.update(0, () -> {
            throw Exceptions.newIllegalStateException("The tick fails.");
        }));
        Assertions.assertFalse(pacer.isTickGranted());
    }

    @Test
    void set_held_should_remove_the_owed_time_and_the_grant_when_the_value_changes() {
        SimulationPacer pacer = new SimulationPacer(TickRate.ofMillis(LIVE_MILLIS));

        pacer.setOwedTimePolicy(OwedTimePolicy.withinLagLimit(LAG_LIMIT_MILLIS));
        pacer.update(WAIT_MILLIS, () -> false);
        pacer.setHeld(true);
        pacer.grantTick();
        pacer.setHeld(true);

        Assertions.assertTrue(pacer.isTickGranted(), "a pacer that is held already keeps the grant");

        pacer.setHeld(false);

        Assertions.assertFalse(pacer.isTickGranted());
        Assertions.assertEquals(0, pacer.update(LIVE_MILLIS - 1, () -> true), "no time is owed after the hold");
        Assertions.assertEquals(1, pacer.update(1, () -> true));
    }

    @Test
    void revoke_tick_should_remove_the_grant() {
        SimulationPacer pacer = new SimulationPacer(TickRate.ofMillis(LIVE_MILLIS));

        pacer.setHeld(true);
        pacer.grantTick();
        pacer.revokeTick();

        Assertions.assertFalse(pacer.isTickGranted());
        Assertions.assertEquals(0, pacer.update(WAIT_MILLIS, () -> true));
        Assertions.assertTrue(pacer.isHeld());
    }

    @Test
    void a_tick_that_holds_the_pacer_ends_the_update() {
        SwitchedUntimedTicks untimed = new SwitchedUntimedTicks(UNTIMED_TICKS_PER_UPDATE);

        untimed.untimed = true;

        SimulationPacer paced = new SimulationPacer(TickRate.ofMillis(LIVE_MILLIS));
        SimulationPacer unpaced = new SimulationPacer(TickRate.ofMillis(LIVE_MILLIS));
        SimulationPacer untimedPacer = new SimulationPacer(TickRate.ofMillis(LIVE_MILLIS));

        paced.setOwedTimePolicy(OwedTimePolicy.withinLagLimit(LAG_LIMIT_MILLIS));
        unpaced.setUnpaced(true);
        untimedPacer.setUntimedTicks(untimed);

        for (SimulationPacer pacer : List.of(paced, unpaced, untimedPacer)) {
            Assertions.assertEquals(1, pacer.update(WAIT_MILLIS, () -> {
                pacer.setHeld(true);

                return true;
            }));
            Assertions.assertEquals(0, pacer.getOwedMicroseconds());
            Assertions.assertFalse(pacer.isTickRequested());
        }
    }

    @Test
    void get_next_tick_microseconds_should_use_the_tick_rate_of_the_game_clock() {
        GameClock clock = new GameClock(TickRate.ofTicksPerSecond(FILM_TICKS_PER_SECOND));
        SimulationPacer pacer = new SimulationPacer(TickRate.ofMillis(LIVE_MILLIS));
        SwitchedUntimedTicks untimed = new SwitchedUntimedTicks(UNTIMED_TICKS_PER_UPDATE);
        long total = 0L;

        pacer.setGameClock(clock);
        pacer.setHeld(true);

        for (int tick = 0; tick < FILM_TICKS_PER_SECOND; tick++) {
            total += pacer.getNextTickMicroseconds();

            pacer.grantTick();
            pacer.update(0, () -> true);
        }

        Assertions.assertEquals(TimeUnit.SECONDS.toMicros(1), total, "the ticks of one second take exactly one second");

        clock.setTickRate(TickRate.ofMillis(SLOW_MILLIS));
        pacer.setSpeed(DOUBLE_SPEED);

        Assertions.assertEquals(TimeUnit.MILLISECONDS.toMicros(SLOW_MILLIS), pacer.getNextTickMicroseconds(), "the speed has no effect");

        pacer.setUntimedTicks(untimed);

        untimed.untimed = true;

        Assertions.assertEquals(0, pacer.getNextTickMicroseconds());
    }
}
