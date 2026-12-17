package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.session.InputMode;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.engine.timeline.SnapshotPartCost;
import org.fogofwarlabs.sc4j.engine.timeline.Timeline;
import org.fogofwarlabs.sc4j.engine.timeline.TimelineCosts;
import org.fogofwarlabs.sc4j.engine.timeline.TimelineCostsScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.concurrent.TimeUnit;

/**
 * Tests the delay and mode choices of {@link AdaptiveDelayPolicy} for tick rates, snapshot intervals, targets, the warm-up of the costs, the
 * budget with the rollback and capture rates, the frame limit, the recovery share and the restore estimate.
 */
final class AdaptiveDelayPolicyTest {
    private static final @NotNull TickRate NOMINAL_RATE = TickRate.ofMilliseconds(50);
    private static final @NotNull TickRate SLOW_RATE = TickRate.ofMilliseconds(100);
    /**
     * The first evaluation tick at the nominal rate: {@link AdaptiveDelayPolicy#EVALUATION_MILLIS} in ticks of 50 ms.
     */
    private static final int EVALUATION_TICK = 40;

    private static final long ROUND_TRIP_MILLIS = 168;
    private static final int INITIAL_DELAY = 2;
    private static final int NOMINAL_DELAY = 3;
    private static final int SLOW_DELAY = 2;

    private static final long CAPTURE_NANOS = 2_000_000L;
    private static final long RESTORE_NANOS = 2_000_000L;
    private static final long SIMULATION_NANOS = 4_000_000L;
    private static final int AFFORDABLE_SNAPSHOT_INTERVAL = 4;
    private static final int UNAFFORDABLE_SNAPSHOT_INTERVAL = 6;

    /**
     * A round trip of five ticks of 50 ms each way.
     */
    private static final long LONG_ROUND_TRIP_MILLIS = 500;
    private static final int ONE_WAY_TICKS = 5;
    private static final int ROLLBACK_TARGET = 2;
    private static final int OPENING_TARGET = 4;
    /**
     * An opening of 60 ticks of 50 ms, between the first two evaluation ticks.
     */
    private static final long OPENING_MILLIS = 3000L;
    private static final int OPENING_END_TICK = 60;

    private static final int GENEROUS_BUDGET_PERCENT = 400;
    /**
     * A frame limit of half a tick: 25 ms of a tick of 50 ms.
     */
    private static final int HALF_FRAME_PERCENT = 50;

    /**
     * A capture time far over the budget of 25 ms of a tick of 50 ms.
     */
    private static final long SPIKE_CAPTURE_NANOS = 200_000_000L;
    /**
     * The simulation times of a tick of 50 ms with one predicted tick, a capture and a restore of 2 ms each and a rollback every tick: a work of
     * 26 ms over the budget of 25 ms, of 18 ms between the budget and the recovery share of 15 ms, and of 10 ms within the recovery share.
     */
    private static final long HEAVY_SIMULATION_NANOS = 20_000_000L;
    private static final long MIDDLE_SIMULATION_NANOS = 12_000_000L;
    /**
     * The measurements of one phase of a test, enough for the warm-up and for the running averages to reach the measured times.
     */
    private static final int PHASE_MEASUREMENTS = 128;
    /**
     * The restores of a span between two evaluations with a rollback every tick.
     */
    private static final int ROLLBACK_EVERY_TICK = EVALUATION_TICK;

    /**
     * The time of a part that wrote its values once and is copied at the later captures.
     */
    private static final long PART_WRITE_NANOS = 20_000_000L;
    private static final long PART_COPY_NANOS = 100_000L;

    /**
     * The costs of a light game: a capture of 1 ms, a simulation of 0.1 ms and a restore of 30 ms whose code did not run compiled yet.
     */
    private static final long LIGHT_CAPTURE_NANOS = 1_000_000L;
    private static final long LIGHT_SIMULATION_NANOS = 100_000L;
    private static final long COLD_RESTORE_NANOS = 30_000_000L;
    private static final int LIGHT_GAME_EVALUATIONS = 10;

    /**
     * A round trip within one tick.
     */
    private static final long LOCAL_ROUND_TRIP_MILLIS = 4;
    /**
     * The costs of a slow game at ticks of 20 ms: a simulation of 10.3 ms and a capture of 3.8 ms, a rollback frame of 17.9 ms with a snapshot
     * before every tick and of 28.2 ms every second tick.
     */
    private static final @NotNull TickRate SLOW_GAME_RATE = TickRate.ofMilliseconds(20);
    private static final long SLOW_GAME_CAPTURE_NANOS = 3_786_435L;
    private static final long SLOW_GAME_SIMULATION_NANOS = 10_327_699L;
    private static final int SLOW_GAME_INTERVAL = 2;
    /**
     * The costs of a game with a large state at ticks of 12 ms: a simulation of 4.1 ms and a capture of 9.5 ms. A capture before every tick
     * takes 9.5 ms per tick against the budget of 6 ms, a capture before 36 of the 166 ticks of a span, 22 %, 2.1 ms.
     */
    private static final @NotNull TickRate LARGE_GAME_RATE = TickRate.ofMicroseconds(12_000);
    private static final long LARGE_GAME_CAPTURE_NANOS = 9_450_335L;
    private static final long LARGE_GAME_SIMULATION_NANOS = 4_145_353L;
    private static final int LARGE_GAME_SPAN_CAPTURES = 36;
    private static final int WIDE_FRAME_PERCENT = 1000;

