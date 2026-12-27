package org.fogofwarlabs.sc4j.engine.timeline;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.game.tick.GameClock;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepGameScenario;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickEffects;
import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests that a {@link Timeline} on a headless skirmish game captures, rewinds, re-simulates, confirms, thins and measures its snapshots,
 * measures capture samples of confirmed ticks spaced by their time, warms up its restores, and reaches the state hashes of a straight run.
 */
final class TimelineTest {
    private static final int TICK_COUNT = 300;
    private static final int FIRST_ORDER_TICK = 40;
    private static final int SECOND_ORDER_TICK = 120;
    private static final int THIRD_ORDER_TICK = 210;
    private static final int REPLACED_ORDER_TICK = 125;

    private static final int REWIND_STEP = 7;
    private static final int FORWARD_REWIND_TICK = 150;

    private static final int SNAPSHOT_INTERVAL = 10;
    private static final int INTERVAL_REWIND_TICK = 137;
    private static final int INTERVAL_CONFIRMED_TICKS = 155;
    private static final int INTERVAL_CHANGE_TICK = 105;
    private static final int CHECKED_REWIND_TICK = 43;

    private static final int BUDGET = 5;
    private static final int CONFIRMED_TICKS = 100;
    private static final int EFFECTS_PER_TICK = 2;

    private static final int FAILED_TICK = 175;
    private static final int FAILED_REWIND_TICK = 143;

    private static final int KEPT_SNAPSHOTS = 8;
    private static final int THINNED_REWIND_TICK = 150;

    private static final int STEP_TICKS = 25;
    private static final int STEP_REWIND_TICK = 65;

    private static final int REWIND_DEPTH = 8;
    private static final int REWIND_PERIOD = 15;
    private static final int WARM_TICKS = 50;

    private static final int CAPTURE_SAMPLE_TICKS = 8;
    private static final int CAPTURE_SAMPLE_PERCENT = 1;
    private static final int WHOLE_CAPTURE_SAMPLE_PERCENT = 100;
    private static final long SLOW_CAPTURE_NANOS = 10_000_000L;

    private static final int WARM_UP_RESTORES = 3;

    private static final @NotNull SystemKey<StepSystem> STEP_KEY = SystemKey.of("step", StepSystem.class);
    private static final @NotNull SystemKey<SlowCaptureSystem> SLOW_CAPTURE_KEY = SystemKey.of("slow-capture", SlowCaptureSystem.class);

    /**
     * Orders the scout at some ticks.
     */
    private final class ScoutOrders implements TickInputs {
        private final int @NotNull [] ticks;

        private ScoutOrders(int @NotNull ... ticks) {
            this.ticks = ticks.clone();
        }

        @Override
        public void submitInputs(@NotNull Game game, int tick, @NotNull CommandSink sink) {
            for (int orderTick : this.ticks) {
                if (orderTick == tick) {
                    TimelineTest.this.lockstep.submitScoutOrder(game, sink);
                }
            }
        }
    }

    /**
     * Hands over the commands of other inputs and fails at one tick.
     */
    private static final class FailingInputs implements TickInputs {
        private final @NotNull TickInputs inputs;
        private final int failedTick;

        private FailingInputs(@NotNull TickInputs inputs, int failedTick) {
            this.inputs     = inputs;
            this.failedTick = failedTick;
        }

        @Override
        public void submitInputs(@NotNull Game game, int tick, @NotNull CommandSink sink) {
            if (tick == this.failedTick) {
                throw Exceptions.newIllegalStateException("The commands of tick {0} fail.", tick);
            }

            this.inputs.submitInputs(game, tick, sink);
        }
    }

    /**
     * Keeps a step outside the state hash, with a revision that increases at every change and every read of the step.
     */
    private static final class StepSystem implements GameSystem, SnapshotContributor {
        private int step;
        private long revision;

        private StepSystem() {
            this.step     = 0;
            this.revision = 0L;
        }

        private void setStep(int step) {
            if (step != this.step) {
                this.step = step;
                this.revision++;
            }
        }

        @Override
        public void attach(@NotNull Game game) {
            game.addStateContributor(STEP_KEY.getName(), this, StateScope.SHARED);
        }

