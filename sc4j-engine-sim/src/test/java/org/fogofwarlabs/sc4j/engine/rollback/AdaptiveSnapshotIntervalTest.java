package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.timeline.Timeline;
import org.fogofwarlabs.sc4j.engine.timeline.TimelineCosts;
import org.fogofwarlabs.sc4j.engine.timeline.TimelineCostsScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.concurrent.TimeUnit;

/**
 * Tests the snapshot interval that {@link AdaptiveSnapshotInterval} chooses from the captures, restores and re-simulated ticks a timeline counted
 * in an evaluation span: a tick of 42 ms, a tick's run of 7 ms and a restore of 7 ms, and the costs of a costly simulation and of a costly
 * capture.
 */
final class AdaptiveSnapshotIntervalTest {
    private static final @NotNull TickRate TICK_RATE = TickRate.ofMilliseconds(42);
    private static final long CAPTURE_NANOS = 5_000_000L;
    private static final long CHEAP_CAPTURE_NANOS = 100_000L;
    private static final long SIMULATION_NANOS = 7_000_000L;
    private static final long RESTORE_NANOS = 7_000_000L;
    private static final int WIDE_FRAME_PERCENT = 150;
    private static final int TICKS = 100;
    private static final int RESTORES = 5;

    /**
     * A tick of 20 ms with a simulation of 10.3 ms and a capture and restore of 3.8 ms each: a rollback frame of 17.9 ms with a snapshot before
     * every tick, of 28.2 ms every second tick.
     */
    private static final @NotNull TickRate SLOW_GAME_RATE = TickRate.ofMilliseconds(20);
    private static final long SLOW_GAME_CAPTURE_NANOS = 3_786_435L;
    private static final long SLOW_GAME_SIMULATION_NANOS = 10_327_699L;
    /**
     * A tick of 12 ms with a simulation of 4.1 ms and a capture and restore of 9.5 ms each: no rollback frame fits, the tick work takes 13.6 ms
     * with a snapshot before every tick, 8.9 ms every second tick.
     */
    private static final @NotNull TickRate LARGE_GAME_RATE = TickRate.ofMicroseconds(12_000);
    private static final long LARGE_GAME_CAPTURE_NANOS = 9_450_335L;
    private static final long LARGE_GAME_SIMULATION_NANOS = 4_145_353L;
    private static final long LARGE_GAME_SLOW_SIMULATION_NANOS = 13_000_000L;
    private static final int RARE_CAPTURES = 22;

    /**
     * Creates the measured costs of a timeline with the current interval: a capture, a restore and a tick's run measured once each.
     */
    private static @NotNull TimelineCosts createCosts(int current, long captureNanos, long simulationNanos, long restoreNanos) {
        return TimelineCostsScenario.createCosts(new Timeline(createGame(), current), captureNanos, restoreNanos, simulationNanos);
    }

    /**
     * Creates a chooser over the costs that uses the measured restore from the first restore on, and starts its first span at tick {@code 0}.
     */
    private static @NotNull AdaptiveSnapshotInterval createChooser(@NotNull TimelineCosts costs, @NotNull TickRate tickRate, int framePercent) {
        RollbackCostModel costModel = new RollbackCostModel(costs);
        AdaptiveSnapshotInterval chooser = new AdaptiveSnapshotInterval(costModel);

        costModel.setFramePercent(framePercent);
        costModel.setWarmUpRestores(1);

        Assertions.assertEquals(costs.getSnapshotInterval(), chooser.choose(0, 0, tickRate), "the first call starts counting");

        return chooser;
    }

    /**
     * Counts the captures, restores and re-simulated ticks of an evaluation span in the costs at their measured times, then chooses at the
     * span's end with a number of ticks ahead of the confirmed ones.
     */
    private static int evaluate(@NotNull AdaptiveSnapshotInterval chooser, @NotNull TimelineCosts costs, @NotNull TickRate tickRate,
                                int evaluation, int captures, int restores, int resimulatedTicks, int aheadTicks) {
        int tick = evaluation * (int) tickRate.toTicks(TimeUnit.MILLISECONDS.toMicros(AdaptiveSnapshotInterval.EVALUATION_MILLIS));

        TimelineCostsScenario.addNewTickCaptures(costs, captures);
        TimelineCostsScenario.addRestores(costs, costs.getRestoreNanos(), restores);
        TimelineCostsScenario.addResimulations(costs, costs.getSimulationNanos(), resimulatedTicks);

        return chooser.choose(tick, tick - aheadTicks, tickRate);
    }

