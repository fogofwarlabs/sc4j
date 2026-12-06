package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.game.TickRate;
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
 * rate changed, between its evaluation ticks, and that it counts the longer re-simulation of a longer snapshot interval.
 */
final class AdaptiveDelayPolicyTest {
    private static final @NotNull TickRate NOMINAL_RATE = TickRate.ofMilliseconds(42);
    private static final @NotNull TickRate SLOW_RATE = TickRate.ofMilliseconds(84);

    private static final long ROUND_TRIP_MILLIS = 168;
    private static final int INITIAL_DELAY = 2;
    private static final int NOMINAL_DELAY = 3;
    private static final int SLOW_DELAY = 2;

    private static final long CAPTURE_NANOS = 2_000_000L;
    private static final long RESTORE_NANOS = 2_000_000L;
    private static final long SIMULATION_NANOS = 4_000_000L;
    private static final int AFFORDABLE_SNAPSHOT_INTERVAL = 4;
    private static final int UNAFFORDABLE_SNAPSHOT_INTERVAL = 6;

    @Test
    void a_tick_rate_change_chooses_again_at_the_new_tick_rate_between_evaluation_ticks() {
        AdaptiveDelayPolicy policy = new AdaptiveDelayPolicy();
        SessionRules rules = SessionRules.tickStamped(SessionRules.DEFAULT_MAXIMUM_DELAY, EnumSet.of(InputMode.DELAY),
                                                      SessionRules.DEFAULT_MAXIMUM_ROLLBACK_TICKS, SessionRules.DEFAULT_HASH_INTERVAL);
        DelayChoice choice = new DelayChoice(INITIAL_DELAY, InputMode.DELAY);
        DelayContext context = new DelayContext(rules, new Timeline(createGame()).getCosts(), NOMINAL_RATE, choice);
        int tick = AdaptiveDelayPolicy.EVALUATION_INTERVAL;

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

        // A tick of 42 ms affords 21 ms; one predicted tick costs 8 ms with a snapshot before every tick, 18.5 ms every 4 ticks, 26.3 ms every 6.
        Assertions.assertSame(InputMode.ROLLBACK, chooseMode(policy, rules, Timeline.DEFAULT_SNAPSHOT_INTERVAL));
        Assertions.assertSame(InputMode.ROLLBACK, chooseMode(policy, rules, AFFORDABLE_SNAPSHOT_INTERVAL));
        Assertions.assertSame(InputMode.DELAY, chooseMode(policy, rules, UNAFFORDABLE_SNAPSHOT_INTERVAL));
    }


    /**
     * Chooses at an evaluation tick of the nominal rate with the round trip and the measured costs of a timeline with a snapshot interval.
     */
    private static @NotNull InputMode chooseMode(@NotNull AdaptiveDelayPolicy policy, @NotNull SessionRules rules, int snapshotInterval) {
        DelayChoice initial = policy.chooseInitial(rules);
        TimelineCosts costs = TimelineCostsScenario.createCosts(snapshotInterval, CAPTURE_NANOS, RESTORE_NANOS, SIMULATION_NANOS);
        DelayContext context = new DelayContext(rules, costs, NOMINAL_RATE, initial);

        context.update(AdaptiveDelayPolicy.EVALUATION_INTERVAL, NOMINAL_RATE, ROUND_TRIP_MILLIS, initial);

        return policy.choose(context).getMode();
    }

    private static @NotNull Game createGame() {
        GameDefinition definition = new GameDefinition.Builder().setTickRate(NOMINAL_RATE).build();

        return Game.create(definition, new GameSetup.Builder(new MapReference("empty", new byte[0])).build());
    }
}
