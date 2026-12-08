package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.session.InputMode;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.engine.timeline.Timeline;
import org.fogofwarlabs.sc4j.engine.timeline.TimelineCosts;
import org.fogofwarlabs.sc4j.engine.timeline.TimelineCostsScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;

/**
 * Tests that the {@link AdaptiveDelayPolicy} converts the round trip to ticks at the tick rate of its context and chooses again at a tick whose
 * rate changed, between its evaluation ticks, that it counts the longer re-simulation of a longer snapshot interval, that the one-way ticks
 * beyond its rollback target and its opening target become delay, and that a game over its budget stays in delay mode.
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
    private static final long EXPENSIVE_SIMULATION_NANOS = 40_000_000L;
    private static final int GENEROUS_BUDGET_PERCENT = 400;

    @Test
    void a_tick_rate_change_chooses_again_at_the_new_tick_rate_between_evaluation_ticks() {
        AdaptiveDelayPolicy policy = new AdaptiveDelayPolicy();
        SessionRules rules = SessionRules.tickStamped(SessionRules.DEFAULT_MAXIMUM_DELAY, EnumSet.of(InputMode.DELAY),
                                                      SessionRules.DEFAULT_MAXIMUM_ROLLBACK_TICKS, SessionRules.DEFAULT_HASH_INTERVAL);
        DelayChoice choice = new DelayChoice(INITIAL_DELAY, InputMode.DELAY);
        DelayContext context = new DelayContext(rules, new Timeline(createGame()).getCosts(), NOMINAL_RATE, choice);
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

        // A tick of 50 ms affords 25 ms; one predicted tick costs 8 ms with a snapshot before every tick, 18.5 ms every 4 ticks, 26.3 ms every 6.
        Assertions.assertSame(InputMode.ROLLBACK, chooseMode(policy, rules, Timeline.DEFAULT_SNAPSHOT_INTERVAL));
        Assertions.assertSame(InputMode.ROLLBACK, chooseMode(policy, rules, AFFORDABLE_SNAPSHOT_INTERVAL));
        Assertions.assertSame(InputMode.DELAY, chooseMode(policy, rules, UNAFFORDABLE_SNAPSHOT_INTERVAL));
    }

    @Test
    void the_one_way_ticks_beyond_the_rollback_target_become_delay() {
        AdaptiveDelayPolicy depthPolicy = new AdaptiveDelayPolicy();
        AdaptiveDelayPolicy targetPolicy = new AdaptiveDelayPolicy();
        SessionRules rules = createRollbackRules();
        DelayContext context = new DelayContext(rules, new Timeline(createGame()).getCosts(), NOMINAL_RATE, depthPolicy.chooseInitial(rules));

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
        DelayContext context = new DelayContext(rules, new Timeline(createGame()).getCosts(), NOMINAL_RATE, policy.chooseInitial(rules));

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
    void a_game_over_the_budget_stays_in_delay_mode_for_the_rest_of_the_game() {
        AdaptiveDelayPolicy policy = new AdaptiveDelayPolicy();
        AdaptiveDelayPolicy generousPolicy = new AdaptiveDelayPolicy();
        SessionRules rules = createRollbackRules();
        Timeline timeline = new Timeline(createGame());
        TimelineCosts expensive = TimelineCostsScenario.createCosts(timeline, CAPTURE_NANOS, RESTORE_NANOS, EXPENSIVE_SIMULATION_NANOS);
        TimelineCosts cheap = TimelineCostsScenario.createCosts(timeline, CAPTURE_NANOS, RESTORE_NANOS, SIMULATION_NANOS);
        DelayChoice initial = policy.chooseInitial(rules);
        DelayContext expensiveContext = new DelayContext(rules, expensive, NOMINAL_RATE, initial);
        DelayContext cheapContext = new DelayContext(rules, cheap, NOMINAL_RATE, initial);

        generousPolicy.setBudgetPercent(GENEROUS_BUDGET_PERCENT);
        expensiveContext.update(EVALUATION_TICK, NOMINAL_RATE, ROUND_TRIP_MILLIS, initial);

        Assertions.assertSame(InputMode.ROLLBACK, generousPolicy.choose(expensiveContext).getMode(), "a larger budget affords the work");
        Assertions.assertSame(InputMode.DELAY, policy.choose(expensiveContext).getMode());
        Assertions.assertTrue(policy.isOverBudget());
        Assertions.assertFalse(generousPolicy.isOverBudget());

        cheapContext.update(EVALUATION_TICK * 2, NOMINAL_RATE, ROUND_TRIP_MILLIS, initial);

        Assertions.assertSame(InputMode.DELAY, policy.choose(cheapContext).getMode(), "the game stays in delay mode once over the budget");
        Assertions.assertSame(InputMode.ROLLBACK, new AdaptiveDelayPolicy().choose(cheapContext).getMode());
        Assertions.assertThrows(IllegalArgumentException.class, () -> policy.setBudgetPercent(0));
    }


    /**
     * Chooses at an evaluation tick of the nominal rate with the round trip and the measured costs of a timeline with a snapshot interval.
     */
    private static @NotNull InputMode chooseMode(@NotNull AdaptiveDelayPolicy policy, @NotNull SessionRules rules, int snapshotInterval) {
        DelayChoice initial = policy.chooseInitial(rules);
        Timeline timeline = new Timeline(createGame(), snapshotInterval);
        TimelineCosts costs = TimelineCostsScenario.createCosts(timeline, CAPTURE_NANOS, RESTORE_NANOS, SIMULATION_NANOS);
        DelayContext context = new DelayContext(rules, costs, NOMINAL_RATE, initial);

        context.update(EVALUATION_TICK, NOMINAL_RATE, ROUND_TRIP_MILLIS, initial);

        return policy.choose(context).getMode();
    }

    private static @NotNull SessionRules createRollbackRules() {
        return SessionRules.tickStamped(SessionRules.DEFAULT_MAXIMUM_DELAY, EnumSet.allOf(InputMode.class),
                                        SessionRules.DEFAULT_MAXIMUM_ROLLBACK_TICKS, SessionRules.DEFAULT_HASH_INTERVAL);
    }

    private static @NotNull Game createGame() {
        GameDefinition definition = new GameDefinition.Builder().setTickRate(NOMINAL_RATE).build();

        return Game.create(definition, new GameSetup.Builder(new MapReference("empty", new byte[0])).build());
    }
}