    /**
     * Chooses once from the counts of one evaluation span with the costs of a timeline with the current interval.
     */
    private static int chooseOnce(int current, long captureNanos, long simulationNanos, long restoreNanos,
                                  @NotNull TickRate tickRate, int framePercent, int maximumInterval,
                                  int captures, int restores, int resimulatedTicks, int aheadTicks) {
        TimelineCosts costs = createCosts(current, captureNanos, simulationNanos, restoreNanos);
        AdaptiveSnapshotInterval chooser = createChooser(costs, tickRate, framePercent);

        chooser.setMaximumInterval(maximumInterval);

        return evaluate(chooser, costs, tickRate, 1, captures, restores, resimulatedTicks, aheadTicks);
    }

    private static @NotNull Game createGame() {
        GameDefinition definition = new GameDefinition.Builder().setTickRate(TICK_RATE).build();

        return Game.create(definition, new GameSetup.Builder(new MapReference("empty", 0L, new byte[0])).build());
    }

    @Test
    void cheap_captures_keep_a_snapshot_before_every_tick() {
        Assertions.assertEquals(1, chooseOnce(1, CHEAP_CAPTURE_NANOS, SIMULATION_NANOS, RESTORE_NANOS,
                                              TICK_RATE, RollbackCostModel.DEFAULT_FRAME_PERCENT, AdaptiveSnapshotInterval.DEFAULT_MAXIMUM_INTERVAL,
                                              TICKS, 4 * RESTORES, 12 * RESTORES, 1));
    }

    @Test
    void costly_captures_take_the_interval_of_the_least_time_whose_rollback_frame_fits() {
        // A snapshot before each of 100 ticks of 5 ms and 5 rollbacks of one tick: the expected time is least at an interval of 5.
        Assertions.assertEquals(3, chooseOnce(1, CAPTURE_NANOS, SIMULATION_NANOS, RESTORE_NANOS,
                                              TICK_RATE, RollbackCostModel.DEFAULT_FRAME_PERCENT, AdaptiveSnapshotInterval.DEFAULT_MAXIMUM_INTERVAL,
                                              TICKS, RESTORES, RESTORES, 1),
                                "the rollback frame of 4 takes 48.25 ms");
        Assertions.assertEquals(5, chooseOnce(1, CAPTURE_NANOS, SIMULATION_NANOS, RESTORE_NANOS,
                                              TICK_RATE, WIDE_FRAME_PERCENT, AdaptiveSnapshotInterval.DEFAULT_MAXIMUM_INTERVAL,
                                              TICKS, RESTORES, RESTORES, 1));
        Assertions.assertEquals(2, chooseOnce(1, CAPTURE_NANOS, SIMULATION_NANOS, RESTORE_NANOS,
                                              TICK_RATE, WIDE_FRAME_PERCENT, 2,
                                              TICKS, RESTORES, RESTORES, 1));

        AdaptiveSnapshotInterval chooser = createChooser(createCosts(1, CAPTURE_NANOS, SIMULATION_NANOS, RESTORE_NANOS), TICK_RATE,
                                                         RollbackCostModel.DEFAULT_FRAME_PERCENT);

        Assertions.assertThrows(IllegalArgumentException.class, () -> chooser.setMaximumInterval(0));
    }

    @Test
    void without_a_fitting_rollback_frame_the_interval_of_the_shortest_frame_is_taken() {
        // Rollbacks of three ticks: 55 ms with a snapshot before every tick, 54.5 ms every second tick.
        Assertions.assertEquals(2, chooseOnce(1, CAPTURE_NANOS, SIMULATION_NANOS, RESTORE_NANOS,
                                              TICK_RATE, RollbackCostModel.DEFAULT_FRAME_PERCENT, AdaptiveSnapshotInterval.DEFAULT_MAXIMUM_INTERVAL,
                                              TICKS, RESTORES, 3 * RESTORES, 1));
    }

