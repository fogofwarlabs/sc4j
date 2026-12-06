package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.game.tick.GameClock;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that a {@link SimulationPacer} runs the ticks due at its current tick rate times its speed, that the tick rate changes at run time
 * without a burst, that a pacer following a game clock takes the clock's tick rate after every tick and at every update, that a paused pacer
 * runs no tick, that its owed time policy decides the owed time kept after an update and after a tick that could not run, that an unpaced pacer
 * runs ticks regardless of the time, and that the most ticks per update and the owed time can be changed and dropped at run time.
 */
final class SimulationPacerTest {
    private static final int NOMINAL_MILLISECONDS = 50;
    private static final int FAST_MILLISECONDS = 20;
    private static final int SLOW_MILLISECONDS = 84;
    private static final int ELAPSED_MILLISECONDS = 100;
    private static final int DOUBLE_SPEED = 2;

    private static final int LIVE_MILLISECONDS = 40;
    private static final int LIVE_TICKS_PER_UPDATE = 4;
    private static final long LAG_LIMIT_MILLISECONDS = 200;
    private static final long WAIT_MILLISECONDS = 200;
    private static final long STALL_MILLISECONDS = 1000;

    private static final int UNPACED_TICKS_PER_UPDATE = 10;
    private static final int RUNNABLE_TICKS = 7;

    @Test
    void the_tick_rate_may_change_at_run_time() {
        SimulationPacer pacer = new SimulationPacer(TickRate.ofMilliseconds(NOMINAL_MILLISECONDS));

        Assertions.assertEquals(ELAPSED_MILLISECONDS / NOMINAL_MILLISECONDS, pacer.update(ELAPSED_MILLISECONDS, () -> true));

        pacer.setTickRate(TickRate.ofMilliseconds(FAST_MILLISECONDS));

        Assertions.assertEquals(TickRate.ofMilliseconds(FAST_MILLISECONDS), pacer.getTickRate());
        Assertions.assertEquals(ELAPSED_MILLISECONDS / FAST_MILLISECONDS, pacer.update(ELAPSED_MILLISECONDS, () -> true));

        pacer.setSpeed(DOUBLE_SPEED);
        pacer.setTickRate(TickRate.ofMilliseconds(SLOW_MILLISECONDS));

        Assertions.assertEquals(DOUBLE_SPEED * ELAPSED_MILLISECONDS / SLOW_MILLISECONDS, pacer.update(ELAPSED_MILLISECONDS, () -> true),
                                "the speed multiplies the current tick rate");
    }

    @Test
    void a_shorter_tick_rate_keeps_at_most_one_tick_of_pending_time() {
        SimulationPacer pacer = new SimulationPacer(TickRate.ofMilliseconds(NOMINAL_MILLISECONDS));

        Assertions.assertEquals(0, pacer.update(NOMINAL_MILLISECONDS - 1, () -> true));

        pacer.setTickRate(TickRate.ofMilliseconds(FAST_MILLISECONDS));

        Assertions.assertEquals(1, pacer.update(0, () -> true), "the pending time is limited to one new tick duration");

        pacer.setPaused(true);

        Assertions.assertEquals(0, pacer.update(ELAPSED_MILLISECONDS, () -> true));
    }

    @Test
    void a_pacer_following_a_game_clock_runs_the_ticks_after_a_speed_change_at_the_new_tick_rate() {
        GameClock clock = new GameClock(TickRate.ofMilliseconds(NOMINAL_MILLISECONDS));
        SimulationPacer pacer = new SimulationPacer(TickRate.ofMilliseconds(SLOW_MILLISECONDS));

        pacer.setGameClock(clock);

        Assertions.assertSame(clock, pacer.getGameClock());
        Assertions.assertEquals(TickRate.ofMilliseconds(NOMINAL_MILLISECONDS), pacer.getTickRate(), "the pacer takes the clock's tick rate");

        int ran = pacer.update(ELAPSED_MILLISECONDS, () -> {
            clock.setTickRate(TickRate.ofMilliseconds(FAST_MILLISECONDS));

            return true;
        });

        Assertions.assertEquals(1 + (ELAPSED_MILLISECONDS - NOMINAL_MILLISECONDS) / FAST_MILLISECONDS, ran,
                                "the ticks after the one that changed the speed run at the new tick rate within the same update");
        Assertions.assertEquals(TickRate.ofMilliseconds(FAST_MILLISECONDS), pacer.getTickRate());
        Assertions.assertEquals((ELAPSED_MILLISECONDS - NOMINAL_MILLISECONDS) % FAST_MILLISECONDS, pacer.getOwedMilliseconds());
    }