    /**
     * Writes and reads nothing; a part of the measured captures.
     */
    private static final class EmptyPart implements SnapshotContributor {
        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        }

        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) {
        }
    }

    /**
     * Chooses at an evaluation tick of the nominal rate with the round trip, the measured costs of a timeline with a snapshot interval and a
     * frame limit.
     */
    private static @NotNull InputMode chooseMode(@NotNull AdaptiveDelayPolicy policy, @NotNull SessionRules rules, int snapshotInterval,
                                                 int framePercent) {
        DelayChoice initial = policy.chooseInitial(rules);
        Timeline timeline = new Timeline(createGame(), snapshotInterval);
        TimelineCosts costs = TimelineCostsScenario.createCosts(timeline, CAPTURE_NANOS, RESTORE_NANOS, SIMULATION_NANOS);
        DelayContext context = new DelayContext(rules, new RollbackCostModel(costs), NOMINAL_RATE, initial);

        context.getCostModel().setFramePercent(framePercent);
        context.update(EVALUATION_TICK, NOMINAL_RATE, ROUND_TRIP_MILLIS, initial);

        return policy.choose(context).getMode();
    }

    /**
     * Chooses at an evaluation tick of the nominal rate with the round trip, from a current choice.
     */
    private static @NotNull DelayChoice evaluate(@NotNull AdaptiveDelayPolicy policy, @NotNull DelayContext context, @NotNull DelayChoice current,
                                                 int evaluation) {
        context.update(EVALUATION_TICK * evaluation, NOMINAL_RATE, ROUND_TRIP_MILLIS, current);

        return policy.choose(context);
    }

    /**
     * Creates the measured costs of a timeline with a snapshot before every tick.
     */
    private static @NotNull TimelineCosts createCosts() {
        return new Timeline(createGame()).getCosts();
    }

    /**
     * Creates the cost model of the measured costs of a timeline with a snapshot before every tick.
     */
    private static @NotNull RollbackCostModel createCostModel() {
        return new RollbackCostModel(createCosts());
    }

    /**
     * Adds the measurements of a span between two evaluations: the captures of the nominal time with a capture before every new tick, the
     * simulation time and a number of restores of the nominal time.
     */
    private static void addSpan(@NotNull TimelineCosts costs, long simulationNanos, int restores) {
        TimelineCostsScenario.addMeasurements(costs, CAPTURE_NANOS, simulationNanos, PHASE_MEASUREMENTS);
        TimelineCostsScenario.addNewTickCaptures(costs, EVALUATION_TICK);
        TimelineCostsScenario.addRestores(costs, RESTORE_NANOS, restores);
    }

    /**
     * Adds the measurements of a span between two evaluations to costs, then chooses at the span's end with a round trip within one tick.
     */
    private static @NotNull DelayChoice evaluateSpan(@NotNull AdaptiveDelayPolicy policy, @NotNull DelayContext context, @NotNull DelayChoice current,
                                                     int evaluation, long captureNanos, long simulationNanos, int newTickCaptures) {
        TickRate tickRate = context.getTickRate();
        int evaluationTicks = (int) tickRate.toTicks(TimeUnit.MILLISECONDS.toMicros(AdaptiveDelayPolicy.EVALUATION_MILLIS));

        TimelineCostsScenario.addMeasurements(context.getCostModel().getCosts(), captureNanos, simulationNanos, PHASE_MEASUREMENTS);
        TimelineCostsScenario.addNewTickCaptures(context.getCostModel().getCosts(), newTickCaptures);
        context.update(evaluationTicks * evaluation, tickRate, LOCAL_ROUND_TRIP_MILLIS, current);

        return policy.choose(context);
    }

    private static @NotNull SessionRules createRollbackRules() {
        return SessionRules.tickStamped(SessionRules.DEFAULT_MAXIMUM_DELAY, EnumSet.allOf(InputMode.class),
                                        SessionRules.DEFAULT_MAXIMUM_ROLLBACK_TICKS, SessionRules.DEFAULT_HASH_INTERVAL);
    }

    private static @NotNull Game createGame() {
        GameDefinition definition = new GameDefinition.Builder().setTickRate(NOMINAL_RATE).build();

        return Game.create(definition, new GameSetup.Builder(new MapReference("empty", 0L, new byte[0])).build());
    }

    @Test
    void a_tick_rate_change_chooses_again_at_the_new_tick_rate_between_evaluation_ticks() {
        AdaptiveDelayPolicy policy = new AdaptiveDelayPolicy();
        SessionRules rules = SessionRules.tickStamped(SessionRules.DEFAULT_MAXIMUM_DELAY, EnumSet.of(InputMode.DELAY),
                                                      SessionRules.DEFAULT_MAXIMUM_ROLLBACK_TICKS, SessionRules.DEFAULT_HASH_INTERVAL);
        DelayChoice choice = new DelayChoice(INITIAL_DELAY, InputMode.DELAY);
        DelayContext context = new DelayContext(rules, createCostModel(), NOMINAL_RATE, choice);
        int tick = EVALUATION_TICK;

        context.update(tick - 1, NOMINAL_RATE, ROUND_TRIP_MILLIS, choice);

        Assertions.assertFalse(context.isTickRateChanged());
        Assertions.assertSame(choice, policy.choose(context), "between evaluation ticks the choice stays");

        context.update(tick, NOMINAL_RATE, ROUND_TRIP_MILLIS, choice);
        choice = policy.choose(context);

        Assertions.assertEquals(NOMINAL_DELAY, choice.getDelay(), "the one-way time in ticks of the nominal rate and the margin");

        context.update(tick + 1, SLOW_RATE, ROUND_TRIP_MILLIS, choice);

        Assertions.assertTrue(context.isTickRateChanged());
        Assertions.assertEquals(SLOW_RATE, context.getTickRate());

        choice = policy.choose(context);

        Assertions.assertEquals(SLOW_DELAY, choice.getDelay(), "the same round trip is fewer ticks of the slower rate");
        Assertions.assertSame(InputMode.DELAY, choice.getMode());

        context.update(tick + 2, SLOW_RATE, ROUND_TRIP_MILLIS, choice);

        Assertions.assertFalse(context.isTickRateChanged(), "the change counts at its tick only");
        Assertions.assertSame(choice, policy.choose(context));
    }

    @Test
    void a_longer_snapshot_interval_counts_the_longer_re_simulation_of_a_rollback() {
        AdaptiveDelayPolicy policy = new AdaptiveDelayPolicy();
        SessionRules rules = SessionRules.tickStamped(SessionRules.DEFAULT_MAXIMUM_DELAY, EnumSet.allOf(InputMode.class),
                                                      SessionRules.DEFAULT_MAXIMUM_ROLLBACK_TICKS, SessionRules.DEFAULT_HASH_INTERVAL);

        policy.setWarmUp(1, 1);
        policy.setDelayEvaluations(1);

        // A frame limit of 25 ms; a rollback frame of one predicted tick takes 14 ms with a snapshot before every tick, 24.5 ms every 4 ticks
        // and 32.3 ms every 6.
        Assertions.assertSame(InputMode.ROLLBACK, chooseMode(policy, rules, Timeline.DEFAULT_SNAPSHOT_INTERVAL, HALF_FRAME_PERCENT));
        Assertions.assertSame(InputMode.ROLLBACK, chooseMode(policy, rules, AFFORDABLE_SNAPSHOT_INTERVAL, HALF_FRAME_PERCENT));
        Assertions.assertSame(InputMode.DELAY, chooseMode(policy, rules, UNAFFORDABLE_SNAPSHOT_INTERVAL, HALF_FRAME_PERCENT));
        Assertions.assertThrows(IllegalArgumentException.class, () -> createCostModel().setFramePercent(0));
    }

    @Test
    void the_one_way_ticks_beyond_the_rollback_target_become_delay() {
        AdaptiveDelayPolicy depthPolicy = new AdaptiveDelayPolicy();
        AdaptiveDelayPolicy targetPolicy = new AdaptiveDelayPolicy();
        SessionRules rules = createRollbackRules();
        DelayContext context = new DelayContext(rules, createCostModel(), NOMINAL_RATE, depthPolicy.chooseInitial(rules));

        targetPolicy.setRollbackTarget(ROLLBACK_TARGET);
        context.update(EVALUATION_TICK, NOMINAL_RATE, LONG_ROUND_TRIP_MILLIS, context.getCurrent());

        Assertions.assertEquals(new DelayChoice(AdaptiveDelayPolicy.ROLLBACK_DELAY, InputMode.ROLLBACK), depthPolicy.choose(context),
                                "the rules' rollback depth predicts every one-way tick");
        Assertions.assertEquals(new DelayChoice(ONE_WAY_TICKS - ROLLBACK_TARGET, InputMode.ROLLBACK), targetPolicy.choose(context));
        Assertions.assertThrows(IllegalArgumentException.class, () -> targetPolicy.setRollbackTarget(-1));
    }

    @Test
    void the_opening_target_holds_until_the_opening_ends() {
        AdaptiveDelayPolicy policy = new AdaptiveDelayPolicy();
        SessionRules rules = createRollbackRules();
        DelayContext context = new DelayContext(rules, createCostModel(), NOMINAL_RATE, policy.chooseInitial(rules));

        policy.setRollbackTarget(ROLLBACK_TARGET);
        policy.setOpening(OPENING_TARGET, OPENING_MILLIS);
        context.update(EVALUATION_TICK, NOMINAL_RATE, LONG_ROUND_TRIP_MILLIS, context.getCurrent());

        DelayChoice opening = policy.choose(context);

        Assertions.assertEquals(new DelayChoice(ONE_WAY_TICKS - OPENING_TARGET, InputMode.ROLLBACK), opening);

        context.update(OPENING_END_TICK - 1, NOMINAL_RATE, LONG_ROUND_TRIP_MILLIS, opening);

        Assertions.assertSame(opening, policy.choose(context), "between evaluation ticks the choice stays");

        context.update(OPENING_END_TICK, NOMINAL_RATE, LONG_ROUND_TRIP_MILLIS, opening);

        Assertions.assertEquals(new DelayChoice(ONE_WAY_TICKS - ROLLBACK_TARGET, InputMode.ROLLBACK), policy.choose(context),
                                "the end of the opening chooses again with the rollback target");
    }

    @Test
    void a_warm_up_spike_and_a_single_spike_keep_rollback_mode() {
        AdaptiveDelayPolicy policy = new AdaptiveDelayPolicy();
        SessionRules rules = createRollbackRules();
        TimelineCosts costs = createCosts();
        DelayChoice choice = policy.chooseInitial(rules);
        DelayContext context = new DelayContext(rules, new RollbackCostModel(costs), NOMINAL_RATE, choice);
        int evaluation = 1;

        TimelineCostsScenario.addMeasurements(costs, SPIKE_CAPTURE_NANOS, SIMULATION_NANOS, AdaptiveDelayPolicy.DEFAULT_WARM_UP_CAPTURES - 1);

        for (int index = 0; index < AdaptiveDelayPolicy.DEFAULT_DELAY_EVALUATIONS; index++) {
            choice = evaluate(policy, context, choice, evaluation++);

            Assertions.assertSame(InputMode.ROLLBACK, choice.getMode(), "the costs before the warm-up decide nothing");
        }

        TimelineCostsScenario.addMeasurements(costs, CAPTURE_NANOS, SIMULATION_NANOS, PHASE_MEASUREMENTS);

        for (int index = 0; index < AdaptiveDelayPolicy.DEFAULT_DELAY_EVALUATIONS; index++) {
            choice = evaluate(policy, context, choice, evaluation++);

            Assertions.assertSame(InputMode.ROLLBACK, choice.getMode(), "the warm costs within the budget keep rollback mode");
        }

        TimelineCostsScenario.addMeasurements(costs, SPIKE_CAPTURE_NANOS, SIMULATION_NANOS, PHASE_MEASUREMENTS);
        choice = evaluate(policy, context, choice, evaluation++);

        Assertions.assertSame(InputMode.ROLLBACK, choice.getMode(), "one evaluation over the budget switches nothing");

        TimelineCostsScenario.addMeasurements(costs, CAPTURE_NANOS, SIMULATION_NANOS, PHASE_MEASUREMENTS);
        choice = evaluate(policy, context, choice, evaluation++);

        TimelineCostsScenario.addMeasurements(costs, SPIKE_CAPTURE_NANOS, SIMULATION_NANOS, PHASE_MEASUREMENTS);

        for (int index = 1; index < AdaptiveDelayPolicy.DEFAULT_DELAY_EVALUATIONS; index++) {
            choice = evaluate(policy, context, choice, evaluation++);

            Assertions.assertSame(InputMode.ROLLBACK, choice.getMode(), "an evaluation within the budget starts the count again");
        }

        Assertions.assertFalse(policy.isOverBudget());
    }

    @Test
    void a_sustained_work_over_the_budget_switches_to_delay_mode_after_the_delay_evaluations() {
        AdaptiveDelayPolicy policy = new AdaptiveDelayPolicy();
        AdaptiveDelayPolicy generousPolicy = new AdaptiveDelayPolicy();
        SessionRules rules = createRollbackRules();
        TimelineCosts costs = createCosts();
        DelayChoice initial = policy.chooseInitial(rules);
        DelayChoice choice = initial;
        DelayContext context = new DelayContext(rules, new RollbackCostModel(costs), NOMINAL_RATE, initial);
        int evaluation = 1;

        generousPolicy.setBudgetPercent(GENEROUS_BUDGET_PERCENT);

        for (int index = 1; index < AdaptiveDelayPolicy.DEFAULT_DELAY_EVALUATIONS; index++) {
            addSpan(costs, HEAVY_SIMULATION_NANOS, ROLLBACK_EVERY_TICK);
            choice = evaluate(policy, context, choice, evaluation++);

            Assertions.assertSame(InputMode.ROLLBACK, choice.getMode());
            Assertions.assertFalse(policy.isOverBudget());
        }

        addSpan(costs, HEAVY_SIMULATION_NANOS, ROLLBACK_EVERY_TICK);
        choice = evaluate(policy, context, choice, evaluation++);

        Assertions.assertEquals(new DelayChoice(NOMINAL_DELAY, InputMode.DELAY), choice, "the one-way ticks and the margin");
        Assertions.assertTrue(policy.isOverBudget());

        for (int index = 0; index < AdaptiveDelayPolicy.DEFAULT_RECOVERY_EVALUATIONS; index++) {
            choice = evaluate(policy, context, choice, evaluation++);

            Assertions.assertSame(InputMode.DELAY, choice.getMode(), "the costs measured before the change decide nothing");
        }

        for (int index = 0; index < AdaptiveDelayPolicy.DEFAULT_DELAY_EVALUATIONS; index++) {
            Assertions.assertSame(InputMode.ROLLBACK, evaluate(generousPolicy, context, initial, evaluation++).getMode(),
                                  "a larger budget affords the work");
        }

        Assertions.assertThrows(IllegalArgumentException.class, () -> policy.setBudgetPercent(0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> policy.setDelayEvaluations(0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> policy.setWarmUp(-1, 0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> policy.setWarmUp(0, -1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> context.getCostModel().setWarmUpRestores(-1));
    }

    @Test
    void a_work_at_or_below_the_recovery_share_returns_to_rollback_mode_after_the_recovery_evaluations() {
        AdaptiveDelayPolicy policy = new AdaptiveDelayPolicy();
        SessionRules rules = createRollbackRules();
        TimelineCosts costs = createCosts();
        DelayChoice choice = policy.chooseInitial(rules);
        DelayContext context = new DelayContext(rules, new RollbackCostModel(costs), NOMINAL_RATE, choice);
        int evaluation = 1;

        for (int index = 0; index < AdaptiveDelayPolicy.DEFAULT_DELAY_EVALUATIONS; index++) {
            addSpan(costs, HEAVY_SIMULATION_NANOS, ROLLBACK_EVERY_TICK);
            choice = evaluate(policy, context, choice, evaluation++);
        }

        Assertions.assertSame(InputMode.DELAY, choice.getMode());

        TimelineCostsScenario.addMeasurements(costs, CAPTURE_NANOS, MIDDLE_SIMULATION_NANOS, PHASE_MEASUREMENTS);

        for (int index = 0; index < AdaptiveDelayPolicy.DEFAULT_RECOVERY_EVALUATIONS * 2; index++) {
            choice = evaluate(policy, context, choice, evaluation++);

            Assertions.assertSame(InputMode.DELAY, choice.getMode(), "the rate of rollback mode stays, the work above the recovery share");
        }

        TimelineCostsScenario.addMeasurements(costs, CAPTURE_NANOS, SIMULATION_NANOS, PHASE_MEASUREMENTS);

        for (int index = 1; index < AdaptiveDelayPolicy.DEFAULT_RECOVERY_EVALUATIONS; index++) {
            choice = evaluate(policy, context, choice, evaluation++);

            Assertions.assertSame(InputMode.DELAY, choice.getMode());
        }

        choice = evaluate(policy, context, choice, evaluation++);

        Assertions.assertEquals(new DelayChoice(AdaptiveDelayPolicy.ROLLBACK_DELAY, InputMode.ROLLBACK), choice);
        Assertions.assertFalse(policy.isOverBudget());

        for (int index = 0; index < AdaptiveDelayPolicy.DEFAULT_DELAY_EVALUATIONS * 2; index++) {
            addSpan(costs, MIDDLE_SIMULATION_NANOS, ROLLBACK_EVERY_TICK);
            choice = evaluate(policy, context, choice, evaluation++);

            Assertions.assertSame(InputMode.ROLLBACK, choice.getMode(), "a work within the budget keeps rollback mode");
        }

        Assertions.assertThrows(IllegalArgumentException.class, () -> policy.setRecoveryPercent(0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> policy.setRecoveryEvaluations(0));
    }

    @Test
    void a_rare_rollback_that_fits_into_a_tick_keeps_rollback_mode_and_a_rollback_every_tick_does_not() {
        AdaptiveDelayPolicy rarePolicy = new AdaptiveDelayPolicy();
        AdaptiveDelayPolicy frequentPolicy = new AdaptiveDelayPolicy();
        SessionRules rules = createRollbackRules();
        TimelineCosts rare = createCosts();
        TimelineCosts frequent = createCosts();
        DelayChoice initial = rarePolicy.chooseInitial(rules);
        DelayChoice rareChoice = initial;
        DelayChoice frequentChoice = initial;
        DelayContext rareContext = new DelayContext(rules, new RollbackCostModel(rare), NOMINAL_RATE, initial);
        DelayContext frequentContext = new DelayContext(rules, new RollbackCostModel(frequent), NOMINAL_RATE, initial);

        rareContext.getCostModel().setWarmUpRestores(1);
        frequentContext.getCostModel().setWarmUpRestores(1);
        TimelineCostsScenario.addRestores(rare, COLD_RESTORE_NANOS, 1);

        // A rollback frame of 32.2 ms fits into the tick of 50 ms; one rollback in 40 ticks adds 0.8 ms per tick, one every tick 31.1 ms.
        for (int evaluation = 1; evaluation <= LIGHT_GAME_EVALUATIONS; evaluation++) {
            TimelineCostsScenario.addMeasurements(rare, LIGHT_CAPTURE_NANOS, LIGHT_SIMULATION_NANOS, PHASE_MEASUREMENTS);
            TimelineCostsScenario.addMeasurements(frequent, LIGHT_CAPTURE_NANOS, LIGHT_SIMULATION_NANOS, PHASE_MEASUREMENTS);
            TimelineCostsScenario.addRestores(frequent, COLD_RESTORE_NANOS, ROLLBACK_EVERY_TICK);

            rareChoice     = evaluate(rarePolicy, rareContext, rareChoice, evaluation);
            frequentChoice = evaluate(frequentPolicy, frequentContext, frequentChoice, evaluation);

            Assertions.assertSame(InputMode.ROLLBACK, rareChoice.getMode(), "the measured restore of " + COLD_RESTORE_NANOS + " ns stays rare");
        }

        Assertions.assertFalse(rarePolicy.isOverBudget());
        Assertions.assertSame(InputMode.DELAY, frequentChoice.getMode());
        Assertions.assertTrue(frequentPolicy.isOverBudget());
    }

    @Test
    void a_restore_is_estimated_from_the_captures_until_the_warm_up_restores_were_measured() {
        AdaptiveDelayPolicy estimatedPolicy = new AdaptiveDelayPolicy();
        AdaptiveDelayPolicy measuredPolicy = new AdaptiveDelayPolicy();
        SessionRules rules = createRollbackRules();
        TimelineCosts estimated = createCosts();
        TimelineCosts measured = createCosts();
        TimelineCosts written = createCosts();
        SnapshotContributor part = new EmptyPart();
        DelayChoice initial = estimatedPolicy.chooseInitial(rules);
        DelayChoice estimatedChoice = initial;
        DelayChoice measuredChoice = initial;
        DelayContext estimatedContext = new DelayContext(rules, new RollbackCostModel(estimated), NOMINAL_RATE, initial);
        DelayContext measuredContext = new DelayContext(rules, new RollbackCostModel(measured), NOMINAL_RATE, initial);

        Assertions.assertEquals(TimelineCosts.UNKNOWN, estimated.estimateRestoreNanos(), "nothing to estimate before a capture");

        for (TimelineCosts costs : new TimelineCosts[]{estimated, measured}) {
            TimelineCostsScenario.addPart(costs, part, PART_WRITE_NANOS, false);

            for (int index = 1; index < PHASE_MEASUREMENTS; index++) {
                TimelineCostsScenario.addPart(costs, part, PART_COPY_NANOS, true);
            }
        }

        for (int index = 0; index < PHASE_MEASUREMENTS; index++) {
            TimelineCostsScenario.addPart(written, part, PART_COPY_NANOS, false);
        }

        for (TimelineCosts costs : new TimelineCosts[]{estimated, measured, written}) {
            TimelineCostsScenario.addMeasurements(costs, CAPTURE_NANOS, SIMULATION_NANOS, PHASE_MEASUREMENTS);
        }

        TimelineCostsScenario.addRestores(estimated, RESTORE_NANOS, RollbackCostModel.DEFAULT_WARM_UP_RESTORES - 1);
        TimelineCostsScenario.addRestores(measured, RESTORE_NANOS, RollbackCostModel.DEFAULT_WARM_UP_RESTORES);

        SnapshotPartCost partCost = estimated.getPartCosts().getFirst();

        Assertions.assertEquals(PART_WRITE_NANOS, partCost.getWriteNanos());
        Assertions.assertEquals(EmptyPart.class.getSimpleName(), partCost.getName(), "a part outside the pools and systems has its class name");
        Assertions.assertEquals(estimated.getCaptureNanos() + partCost.getWriteNanos() - partCost.getCaptureNanos(), estimated.estimateRestoreNanos(),
                                "the capture with the copied part written");
        Assertions.assertEquals(written.getCaptureNanos(), written.estimateRestoreNanos(), "the capture of parts that always write");
        Assertions.assertEquals(RollbackCostModel.DEFAULT_WARM_UP_RESTORES, measured.getRestoreCount());

        estimatedContext.getCostModel().setFramePercent(HALF_FRAME_PERCENT);
        measuredContext.getCostModel().setFramePercent(HALF_FRAME_PERCENT);

        // The estimated restore of 21.9 ms makes a rollback frame of 33.9 ms, over the frame limit of 25 ms; the measured one of 2 ms 14 ms.
        for (int index = 0; index < AdaptiveDelayPolicy.DEFAULT_DELAY_EVALUATIONS; index++) {
            estimatedChoice = evaluate(estimatedPolicy, estimatedContext, estimatedChoice, index + 1);
            measuredChoice  = evaluate(measuredPolicy, measuredContext, measuredChoice, index + 1);
        }

        Assertions.assertSame(InputMode.DELAY, estimatedChoice.getMode());
        Assertions.assertSame(InputMode.ROLLBACK, measuredChoice.getMode());
    }

    @Test
    void the_chosen_interval_keeps_or_returns_to_rollback_mode_where_the_previous_interval_does_not_fit() {
        AdaptiveDelayPolicy policy = new AdaptiveDelayPolicy();
        SessionRules rules = createRollbackRules();
        Timeline timeline = new Timeline(createGame(), SLOW_GAME_INTERVAL);
        TimelineCosts costs = TimelineCostsScenario.createCosts(timeline, SLOW_GAME_CAPTURE_NANOS, SLOW_GAME_CAPTURE_NANOS, SLOW_GAME_SIMULATION_NANOS);
        DelayChoice choice = policy.chooseInitial(rules);
        DelayContext context = new DelayContext(rules, new RollbackCostModel(costs), SLOW_GAME_RATE, choice);
        AdaptiveSnapshotInterval chooser = new AdaptiveSnapshotInterval(context.getCostModel());
        int evaluationTicks = (int) SLOW_GAME_RATE.toTicks(TimeUnit.MILLISECONDS.toMicros(AdaptiveSnapshotInterval.EVALUATION_MILLIS));
        int evaluation = 1;

        chooser.choose(0, 0, SLOW_GAME_RATE);

        for (int index = 0; index < AdaptiveDelayPolicy.DEFAULT_DELAY_EVALUATIONS; index++) {
            choice = evaluateSpan(policy, context, choice, evaluation++, SLOW_GAME_CAPTURE_NANOS, SLOW_GAME_SIMULATION_NANOS, 0);
        }

        Assertions.assertSame(InputMode.DELAY, choice.getMode(), "the rollback frame of 28.2 ms is over the frame limit of 20 ms");

        int chosen = chooser.choose(evaluationTicks, evaluationTicks, SLOW_GAME_RATE);

        Assertions.assertEquals(Timeline.DEFAULT_SNAPSHOT_INTERVAL, chosen, "the chooser counted no capture of the confirmed ticks");

        timeline.setSnapshotInterval(chosen);

        for (int index = 0; index < AdaptiveDelayPolicy.DEFAULT_RECOVERY_EVALUATIONS; index++) {
            choice = evaluateSpan(policy, context, choice, evaluation++, SLOW_GAME_CAPTURE_NANOS, SLOW_GAME_SIMULATION_NANOS, 0);
        }

        Assertions.assertSame(InputMode.ROLLBACK, choice.getMode(), "a capture before every tick of 3.8 ms within the recovery share of 6 ms");

        for (int index = 0; index < AdaptiveDelayPolicy.DEFAULT_DELAY_EVALUATIONS * 2; index++) {
            choice = evaluateSpan(policy, context, choice, evaluation++, SLOW_GAME_CAPTURE_NANOS, SLOW_GAME_SIMULATION_NANOS, 0);

            Assertions.assertSame(InputMode.ROLLBACK, choice.getMode(), "the rollback frame of 17.9 ms fits");
        }
    }

    @Test
    void the_work_counts_the_captures_per_tick_of_the_span_in_rollback_mode() {
        AdaptiveDelayPolicy confirmedPolicy = new AdaptiveDelayPolicy();
        AdaptiveDelayPolicy predictedPolicy = new AdaptiveDelayPolicy();
        AdaptiveDelayPolicy shortPolicy = new AdaptiveDelayPolicy();
        SessionRules rules = createRollbackRules();
        TimelineCosts confirmed = createCosts();
        TimelineCosts predicted = createCosts();
        TimelineCosts shortCosts = createCosts();
        DelayChoice initial = confirmedPolicy.chooseInitial(rules);
        DelayChoice confirmedChoice = initial;
        DelayChoice predictedChoice = initial;
        DelayContext confirmedContext = new DelayContext(rules, new RollbackCostModel(confirmed), LARGE_GAME_RATE, initial);
        DelayContext predictedContext = new DelayContext(rules, new RollbackCostModel(predicted), LARGE_GAME_RATE, initial);
        DelayContext shortContext = new DelayContext(rules, new RollbackCostModel(shortCosts), LARGE_GAME_RATE, initial);
        int evaluationTicks = (int) LARGE_GAME_RATE.toTicks(TimeUnit.MILLISECONDS.toMicros(AdaptiveDelayPolicy.EVALUATION_MILLIS));

        for (DelayContext context : new DelayContext[]{confirmedContext, predictedContext, shortContext}) {
            context.getCostModel().setFramePercent(WIDE_FRAME_PERCENT);
        }

        // The first span holds no rate: a capture before every tick.
        for (int evaluation = 1; evaluation <= AdaptiveDelayPolicy.DEFAULT_DELAY_EVALUATIONS * 2; evaluation++) {
            confirmedChoice = evaluateSpan(confirmedPolicy, confirmedContext, confirmedChoice, evaluation, LARGE_GAME_CAPTURE_NANOS,
                                           LARGE_GAME_SIMULATION_NANOS, LARGE_GAME_SPAN_CAPTURES);
            predictedChoice = evaluateSpan(predictedPolicy, predictedContext, predictedChoice, evaluation, LARGE_GAME_CAPTURE_NANOS,
                                           LARGE_GAME_SIMULATION_NANOS, evaluationTicks);

            Assertions.assertSame(InputMode.ROLLBACK, confirmedChoice.getMode(), "a capture before 22 % of the ticks");
        }

        Assertions.assertSame(InputMode.DELAY, predictedChoice.getMode(), "a capture before every predicted tick");

        // Evaluations at tick 0, without a span.
        for (int index = 0; index < AdaptiveDelayPolicy.DEFAULT_DELAY_EVALUATIONS; index++) {
            TimelineCostsScenario.addMeasurements(shortCosts, LARGE_GAME_CAPTURE_NANOS, LARGE_GAME_SIMULATION_NANOS, PHASE_MEASUREMENTS);
            shortContext.update(0, LARGE_GAME_RATE, LOCAL_ROUND_TRIP_MILLIS, initial);
            shortPolicy.choose(shortContext);
        }

        Assertions.assertTrue(shortPolicy.isOverBudget(), "without a rate a capture before every tick");
    }

    @Test
    void the_captures_per_tick_of_a_span_with_fewer_predicted_ticks_do_not_count_for_more_predicted_ticks() {
        AdaptiveDelayPolicy policy = new AdaptiveDelayPolicy();
        SessionRules rules = createRollbackRules();
        TimelineCosts costs = createCosts();
        DelayChoice choice = policy.chooseInitial(rules);
        DelayContext context = new DelayContext(rules, new RollbackCostModel(costs), LARGE_GAME_RATE, choice);
        int evaluationTicks = (int) LARGE_GAME_RATE.toTicks(TimeUnit.MILLISECONDS.toMicros(AdaptiveDelayPolicy.EVALUATION_MILLIS));
        int evaluation = 1;

        context.getCostModel().setFramePercent(WIDE_FRAME_PERCENT);

        // Without predicted ticks, a capture before 22 % of the ticks.
        for (int index = 0; index < AdaptiveDelayPolicy.DEFAULT_DELAY_EVALUATIONS * 2; index++) {
            choice = evaluateSpan(policy, context, choice, evaluation++, LARGE_GAME_CAPTURE_NANOS, LARGE_GAME_SIMULATION_NANOS,
                                  LARGE_GAME_SPAN_CAPTURES);
        }

        Assertions.assertSame(InputMode.ROLLBACK, choice.getMode());

        context.getCostModel().setFramePercent(HALF_FRAME_PERCENT);

        for (int index = 0; index < AdaptiveDelayPolicy.DEFAULT_DELAY_EVALUATIONS; index++) {
            choice = evaluateSpan(policy, context, choice, evaluation++, LARGE_GAME_CAPTURE_NANOS, LARGE_GAME_SIMULATION_NANOS,
                                  LARGE_GAME_SPAN_CAPTURES);
        }

        Assertions.assertSame(InputMode.DELAY, choice.getMode(), "the rollback frame over the frame limit");

        context.getCostModel().setFramePercent(WIDE_FRAME_PERCENT);

        // A longer round trip predicts ticks, each with a capture.
        for (int index = 0; index < AdaptiveDelayPolicy.DEFAULT_RECOVERY_EVALUATIONS * 2; index++) {
            TimelineCostsScenario.addMeasurements(costs, LARGE_GAME_CAPTURE_NANOS, LARGE_GAME_SIMULATION_NANOS, PHASE_MEASUREMENTS);
            context.update(evaluationTicks * evaluation++, LARGE_GAME_RATE, ROUND_TRIP_MILLIS, choice);
            choice = policy.choose(context);
        }

        Assertions.assertSame(InputMode.DELAY, choice.getMode(), "a capture before every predicted tick");
    }
}