    @Test
    void the_interval_changes_only_for_a_clearly_shorter_time_or_when_it_does_not_fit() {
        // The counts of the same ticks under an interval of 4: a quarter of the captures and half of 3 more ticks per rollback.
        Assertions.assertEquals(4, chooseOnce(4, CAPTURE_NANOS, SIMULATION_NANOS, RESTORE_NANOS,
                                              TICK_RATE, WIDE_FRAME_PERCENT, AdaptiveSnapshotInterval.DEFAULT_MAXIMUM_INTERVAL,
                                              TICKS / 4, RESTORES, 12, 1),
                                "5 saves less than a tenth");
        Assertions.assertEquals(2, chooseOnce(4, CAPTURE_NANOS, SIMULATION_NANOS, RESTORE_NANOS,
                                              TICK_RATE, WIDE_FRAME_PERCENT, 2,
                                              TICKS / 4, RESTORES, 12, 1),
                                "the interval past the maximum goes");
    }

    @Test
    void without_a_fitting_rollback_frame_an_interval_whose_tick_work_fits_is_taken() {
        Assertions.assertEquals(2, chooseOnce(1, LARGE_GAME_CAPTURE_NANOS, LARGE_GAME_SIMULATION_NANOS, LARGE_GAME_CAPTURE_NANOS,
                                              LARGE_GAME_RATE, RollbackCostModel.DEFAULT_FRAME_PERCENT,
                                              AdaptiveSnapshotInterval.DEFAULT_MAXIMUM_INTERVAL, RARE_CAPTURES, 0, 0, 0),
                                "the rollback frame of 27.2 ms of the tick work of 8.9 ms against 23 ms of the tick work of 13.6 ms");
        Assertions.assertEquals(AdaptiveSnapshotInterval.DEFAULT_MAXIMUM_INTERVAL,
                                chooseOnce(1, LARGE_GAME_CAPTURE_NANOS, LARGE_GAME_SLOW_SIMULATION_NANOS, LARGE_GAME_CAPTURE_NANOS,
                                           LARGE_GAME_RATE, RollbackCostModel.DEFAULT_FRAME_PERCENT,
                                           AdaptiveSnapshotInterval.DEFAULT_MAXIMUM_INTERVAL, RARE_CAPTURES, 0, 0, 0),
                                "without a fitting tick work the least one");
    }

    @Test
    void an_interval_whose_rollback_frame_no_longer_fits_goes_without_captures_and_restores() {
        Timeline timeline = new Timeline(createGame(), 2);
        TimelineCosts costs = TimelineCostsScenario.createCosts(timeline, SLOW_GAME_CAPTURE_NANOS, SLOW_GAME_CAPTURE_NANOS,
                                                                SLOW_GAME_SIMULATION_NANOS);
        AdaptiveSnapshotInterval chooser = createChooser(costs, SLOW_GAME_RATE, RollbackCostModel.DEFAULT_FRAME_PERCENT);
        int chosen = evaluate(chooser, costs, SLOW_GAME_RATE, 1, 0, 0, 0, 0);

        Assertions.assertEquals(1, chosen, "only confirmed ticks ran");

        timeline.setSnapshotInterval(chosen);

        Assertions.assertEquals(1, evaluate(chooser, costs, SLOW_GAME_RATE, 2, 0, 0, 0, 0));
    }

    @Test
    void without_captures_and_restores_a_fitting_interval_stays() {
        Timeline timeline = new Timeline(createGame(), 3);
        TimelineCosts costs = TimelineCostsScenario.createCosts(timeline, CAPTURE_NANOS, RESTORE_NANOS, SIMULATION_NANOS);
        AdaptiveSnapshotInterval chooser = createChooser(costs, TICK_RATE, RollbackCostModel.DEFAULT_FRAME_PERCENT);

        Assertions.assertEquals(3, evaluate(chooser, costs, TICK_RATE, 1, 0, 0, 0, 0), "only confirmed ticks ran");
        Assertions.assertEquals(AdaptiveSnapshotInterval.DEFAULT_MAXIMUM_INTERVAL,
                                chooseOnce(1, CAPTURE_NANOS, 1L, RESTORE_NANOS,
                                           TICK_RATE, RollbackCostModel.DEFAULT_FRAME_PERCENT, AdaptiveSnapshotInterval.DEFAULT_MAXIMUM_INTERVAL,
                                           TICKS, 0, 0, 0),
                                "captures without rollbacks take the longest interval");
    }
}