        @Override
        public long getSnapshotRevision() {
            return this.revision;
        }

        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            writer.writeInt(this.step);
        }

        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.step = reader.readInt();
            this.revision++;
        }
    }

    /**
     * Takes at least {@link #SLOW_CAPTURE_NANOS} to write its snapshot, with a revision that increases at every write and every read.
     */
    private static final class SlowCaptureSystem implements GameSystem, SnapshotContributor {
        private long revision;

        private SlowCaptureSystem() {
            this.revision = 0L;
        }

        @Override
        public void attach(@NotNull Game game) {
            game.addStateContributor(SLOW_CAPTURE_KEY.getName(), this, StateScope.SHARED);
        }

        @Override
        public long getSnapshotRevision() {
            return this.revision;
        }

        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            long end = System.nanoTime() + SLOW_CAPTURE_NANOS;

            while (System.nanoTime() < end) {
                Thread.onSpinWait();
            }

            this.revision++;
        }

        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) {
            this.revision++;
        }
    }

    /**
     * Sets the step of the game to the step of each tick and hands over the commands of other inputs.
     */
    private static final class SteppedInputs implements TickInputs {
        private final @NotNull TickInputs inputs;

        private SteppedInputs(@NotNull TickInputs inputs) {
            this.inputs = inputs;
        }

        @Override
        public void submitInputs(@NotNull Game game, int tick, @NotNull CommandSink sink) {
            game.getSystem(STEP_KEY).setStep(tick / STEP_TICKS);
            this.inputs.submitInputs(game, tick, sink);
        }
    }

    /**
     * Returns the step a game holds before a tick, set by the inputs of the tick before.
     */
    private static int findStepBefore(int tick) {
        return Math.max(tick - 1, 0) / STEP_TICKS;
    }

    /**
     * Finds the measured costs of a part.
     */
    private static @NotNull SnapshotPartCost findPartCost(@NotNull List<@NotNull SnapshotPartCost> costs, @NotNull SnapshotContributor part) {
        for (SnapshotPartCost cost : costs) {
            if (cost.getPart() == part) {
                return cost;
            }
        }

        return Assertions.fail("The costs miss the part " + part + ".");
    }

    /**
     * Lists the ticks of the snapshots a timeline holds, in tick order.
     */
    private static @NotNull List<@NotNull Integer> findSnapshotTicks(@NotNull Timeline timeline) {
        List<Integer> ticks = new ArrayList<>();

        for (int tick = 0; tick <= timeline.getPresentTick(); tick++) {
            if (timeline.hasSnapshot(tick)) {
                ticks.add(tick);
            }
        }

        return ticks;
    }


    private final @NotNull LockstepGameScenario lockstep;

    TimelineTest() {
        this.lockstep = new LockstepGameScenario();
    }

    @Test
    void rewinds_to_many_ticks_reach_the_state_hashes_of_a_straight_run() throws IOException {
        ScoutOrders orders = new ScoutOrders(FIRST_ORDER_TICK, SECOND_ORDER_TICK, THIRD_ORDER_TICK);
        List<Long> reference = this.runStraight(orders);
        Game game = this.createGame();
        Timeline timeline = new Timeline(game, Timeline.DEFAULT_SNAPSHOT_INTERVAL);

        for (int tick = 0; tick < TICK_COUNT; tick++) {
            timeline.advance(orders);

            Assertions.assertEquals(reference.get(tick + 1), game.computeStateHash());
        }

        for (int tick = TICK_COUNT; tick >= 0; tick -= REWIND_STEP) {
            timeline.rewind(tick);

            Assertions.assertEquals(tick, timeline.getTick());
            Assertions.assertEquals(reference.get(tick), game.computeStateHash(), "rewind to tick " + tick);
        }

        timeline.rewind(FORWARD_REWIND_TICK);

        Assertions.assertEquals(reference.get(FORWARD_REWIND_TICK), game.computeStateHash());
        Assertions.assertTrue(timeline.resimulate(TICK_COUNT));
        Assertions.assertEquals(reference.get(TICK_COUNT), game.computeStateHash());
        Assertions.assertEquals(TICK_COUNT, timeline.getSnapshotCount());
        Assertions.assertTrue(timeline.getCosts().getRestoreCount() > 0);
    }

    @Test
    void replaced_commands_are_run_again_within_the_budget_and_reach_a_straight_run_with_them() throws IOException {
        ScoutOrders first = new ScoutOrders(FIRST_ORDER_TICK);
        ScoutOrders replaced = new ScoutOrders(FIRST_ORDER_TICK, SECOND_ORDER_TICK, THIRD_ORDER_TICK);
        List<Long> reference = this.runStraight(replaced);
        Game game = this.createGame();
        Timeline timeline = new Timeline(game, Timeline.DEFAULT_SNAPSHOT_INTERVAL);

        for (int tick = 0; tick < TICK_COUNT; tick++) {
            timeline.advance(first);
        }

        timeline.confirm(CONFIRMED_TICKS);

        Assertions.assertEquals(CONFIRMED_TICKS, timeline.getOldestTick());
        Assertions.assertEquals(TICK_COUNT - CONFIRMED_TICKS, timeline.getSnapshotCount());
        Assertions.assertThrows(IllegalArgumentException.class, () -> timeline.setInputs(CONFIRMED_TICKS - 1, replaced));
        Assertions.assertThrows(IllegalArgumentException.class, () -> timeline.rewind(CONFIRMED_TICKS - 1));

        timeline.setInputs(THIRD_ORDER_TICK, replaced);
        timeline.setInputs(SECOND_ORDER_TICK, replaced);

        Assertions.assertTrue(timeline.isDirty());
        Assertions.assertThrows(IllegalStateException.class, () -> timeline.advance(replaced));

        int calls = 1;

        while (!timeline.resimulate(BUDGET)) {
            Assertions.assertEquals(SECOND_ORDER_TICK + BUDGET * calls, timeline.getTick());

            calls++;
        }

        Assertions.assertFalse(timeline.isDirty());
        Assertions.assertEquals((TICK_COUNT - SECOND_ORDER_TICK + BUDGET - 1) / BUDGET, calls);
        Assertions.assertEquals(TICK_COUNT - SECOND_ORDER_TICK, timeline.getCosts().getResimulatedTicks());
        Assertions.assertEquals(1, timeline.getCosts().getRestoreCount());
        Assertions.assertEquals(TICK_COUNT + TICK_COUNT - SECOND_ORDER_TICK - 1, timeline.getSnapshotCaptureCount(), "the restored snapshot stays");
        Assertions.assertEquals(TICK_COUNT, timeline.getCosts().getNewTickCaptureCount(), "the ticks run again count no new tick capture");
        Assertions.assertEquals(reference.get(TICK_COUNT), game.computeStateHash());
    }

    @Test
    void a_snapshot_interval_captures_every_interval_and_rewinds_through_the_nearest_earlier_snapshot() throws IOException {
        ScoutOrders orders = new ScoutOrders(FIRST_ORDER_TICK, SECOND_ORDER_TICK, THIRD_ORDER_TICK);
        ScoutOrders replaced = new ScoutOrders(FIRST_ORDER_TICK, SECOND_ORDER_TICK, REPLACED_ORDER_TICK, THIRD_ORDER_TICK);
        List<Long> reference = this.runStraight(orders);
        List<Long> replacedReference = this.runStraight(replaced);
        Game game = this.createGame();
        Timeline timeline = new Timeline(game, SNAPSHOT_INTERVAL);

        for (int tick = 0; tick < TICK_COUNT; tick++) {
            timeline.advance(orders);
        }

        for (int tick = 0; tick < TICK_COUNT; tick++) {
            Assertions.assertEquals(tick % SNAPSHOT_INTERVAL == 0, timeline.hasSnapshot(tick), "snapshot of tick " + tick);
        }

        Assertions.assertEquals(TICK_COUNT / SNAPSHOT_INTERVAL, timeline.getSnapshotCount());

        timeline.rewind(INTERVAL_REWIND_TICK);

        Assertions.assertEquals(reference.get(INTERVAL_REWIND_TICK), game.computeStateHash());
        Assertions.assertEquals(INTERVAL_REWIND_TICK % SNAPSHOT_INTERVAL, timeline.getCosts().getResimulatedTicks());

        int restoredTick = REPLACED_ORDER_TICK - REPLACED_ORDER_TICK % SNAPSHOT_INTERVAL;

        timeline.setInputs(REPLACED_ORDER_TICK, replaced);

        Assertions.assertTrue(timeline.resimulate(TICK_COUNT));
        Assertions.assertEquals(replacedReference.get(TICK_COUNT), game.computeStateHash());
        Assertions.assertEquals(INTERVAL_REWIND_TICK % SNAPSHOT_INTERVAL + TICK_COUNT - restoredTick, timeline.getCosts().getResimulatedTicks());

        timeline.confirm(INTERVAL_CONFIRMED_TICKS);

        Assertions.assertEquals(INTERVAL_CONFIRMED_TICKS - INTERVAL_CONFIRMED_TICKS % SNAPSHOT_INTERVAL, timeline.getOldestTick());
    }

    @Test
    void a_changed_snapshot_interval_captures_by_the_new_interval_and_keeps_the_earlier_snapshots() throws IOException {
        ScoutOrders orders = new ScoutOrders(FIRST_ORDER_TICK, SECOND_ORDER_TICK, THIRD_ORDER_TICK);
        List<Long> reference = this.runStraight(orders);
        Game game = this.createGame();
        Timeline timeline = new Timeline(game);

        for (int tick = 0; tick < INTERVAL_CHANGE_TICK; tick++) {
            timeline.advance(orders);
        }

        timeline.setSnapshotInterval(SNAPSHOT_INTERVAL);

        for (int tick = INTERVAL_CHANGE_TICK; tick < TICK_COUNT; tick++) {
            timeline.advance(orders);
        }

        for (int tick = 0; tick < TICK_COUNT; tick++) {
            boolean captured = tick < INTERVAL_CHANGE_TICK || tick % SNAPSHOT_INTERVAL == 0;

            Assertions.assertEquals(captured, timeline.hasSnapshot(tick), "snapshot of tick " + tick);
            Assertions.assertFalse(timeline.hasSnapshotHash(tick), "a timeline that does not check its restores captures no state hash");
        }

        Assertions.assertEquals(SNAPSHOT_INTERVAL, timeline.getCosts().getSnapshotInterval());
        Assertions.assertThrows(IllegalStateException.class, () -> timeline.getSnapshotHash(0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> timeline.setSnapshotInterval(0));

        timeline.rewind(INTERVAL_REWIND_TICK);

        Assertions.assertEquals(reference.get(INTERVAL_REWIND_TICK), game.computeStateHash());
        Assertions.assertEquals(INTERVAL_REWIND_TICK % SNAPSHOT_INTERVAL, timeline.getCosts().getResimulatedTicks());

        timeline.rewind(FIRST_ORDER_TICK);

        Assertions.assertEquals(reference.get(FIRST_ORDER_TICK), game.computeStateHash());
        Assertions.assertEquals(INTERVAL_REWIND_TICK % SNAPSHOT_INTERVAL, timeline.getCosts().getResimulatedTicks(), "the earlier snapshots stay");
    }

    @Test
    void a_timeline_checking_its_restores_captures_the_hashes_of_a_straight_run_and_rewinds_through_them() throws IOException {
        ScoutOrders orders = new ScoutOrders(FIRST_ORDER_TICK, SECOND_ORDER_TICK, THIRD_ORDER_TICK);
        ScoutOrders replaced = new ScoutOrders(FIRST_ORDER_TICK, SECOND_ORDER_TICK, REPLACED_ORDER_TICK, THIRD_ORDER_TICK);
        List<Long> reference = this.runStraight(orders);
        List<Long> replacedReference = this.runStraight(replaced);
        Game game = this.createGame();
        Timeline timeline = new Timeline(game, SNAPSHOT_INTERVAL);

        Assertions.assertFalse(timeline.isRestoreChecked());

        timeline.setRestoreChecked(true);

        for (int tick = 0; tick < INTERVAL_CHANGE_TICK; tick++) {
            timeline.advance(orders);
        }

        timeline.setRestoreChecked(false);

        for (int tick = INTERVAL_CHANGE_TICK; tick < TICK_COUNT; tick++) {
            timeline.advance(orders);
        }

        for (int tick = 0; tick < TICK_COUNT; tick += SNAPSHOT_INTERVAL) {
            boolean checked = tick < INTERVAL_CHANGE_TICK;

            Assertions.assertEquals(checked, timeline.hasSnapshotHash(tick), "state hash of the snapshot of tick " + tick);

            if (checked) {
                Assertions.assertEquals(reference.get(tick), timeline.getSnapshotHash(tick), "tick " + tick);
            }
        }

        timeline.rewind(INTERVAL_REWIND_TICK);

        Assertions.assertEquals(reference.get(INTERVAL_REWIND_TICK), game.computeStateHash(), "a restore without check");

        timeline.rewind(CHECKED_REWIND_TICK);

        Assertions.assertEquals(reference.get(CHECKED_REWIND_TICK), game.computeStateHash(), "a checked restore");

        timeline.setRestoreChecked(true);
        timeline.setInputs(REPLACED_ORDER_TICK, replaced);

        Assertions.assertTrue(timeline.resimulate(TICK_COUNT));
        Assertions.assertEquals(replacedReference.get(TICK_COUNT), game.computeStateHash());
        Assertions.assertTrue(timeline.hasSnapshotHash(INTERVAL_REWIND_TICK - INTERVAL_REWIND_TICK % SNAPSHOT_INTERVAL),
                              "the ticks that run again capture with the state hash");

        timeline.setInputs(REPLACED_ORDER_TICK, orders);

        Assertions.assertTrue(timeline.resimulate(TICK_COUNT));
        Assertions.assertEquals(reference.get(TICK_COUNT), game.computeStateHash(), "a checked re-simulation");
        Assertions.assertEquals(3, timeline.getCosts().getRestoreCount(), "two rewinds and one re-simulation restored a snapshot");
    }

    @Test
    void the_effects_of_ticks_that_run_again_are_skipped_as_duplicates_or_cancelled() throws IOException {
        ScoutOrders first = new ScoutOrders();
        ScoutOrders replaced = new ScoutOrders(SECOND_ORDER_TICK);
        Game game = this.createGame();
        Timeline timeline = new Timeline(game, Timeline.DEFAULT_SNAPSHOT_INTERVAL);
        TickEffects effects = timeline.getSimulation().getEffects();

        timeline.getSimulation().addTickListener((played, tick) -> {
            effects.submit(tick, "state", played.computeStateHash(), () -> {
            });
            effects.submit(tick, "players", played.getPlayerCount(), () -> {
            });
        });

        for (int tick = 0; tick < TICK_COUNT; tick++) {
            timeline.advance(first);
        }

        effects.play();

        timeline.confirm(CONFIRMED_TICKS);
        timeline.setInputs(SECOND_ORDER_TICK, replaced);

        Assertions.assertTrue(timeline.resimulate(TICK_COUNT));

        effects.play();

        Assertions.assertTrue(effects.getSkippedCount() > 0);
        Assertions.assertTrue(effects.getCancelledCount() > 0);
        Assertions.assertEquals(EFFECTS_PER_TICK * TICK_COUNT, effects.getPlayedCount() - effects.getCancelledCount());
        Assertions.assertEquals(EFFECTS_PER_TICK * (TICK_COUNT - CONFIRMED_TICKS), effects.getPendingCount());

        timeline.confirm(TICK_COUNT);

        Assertions.assertEquals(0, effects.getPendingCount());
        Assertions.assertEquals(0, timeline.getSnapshotCount());
    }

    @Test
    void a_rewind_to_or_before_a_failed_tick_ends_the_failure_and_the_same_inputs_fail_the_tick_again() throws IOException {
        ScoutOrders orders = new ScoutOrders(FIRST_ORDER_TICK, SECOND_ORDER_TICK);
        FailingInputs failing = new FailingInputs(orders, FAILED_TICK);
        List<Long> reference = this.runStraight(orders);
        Game game = this.createGame();
        Timeline timeline = new Timeline(game, SNAPSHOT_INTERVAL);

        for (int tick = 0; tick < FAILED_TICK; tick++) {
            timeline.advance(failing);
        }

        Assertions.assertThrows(IllegalStateException.class, () -> timeline.advance(failing));
        Assertions.assertTrue(timeline.getSimulation().isFailed());
        Assertions.assertEquals(FAILED_TICK, timeline.getTick());

        timeline.rewind(FAILED_TICK);

        Assertions.assertFalse(timeline.getSimulation().isFailed(), "a rewind to the failed tick ends the failure");
        Assertions.assertEquals(reference.get(FAILED_TICK), game.computeStateHash());
        Assertions.assertThrows(IllegalStateException.class, () -> timeline.advance(failing), "the same inputs fail the same tick again");

        timeline.rewind(FAILED_REWIND_TICK);

        Assertions.assertFalse(timeline.getSimulation().isFailed(), "the restored snapshot lies before the failed tick");
        Assertions.assertEquals(reference.get(FAILED_REWIND_TICK), game.computeStateHash());
        Assertions.assertTrue(timeline.resimulate(TICK_COUNT));
        Assertions.assertEquals(reference.get(FAILED_TICK), game.computeStateHash());
        Assertions.assertThrows(IllegalStateException.class, () -> timeline.advance(failing), "the same inputs fail the same tick again");
        Assertions.assertTrue(timeline.getSimulation().isFailed());
        Assertions.assertEquals(FAILED_TICK, timeline.getTick());
    }

    @Test
    void a_timeline_past_its_byte_limit_thins_the_older_snapshots_and_rewinds_through_the_kept_ones() throws IOException {
        ScoutOrders orders = new ScoutOrders(FIRST_ORDER_TICK, SECOND_ORDER_TICK, THIRD_ORDER_TICK);
        List<Long> reference = this.runStraight(orders);
        Game game = this.createGame();
        Timeline timeline = new Timeline(game, SNAPSHOT_INTERVAL);
        TimelineCosts costs = timeline.getCosts();

        Assertions.assertEquals(Timeline.NO_SNAPSHOT_BYTE_LIMIT, timeline.getSnapshotByteLimit());
        Assertions.assertEquals(0L, costs.getSnapshotBytes());

        timeline.advance(orders);

        long snapshotBytes = costs.getSnapshotBytes();

        Assertions.assertTrue(snapshotBytes > 0, "the timeline keeps the bytes of its start snapshot");

        timeline.setSnapshotByteLimit(snapshotBytes * KEPT_SNAPSHOTS);

        for (int tick = 1; tick < TICK_COUNT; tick++) {
            timeline.advance(orders);

            Assertions.assertTrue(costs.getSnapshotBytes() <= timeline.getSnapshotByteLimit(), "kept bytes at tick " + tick);
        }

        List<Integer> kept = findSnapshotTicks(timeline);

        Assertions.assertEquals(kept.size(), timeline.getSnapshotCount());
        Assertions.assertTrue(kept.size() < TICK_COUNT / SNAPSHOT_INTERVAL, "the timeline thinned its snapshots");
        Assertions.assertEquals(0, kept.getFirst(), "the start snapshot stays");
        Assertions.assertEquals(TICK_COUNT - SNAPSHOT_INTERVAL, kept.getLast(), "the newest snapshot stays");

        for (int index = 2; index < kept.size(); index++) {
            Assertions.assertTrue(kept.get(index) - kept.get(index - 1) <= kept.get(index - 1) - kept.get(index - 2),
                                  "the kept snapshots lie further apart the older they are: " + kept);
        }

        int restoredTick = timeline.findSnapshotTick(THINNED_REWIND_TICK);

        Assertions.assertTrue(restoredTick < THINNED_REWIND_TICK - SNAPSHOT_INTERVAL, "the snapshots near the tick were thinned: " + kept);

        timeline.rewind(THINNED_REWIND_TICK);

        Assertions.assertEquals(reference.get(THINNED_REWIND_TICK), game.computeStateHash());
        Assertions.assertEquals(THINNED_REWIND_TICK - restoredTick, timeline.getCosts().getResimulatedTicks(),
                                "the rewind runs from the kept snapshot");
        Assertions.assertTrue(timeline.resimulate(TICK_COUNT));
        Assertions.assertEquals(reference.get(TICK_COUNT), game.computeStateHash());
        Assertions.assertTrue(costs.getSnapshotBytes() <= timeline.getSnapshotByteLimit());

        timeline.setSnapshotByteLimit(0L);

        Assertions.assertEquals(2, timeline.getSnapshotCount(), "the oldest and the newest snapshot stay");
        Assertions.assertTrue(timeline.hasSnapshot(0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> timeline.setSnapshotByteLimit(-1L));

        timeline.confirm(TICK_COUNT);

        Assertions.assertEquals(0, timeline.getSnapshotCount());
        Assertions.assertEquals(0L, costs.getSnapshotBytes(), "released snapshots keep no bytes");
    }

    @Test
    void a_confirm_into_a_gap_of_thinned_snapshots_keeps_the_snapshot_a_rewind_needs() throws IOException {
        ScoutOrders orders = new ScoutOrders(FIRST_ORDER_TICK, THIRD_ORDER_TICK);
        Game game = this.createGame();
        Timeline timeline = new Timeline(game, SNAPSHOT_INTERVAL);

        timeline.advance(orders);
        timeline.setSnapshotByteLimit(timeline.getCosts().getSnapshotBytes() * KEPT_SNAPSHOTS);

        for (int tick = 1; tick < TICK_COUNT; tick++) {
            timeline.advance(orders);
        }

        List<Integer> kept = findSnapshotTicks(timeline);
        int confirmedTick = kept.get(1) - 1;

        Assertions.assertTrue(confirmedTick >= SNAPSHOT_INTERVAL, "the thinned snapshots leave a gap after the start snapshot: " + kept);

        timeline.confirm(confirmedTick);

        Assertions.assertEquals(0, timeline.getOldestTick(), "the snapshot before the confirmed tick stays");

        ScoutOrders replaced = new ScoutOrders(FIRST_ORDER_TICK, confirmedTick, THIRD_ORDER_TICK);

        timeline.setInputs(confirmedTick, replaced);

        Assertions.assertTrue(timeline.resimulate(TICK_COUNT));
        Assertions.assertEquals(this.runStraight(replaced).get(TICK_COUNT), game.computeStateHash());
        Assertions.assertEquals(confirmedTick, timeline.getOldestTick(), "the re-simulation captures the confirmed tick and releases the start");
    }

    @Test
    void a_timeline_measures_every_part_and_copies_the_parts_whose_revision_did_not_change() throws IOException {
        ScoutOrders orders = new ScoutOrders(FIRST_ORDER_TICK, SECOND_ORDER_TICK, THIRD_ORDER_TICK);
        List<Long> reference = this.runStraight(orders);
        GameDefinition definition = this.lockstep.createDefinition().useSystem(STEP_KEY, context -> new StepSystem()).build();
        Game game = Game.create(definition, this.lockstep.createSetup(LockstepGameScenario.SEED));
        StepSystem steps = game.getSystem(STEP_KEY);
        SteppedInputs inputs = new SteppedInputs(orders);
        Timeline timeline = new Timeline(game, SNAPSHOT_INTERVAL);
        TimelineCosts costs = timeline.getCosts();

        Assertions.assertTrue(costs.getPartCosts().isEmpty());

        for (int tick = 0; tick < TICK_COUNT; tick++) {
            timeline.advance(inputs);
        }

        List<SnapshotPartCost> parts = costs.getPartCosts();
        SnapshotPartCost stepCost = findPartCost(parts, steps);
        int stepWrites = 0;

        for (int tick = 0; tick < TICK_COUNT; tick += SNAPSHOT_INTERVAL) {
            if (tick == 0 || findStepBefore(tick) != findStepBefore(tick - SNAPSHOT_INTERVAL)) {
                stepWrites++;
            }
        }

        Assertions.assertEquals(TICK_COUNT / SNAPSHOT_INTERVAL, costs.getCaptureCount());
        Assertions.assertSame(game.getClock(), parts.get(0).getPart(), "the parts come in the order the game writes them");
        Assertions.assertEquals(GameClock.class.getSimpleName(), parts.get(0).getName());
        Assertions.assertEquals(STEP_KEY.getName(), stepCost.getName(), "a system is named by its key");
        Assertions.assertTrue(parts.stream().anyMatch(cost -> cost.getName().equals(Unit.KIND.getName() + " pool")), "a pool is named by its kind");

        for (SnapshotPartCost cost : parts) {
            Assertions.assertEquals(costs.getCaptureCount(), cost.getWriteCount() + cost.getCopyCount(), "every capture measures " + cost);
            Assertions.assertNotEquals(TimelineCosts.UNKNOWN, cost.getCaptureNanos());

            if (cost != stepCost) {
                Assertions.assertEquals(0L, cost.getCopyCount(), "a part without revision writes at every capture: " + cost);
            }
        }

        Assertions.assertEquals(Integer.BYTES, stepCost.getBytes());
        Assertions.assertEquals(stepWrites, stepCost.getWriteCount(), "the step is written when it changed since the capture before");
        Assertions.assertTrue(stepCost.getCopyCount() > 0);

        for (int tick = TICK_COUNT - SNAPSHOT_INTERVAL; tick >= STEP_REWIND_TICK; tick -= REWIND_STEP) {
            timeline.rewind(tick);

            Assertions.assertEquals(reference.get(tick), game.computeStateHash());
            Assertions.assertEquals(findStepBefore(tick), steps.step, "the step of tick " + tick);
        }

        Assertions.assertTrue(timeline.resimulate(TICK_COUNT));
        Assertions.assertEquals(reference.get(TICK_COUNT), game.computeStateHash());
        Assertions.assertEquals(findStepBefore(TICK_COUNT), steps.step, "the step after the re-simulation");

        timeline.rewind(FIRST_ORDER_TICK);

        Assertions.assertEquals(reference.get(FIRST_ORDER_TICK), game.computeStateHash());
        Assertions.assertEquals(findStepBefore(FIRST_ORDER_TICK), steps.step, "the copied captures restore the step");
    }

    @Test
    void a_timeline_holds_the_buffers_of_its_rewind_depth_and_creates_none_once_it_holds_them() throws IOException {
        ScoutOrders orders = new ScoutOrders(FIRST_ORDER_TICK, SECOND_ORDER_TICK, THIRD_ORDER_TICK);
        List<Long> reference = this.runStraight(orders);
        Game game = this.createGame();
        Timeline timeline = new Timeline(game, Timeline.DEFAULT_SNAPSHOT_INTERVAL);
        TimelineCosts costs = timeline.getCosts();
        int bufferLimit = REWIND_DEPTH + 1 + Timeline.SPARE_BUFFERS;
        long createdBuffers = 0L;
        long bufferBytes = 0L;

        Assertions.assertEquals(Timeline.NO_REWIND_DEPTH, timeline.getRewindDepth());
        Assertions.assertThrows(IllegalArgumentException.class, () -> timeline.setRewindDepth(-1));

        timeline.setRewindDepth(REWIND_DEPTH);

        for (int tick = 0; tick < TICK_COUNT; tick++) {
            timeline.advance(orders);
            timeline.confirm(timeline.getPresentTick() - REWIND_DEPTH);

            if (tick % REWIND_PERIOD == 0) {
                timeline.setInputs(timeline.getConfirmedTick(), orders);

                Assertions.assertTrue(timeline.resimulate(TICK_COUNT));
            }

            Assertions.assertTrue(costs.getBufferCount() <= bufferLimit, "buffers at tick " + tick + ": " + costs.getBufferCount());

            if (tick == WARM_TICKS) {
                createdBuffers = costs.getCreatedBufferCount();
                bufferBytes    = costs.getBufferBytes();
            }
        }

        Assertions.assertEquals(reference.get(TICK_COUNT), game.computeStateHash());
        Assertions.assertEquals(TICK_COUNT / REWIND_PERIOD, timeline.getCosts().getRestoreCount());
        Assertions.assertTrue(createdBuffers <= bufferLimit, "the timeline created no more buffers than it holds at most: " + createdBuffers);
        Assertions.assertEquals(createdBuffers, costs.getCreatedBufferCount(), "the captures after the warm-up take released buffers");
        Assertions.assertEquals(bufferBytes, costs.getBufferBytes(), "the buffers keep their arrays");
        Assertions.assertTrue(costs.getBufferBytes() >= costs.getSnapshotBytes());

        timeline.setRewindDepth(Timeline.NO_REWIND_DEPTH);
        timeline.confirm(TICK_COUNT);

        Assertions.assertEquals(0, timeline.getSnapshotCount());
        Assertions.assertEquals(1 + Timeline.SPARE_BUFFERS, costs.getBufferCount(), "the confirmed ticks drop the buffers beyond the depth");
    }

    @Test
    void a_capture_sample_interval_measures_captures_of_confirmed_ticks_without_keeping_them() throws IOException {
        ScoutOrders orders = new ScoutOrders(FIRST_ORDER_TICK, SECOND_ORDER_TICK, THIRD_ORDER_TICK);
        List<Long> reference = this.runStraight(orders);
        Game game = this.createGame();
        Timeline timeline = new Timeline(game);
        TimelineCosts costs = timeline.getCosts();

        Assertions.assertEquals(Timeline.NO_CAPTURE_SAMPLES, timeline.getCaptureSampleTicks());
        Assertions.assertThrows(IllegalArgumentException.class, () -> timeline.setCaptureSampleTicks(-1));

        timeline.setCaptureSampleTicks(CAPTURE_SAMPLE_TICKS);

        for (int tick = 0; tick < TICK_COUNT; tick++) {
            timeline.confirm(tick + 1);
            timeline.advance(orders);
        }

        Assertions.assertEquals(reference.get(TICK_COUNT), game.computeStateHash());
        Assertions.assertEquals((TICK_COUNT - 1) / CAPTURE_SAMPLE_TICKS, costs.getCaptureCount(), "a capture after every interval of ticks");
        Assertions.assertEquals(TICK_COUNT, costs.getSimulationCount());
        Assertions.assertEquals(0, timeline.getSnapshotCount(), "the samples keep no snapshot");
        Assertions.assertEquals(0L, costs.getNewTickCaptureCount(), "the samples count no new tick capture");
        Assertions.assertEquals(1L, costs.getCreatedBufferCount(), "the samples reuse one spare buffer");
    }

    @Test
    void warm_up_restores_should_restore_the_present_state_without_measuring_it() throws IOException {
        ScoutOrders orders = new ScoutOrders(FIRST_ORDER_TICK, SECOND_ORDER_TICK, THIRD_ORDER_TICK);
        List<Long> reference = this.runStraight(orders);
        Game game = this.createGame();
        Timeline timeline = new Timeline(game, SNAPSHOT_INTERVAL);
        TimelineCosts costs = timeline.getCosts();

        Assertions.assertThrows(IllegalArgumentException.class, () -> timeline.warmUpRestores(-1));

        timeline.warmUpRestores(WARM_UP_RESTORES);

        Assertions.assertEquals(reference.get(0), game.computeStateHash());

        for (int tick = 0; tick < SECOND_ORDER_TICK; tick++) {
            timeline.advance(orders);
        }

        long captureCount = costs.getCaptureCount();
        List<Integer> snapshotTicks = findSnapshotTicks(timeline);

        timeline.warmUpRestores(WARM_UP_RESTORES);

        Assertions.assertEquals(reference.get(SECOND_ORDER_TICK), game.computeStateHash(), "the restores keep the present state");
        Assertions.assertEquals(captureCount + 1, costs.getCaptureCount(), "the capture is measured as a capture sample");
        Assertions.assertEquals(0L, costs.getRestoreCount());
        Assertions.assertEquals(snapshotTicks, findSnapshotTicks(timeline));

        for (int tick = SECOND_ORDER_TICK; tick < TICK_COUNT; tick++) {
            timeline.advance(orders);
        }

        Assertions.assertEquals(reference.get(TICK_COUNT), game.computeStateHash(), "the game runs on as a straight run");

        timeline.rewind(FIRST_ORDER_TICK);

        Assertions.assertEquals(reference.get(FIRST_ORDER_TICK), game.computeStateHash());
    }

    @Test
    void a_capture_sample_share_spaces_slow_capture_samples_by_their_time() throws IOException {
        GameDefinition definition = this.lockstep.createDefinition().useSystem(SLOW_CAPTURE_KEY, context -> new SlowCaptureSystem()).build();
        Game game = Game.create(definition, this.lockstep.createSetup(LockstepGameScenario.SEED));
        ScoutOrders orders = new ScoutOrders(FIRST_ORDER_TICK, SECOND_ORDER_TICK, THIRD_ORDER_TICK);
        Timeline timeline = new Timeline(game);
        TimelineCosts costs = timeline.getCosts();
        long shareNanos = game.getClock().getTickRate().toNanoseconds(1L) * CAPTURE_SAMPLE_PERCENT / WHOLE_CAPTURE_SAMPLE_PERCENT;
        long sampleTicks = (SLOW_CAPTURE_NANOS + shareNanos - 1L) / shareNanos;

        Assertions.assertEquals(Timeline.NO_CAPTURE_SAMPLE_PERCENT, timeline.getCaptureSamplePercent());
        Assertions.assertThrows(IllegalArgumentException.class, () -> timeline.setCaptureSamplePercent(-1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> timeline.setCaptureSamplePercent(WHOLE_CAPTURE_SAMPLE_PERCENT + 1));
        Assertions.assertTrue(sampleTicks > CAPTURE_SAMPLE_TICKS, "the slow captures need more ticks than the sample interval");

        timeline.setCaptureSampleTicks(CAPTURE_SAMPLE_TICKS);
        timeline.setCaptureSamplePercent(CAPTURE_SAMPLE_PERCENT);

        for (int tick = 0; tick < TICK_COUNT; tick++) {
            timeline.confirm(tick + 1);
            timeline.advance(orders);
        }

        Assertions.assertTrue(costs.getCaptureNanos() >= SLOW_CAPTURE_NANOS);
        Assertions.assertTrue(costs.getCaptureCount() >= 1L, "the first sample follows the sample interval");
        Assertions.assertTrue(costs.getCaptureCount() <= 1L + (TICK_COUNT - 1 - CAPTURE_SAMPLE_TICKS) / sampleTicks,
                              "the samples after the first one wait for the ticks of their share: " + costs.getCaptureCount());
        Assertions.assertEquals(0, timeline.getSnapshotCount(), "the samples keep no snapshot");
    }

    @Test
    void a_capture_sample_share_keeps_the_sample_interval_for_fast_captures() throws IOException {
        Game game = this.createGame();
        ScoutOrders orders = new ScoutOrders(FIRST_ORDER_TICK, SECOND_ORDER_TICK, THIRD_ORDER_TICK);
        Timeline timeline = new Timeline(game);
        TimelineCosts costs = timeline.getCosts();

        timeline.setCaptureSampleTicks(CAPTURE_SAMPLE_TICKS);
        timeline.setCaptureSamplePercent(WHOLE_CAPTURE_SAMPLE_PERCENT);

        for (int tick = 0; tick < TICK_COUNT; tick++) {
            timeline.confirm(tick + 1);
            timeline.advance(orders);
        }

        Assertions.assertEquals((TICK_COUNT - 1) / CAPTURE_SAMPLE_TICKS, costs.getCaptureCount(), "a capture after every interval of ticks");
    }

    private @NotNull Game createGame() throws IOException {
        return this.lockstep.createGame(this.lockstep.createSetup(LockstepGameScenario.SEED));
    }

    /**
     * Runs a new game straight through the inputs, without timeline.
     *
     * @param inputs the inputs of the ticks
     * @return the state hash before every tick and after the last one
     * @throws IOException if the map cannot be read
     */
    private @NotNull List<@NotNull Long> runStraight(@NotNull TickInputs inputs) throws IOException {
        Simulation simulation = new Simulation(this.createGame(), inputs);
        List<Long> hashes = new ArrayList<>();

        hashes.add(simulation.computeTickHash());

        for (int tick = 0; tick < TICK_COUNT; tick++) {
            simulation.tick();
            hashes.add(simulation.computeTickHash());
        }

        return hashes;
    }
}
