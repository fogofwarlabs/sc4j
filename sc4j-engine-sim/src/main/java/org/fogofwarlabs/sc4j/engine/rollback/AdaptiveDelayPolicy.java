package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.session.InputMode;
import org.fogofwarlabs.sc4j.engine.session.PeerTiming;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.engine.timeline.TimelineCosts;
import org.jetbrains.annotations.NotNull;

import java.util.concurrent.TimeUnit;

/**
 * Chooses the local input delay and mode from the measured costs, the engine default {@link DelayPolicy}. It starts in rollback mode with a
 * delay of {@value #ROLLBACK_DELAY} tick when the rules allow it, otherwise in delay mode with a delay of {@value #INITIAL_DELAY} ticks. Every
 * {@value #EVALUATION_MILLIS} ms of game time (as many ticks as that time takes at the game's current tick duration, at least one), and at
 * every tick at which the game's tick duration changed, it converts the worst round trip time into the ticks an input travels one way at the
 * game's current tick duration and chooses:
 * <ul>
 *     <li>rollback mode, if the rules allow it and this machine can afford it: a delay of {@value #ROLLBACK_DELAY} tick, longer only when the
 *     one-way ticks exceed the rules' rollback depth; affordable means a tick's share of the snapshot captures (one capture per snapshot
 *     interval of the timeline's costs), a restore and the re-simulation of the predicted ticks plus the snapshot interval less one tick (a
 *     restore lies up to that many ticks before the first tick to run again) fit {@value #BUDGET_PERCENT}% of a tick's time;</li>
 *     <li>delay mode otherwise: a delay of the one-way ticks plus {@value #DELAY_MARGIN}, so the remote inputs usually arrive in time.</li>
 * </ul>
 * The delay never exceeds the rules' maximum. Before the first round trip measurement the policy keeps the current choice.
 */
public final class AdaptiveDelayPolicy implements DelayPolicy {
    /**
     * The game time between two choices, in milliseconds.
     */
    public static final long EVALUATION_MILLIS = 2000L;
    /**
     * The input delay of rollback mode while the one-way ticks fit the rollback depth.
     */
    public static final int ROLLBACK_DELAY = 1;
    /**
     * The input delay of delay mode before the first choice.
     */
    public static final int INITIAL_DELAY = 2;
    /**
     * The ticks of delay mode beyond the one-way ticks.
     */
    public static final int DELAY_MARGIN = 1;
    /**
     * The share of a tick's time that the rollback work of one tick may take, in percent.
     */
    public static final int BUDGET_PERCENT = 50;

    private static final long PERCENT = 100L;

    /**
     * Creates an {@link AdaptiveDelayPolicy} instance.
     */
    public AdaptiveDelayPolicy() {
    }


    /**
     * Chooses the delay and the mode for the local inputs from the first tick on, before anything is measured.
     * <p>
     * Chooses rollback mode with the rollback delay if the rules allow it, otherwise delay mode with the initial delay, within the rules' maximum
     * delay.
     *
     * @param rules the session's rules
     * @return the choice
     */
    @Override
    public @NotNull DelayChoice chooseInitial(@NotNull SessionRules rules) {
        if (rules.isAllowed(InputMode.ROLLBACK)) {
            return new DelayChoice(Math.min(ROLLBACK_DELAY, rules.getMaximumDelay()), InputMode.ROLLBACK);
        }

        return new DelayChoice(Math.min(INITIAL_DELAY, rules.getMaximumDelay()), InputMode.DELAY);
    }

    /**
     * Chooses the delay and the mode for the local inputs from the context's tick on.
     * <p>
     * Chooses every {@value #EVALUATION_MILLIS} ms of game time and at a change of the game's tick duration from the measured round trip time and
     * costs at the current tick duration, otherwise keeps the current choice.
     *
     * @param context what the session measured, with the current choice
     * @return the choice, the current one to keep it
     */
    @Override
    public @NotNull DelayChoice choose(@NotNull DelayContext context) {
        long roundTripMillis = context.getRoundTripMillis();
        TickRate tickRate = context.getTickRate();
        SessionRules rules = context.getRules();
        DelayChoice current = context.getCurrent();
        long evaluationTicks = Math.max(1L, tickRate.toTicks(TimeUnit.MILLISECONDS.toMicros(EVALUATION_MILLIS)));

        if ((context.getTick() % evaluationTicks != 0 && !context.isTickRateChanged()) || roundTripMillis == PeerTiming.UNKNOWN_ROUND_TRIP) {
            return current;
        }

        int oneWayTicks = (int) tickRate.toTicks(TimeUnit.MILLISECONDS.toMicros(roundTripMillis) / 2L);
        int maximumDelay = rules.getMaximumDelay();

        if (rules.isAllowed(InputMode.ROLLBACK)) {
            int delay = Math.min(Math.max(ROLLBACK_DELAY, oneWayTicks - rules.getMaximumRollbackTicks()), maximumDelay);
            int predictedTicks = Math.max(0, oneWayTicks - delay);

            if (predictedTicks <= rules.getMaximumRollbackTicks() && this.isAffordable(context.getCosts(), tickRate, predictedTicks)) {
                return this.choose(current, delay, InputMode.ROLLBACK);
            }
        }

        return this.choose(current, Math.min(oneWayTicks + DELAY_MARGIN, maximumDelay), InputMode.DELAY);
    }

    /**
     * Returns the current choice if it has the delay and the mode, so that an unchanged choice allocates nothing.
     */
    private @NotNull DelayChoice choose(@NotNull DelayChoice current, int delay, @NotNull InputMode mode) {
        return current.getDelay() == delay && current.getMode() == mode ? current : new DelayChoice(delay, mode);
    }

    /**
     * Tests whether the rollback work of one tick fits the budget: a tick's share of the captures, a restore (a capture while none was measured)
     * and the re-simulation of the predicted ticks and of the ticks between the restored snapshot and the first tick to run again.
     */
    private boolean isAffordable(@NotNull TimelineCosts costs, @NotNull TickRate tickRate, int predictedTicks) {
        long capture = costs.getCaptureNanos();
        long restore = costs.getRestoreNanos();
        long simulation = costs.getSimulationNanos();
        int interval = costs.getSnapshotInterval();

        if (capture == TimelineCosts.UNKNOWN || simulation == TimelineCosts.UNKNOWN) {
            return true;
        }

        long resimulatedTicks = predictedTicks + interval - 1L;
        long work = capture / interval + (restore == TimelineCosts.UNKNOWN ? capture : restore) + resimulatedTicks * simulation;
        long budget = tickRate.toNanoseconds(1L) * BUDGET_PERCENT / PERCENT;

        return work <= budget;
    }
}