    @Test
    void a_pacer_following_a_game_clock_takes_a_change_made_between_updates() {
        GameClock clock = new GameClock(TickRate.ofMilliseconds(NOMINAL_MILLISECONDS));
        SimulationPacer pacer = new SimulationPacer(TickRate.ofMilliseconds(NOMINAL_MILLISECONDS));

        pacer.setGameClock(clock);
        clock.setTickRate(TickRate.ofMilliseconds(SLOW_MILLISECONDS));

        Assertions.assertEquals(ELAPSED_MILLISECONDS / SLOW_MILLISECONDS, pacer.update(ELAPSED_MILLISECONDS, () -> true),
                                "a rewind or a restore changes the clock between updates");
        Assertions.assertEquals(TickRate.ofMilliseconds(SLOW_MILLISECONDS), pacer.getTickRate());

        pacer.setGameClock(null);
        clock.setTickRate(TickRate.ofMilliseconds(FAST_MILLISECONDS));
        pacer.update(ELAPSED_MILLISECONDS, () -> true);

        Assertions.assertEquals(TickRate.ofMilliseconds(SLOW_MILLISECONDS), pacer.getTickRate(), "without a clock the pacer keeps its tick rate");
    }

    @Test
    void the_default_policy_drops_the_owed_time_of_a_tick_that_could_not_run_to_one_tick() {
        SimulationPacer pacer = new SimulationPacer(TickRate.ofMilliseconds(LIVE_MILLISECONDS));

        Assertions.assertSame(OwedTimePolicy.ONE_TICK, pacer.getOwedTimePolicy());
        Assertions.assertEquals(0, pacer.update(WAIT_MILLISECONDS, () -> false));
        Assertions.assertEquals(LIVE_MILLISECONDS, pacer.getOwedMilliseconds());
        Assertions.assertEquals(1, pacer.update(0, () -> true));
    }

    @Test
    void a_lag_limit_policy_keeps_the_owed_time_until_it_exceeds_the_limit() {
        SimulationPacer pacer = new SimulationPacer(TickRate.ofMilliseconds(LIVE_MILLISECONDS), LIVE_TICKS_PER_UPDATE);

        pacer.setOwedTimePolicy(OwedTimePolicy.withinLagLimit(LAG_LIMIT_MILLISECONDS));

        Assertions.assertEquals(ELAPSED_MILLISECONDS / LIVE_MILLISECONDS, pacer.update(ELAPSED_MILLISECONDS, () -> true));
        Assertions.assertEquals(0, pacer.update(WAIT_MILLISECONDS, () -> false), "a tick waits for a turn");
        Assertions.assertEquals(ELAPSED_MILLISECONDS % LIVE_MILLISECONDS + WAIT_MILLISECONDS, pacer.getOwedMilliseconds(),
                                "the time of the tick that could not run stays owed");
        Assertions.assertEquals(LIVE_TICKS_PER_UPDATE, pacer.update(0, () -> true), "the owed ticks catch up, at most the most per update");
        Assertions.assertEquals(1, pacer.update(0, () -> true));
        Assertions.assertEquals(1, pacer.update(STALL_MILLISECONDS, () -> true), "owed time beyond the lag limit starts again at one tick");
        Assertions.assertEquals(0, pacer.getOwedMilliseconds());
        Assertions.assertThrows(IllegalArgumentException.class, () -> OwedTimePolicy.withinLagLimit(-1));
    }

    @Test
    void an_unpaced_pacer_runs_ticks_until_one_cannot_run_or_the_most_per_update_ran() {
        SimulationPacer pacer = new SimulationPacer(TickRate.ofMilliseconds(NOMINAL_MILLISECONDS), UNPACED_TICKS_PER_UPDATE);
        int[] runs = {0};

        pacer.setUnpaced(true);

        Assertions.assertTrue(pacer.isUnpaced());
        Assertions.assertEquals(RUNNABLE_TICKS, pacer.update(0, () -> ++runs[0] <= RUNNABLE_TICKS), "the update stops at a tick that cannot run");
        Assertions.assertEquals(UNPACED_TICKS_PER_UPDATE, pacer.update(0, () -> true));
        Assertions.assertEquals(0, pacer.getOwedMilliseconds(), "an unpaced pacer gathers no time");

        pacer.setUnpaced(false);

        Assertions.assertEquals(0, pacer.update(NOMINAL_MILLISECONDS - 1, () -> true), "paced again from no owed time");
    }

    @Test
    void the_most_ticks_per_update_and_the_owed_time_change_at_run_time() {
        SimulationPacer pacer = new SimulationPacer(TickRate.ofMilliseconds(LIVE_MILLISECONDS));

        pacer.setOwedTimePolicy(OwedTimePolicy.withinLagLimit(LAG_LIMIT_MILLISECONDS));
        pacer.setMaximumTicksPerUpdate(1);

        Assertions.assertEquals(1, pacer.getMaximumTicksPerUpdate());
        Assertions.assertEquals(1, pacer.update(ELAPSED_MILLISECONDS, () -> true));
        Assertions.assertEquals(ELAPSED_MILLISECONDS - LIVE_MILLISECONDS, pacer.getOwedMilliseconds());

        pacer.reset();

        Assertions.assertEquals(0, pacer.getOwedMilliseconds());
        Assertions.assertEquals(0, pacer.update(LIVE_MILLISECONDS - 1, () -> true));
        Assertions.assertThrows(IllegalArgumentException.class, () -> pacer.setMaximumTicksPerUpdate(0));
    }
}
