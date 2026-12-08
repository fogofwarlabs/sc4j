package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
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
 * {@value #EVALUATION_MILLIS} ms of game time (as many ticks as that time takes at the game's current tick duration, at least one), at every
 * tick at which the game's tick duration changed and at the end of the opening, it converts the worst round trip time into the ticks an input
 * travels one way at the game's current tick duration and chooses:
 * <ul>
 *     <li>rollback mode, if the rules allow it and this machine can afford it: the one-way ticks beyond the rollback target become delay, at
 *     least {@value #ROLLBACK_DELAY} tick, and the rest is predicted; affordable means a tick's share of the snapshot captures (one capture per
 *     snapshot interval of the timeline's costs), a restore and the re-simulation of the predicted ticks plus the snapshot interval less one
 *     tick (a restore lies up to that many ticks before the first tick to run again) fit the budget, a share of a tick's time;</li>
 *     <li>delay mode otherwise: a delay of the one-way ticks plus {@value #DELAY_MARGIN}, so the remote inputs usually arrive in time.</li>
 * </ul>
 * The rollback target is the most ticks this machine predicts ({@link #setRollbackTarget}, by default the rules' rollback depth); during the
 * opening, the first {@link #getOpeningMillis()} ms of game time, it is the opening target ({@link #setOpening}). A game whose rollback work
 * exceeds the budget ({@link #setBudgetPercent}) once runs in delay mode for the rest of the game ({@link #isOverBudget()}), and the policy
 * logs it at INFO. The delay never exceeds the rules' maximum, and the target never exceeds the rules' rollback depth. Before the
 * first round trip measurement the policy keeps the current choice.
 * <p>
 * A policy keeps the state of one game: each session takes its own instance.
 */
public final class AdaptiveDelayPolicy implements DelayPolicy {
    /**
     * The game time between two choices, in milliseconds.
     */
    public static final long EVALUATION_MILLIS = 2000L;
    /**
     * The fewest ticks of delay in rollback mode.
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
     * The rollback target of a policy that sets none: the rules' rollback depth.
     */
    public static final int DEPTH_TARGET = Integer.MAX_VALUE;
    /**
     * The budget of a policy that sets none: the share of a tick's time that the rollback work of one tick may take, in percent.
     */
    public static final int DEFAULT_BUDGET_PERCENT = 50;

    private static final long PERCENT = 100L;

    private static final @NotNull Logger LOGGER = Logger.of(AdaptiveDelayPolicy.class);

    /**
     * Computes the rollback work of one tick in nanoseconds: a tick's share of the captures, a restore (a capture while none was measured) and the
     * re-simulation of the predicted ticks and of the ticks between the restored snapshot and the first tick to run again; {@code 0} while the
     * captures or the simulation were not measured.
     */
    private static long computeWorkNanos(@NotNull TimelineCosts costs, int predictedTicks) {
        long capture = costs.getCaptureNanos();
        long restore = costs.getRestoreNanos();
        long simulation = costs.getSimulationNanos();
        int interval = costs.getSnapshotInterval();

        if (capture == TimelineCosts.UNKNOWN || simulation == TimelineCosts.UNKNOWN) {
            return 0L;
        }

        long resimulatedTicks = predictedTicks + interval - 1L;

        return capture / interval + (restore == TimelineCosts.UNKNOWN ? capture : restore) + resimulatedTicks * simulation;
    }


    private int rollbackTarget;
    private int openingTarget;
    private long openingMillis;
    private int budgetPercent;

    private boolean overBudget;

    /**
     * Creates an {@link AdaptiveDelayPolicy} instance with the rules' rollback depth as its target, no opening and the default budget.
     */
    public AdaptiveDelayPolicy() {
        this.rollbackTarget = DEPTH_TARGET;
        this.openingTarget  = DEPTH_TARGET;
        this.openingMillis  = 0L;
        this.budgetPercent  = DEFAULT_BUDGET_PERCENT;

        this.overBudget = false;
    }

    /**
     * @return the most ticks this machine predicts after the opening, {@link #DEPTH_TARGET} for the rules' rollback depth
     */
    public int getRollbackTarget() {
        return this.rollbackTarget;
    }

    /**
     * Sets the most ticks this machine predicts after the opening: the one-way ticks beyond it become delay. A target above the rules' rollback
     * depth counts as the depth.
     *
     * @param rollbackTarget the ticks, {@code 0} or more, or {@link #DEPTH_TARGET}
     * @throws IllegalArgumentException if the target is negative
     */
    public void setRollbackTarget(int rollbackTarget) {
        if (rollbackTarget < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid rollback target: {0}", rollbackTarget);
        }

        this.rollbackTarget = rollbackTarget;
    }

    /**
     * @return the most ticks this machine predicts during the opening, {@link #DEPTH_TARGET} for the rules' rollback depth
     */
    public int getOpeningTarget() {
        return this.openingTarget;
    }

    /**
     * @return the game time of the opening in milliseconds, {@code 0} for none
     */
    public long getOpeningMillis() {
        return this.openingMillis;
    }

    /**
     * Sets the opening: during the first milliseconds of game time this machine predicts up to the opening target instead of the rollback
     * target. A target above the rules' rollback depth counts as the depth.
     *
     * @param openingTarget the ticks, {@code 0} or more, or {@link #DEPTH_TARGET}
     * @param openingMillis the game time of the opening in milliseconds, {@code 0} for none
     * @throws IllegalArgumentException if the target or the time is negative
     */
    public void setOpening(int openingTarget, long openingMillis) {
        if (openingTarget < 0 || openingMillis < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid opening: target {0}, {1} ms", openingTarget, openingMillis);
        }

        this.openingTarget = openingTarget;
        this.openingMillis = openingMillis;
    }

    /**
     * @return the share of a tick's time that the rollback work of one tick may take, in percent
     */
    public int getBudgetPercent() {
        return this.budgetPercent;
    }

    /**
     * Sets the share of a tick's time that the rollback work of one tick may take; a game whose work exceeds it runs in delay mode from then on.
     *
     * @param budgetPercent the share in percent, at least {@code 1}
     * @throws IllegalArgumentException if the share is below {@code 1}
     */
    public void setBudgetPercent(int budgetPercent) {
        if (budgetPercent < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid budget: {0} %", budgetPercent);
        }

        this.budgetPercent = budgetPercent;
    }

    /**
     * @return {@code true} if the rollback work of this game exceeded the budget, so that the policy keeps delay mode for the rest of the game,
     *         {@code false} otherwise
     */
    public boolean isOverBudget() {
        return this.overBudget;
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
     * Chooses every {@value #EVALUATION_MILLIS} ms of game time, at a change of the game's tick duration and at the end of the opening from the
     * measured round trip time and costs at the current tick duration, otherwise keeps the current choice.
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
        int tick = context.getTick();
        long evaluationTicks = Math.max(1L, tickRate.toTicks(TimeUnit.MILLISECONDS.toMicros(EVALUATION_MILLIS)));
        long openingTicks = tickRate.toTicks(TimeUnit.MILLISECONDS.toMicros(this.openingMillis));
        boolean evaluated = tick % evaluationTicks == 0 || context.isTickRateChanged() || (this.openingMillis > 0 && tick == openingTicks);

        if (!evaluated || roundTripMillis == PeerTiming.UNKNOWN_ROUND_TRIP) {
            return current;
        }

        int oneWayTicks = (int) tickRate.toTicks(TimeUnit.MILLISECONDS.toMicros(roundTripMillis) / 2L);
        int maximumDelay = rules.getMaximumDelay();
        int depth = rules.getMaximumRollbackTicks();

        if (rules.isAllowed(InputMode.ROLLBACK) && !this.overBudget) {
            int target = Math.min(tick < openingTicks ? this.openingTarget : this.rollbackTarget, depth);
            int delay = Math.min(Math.max(ROLLBACK_DELAY, oneWayTicks - target), maximumDelay);
            int predictedTicks = Math.max(0, oneWayTicks - delay);

            if (predictedTicks <= depth) {
                long work = computeWorkNanos(context.getCosts(), predictedTicks);
                long budget = tickRate.toNanoseconds(1L) * this.budgetPercent / PERCENT;

                if (work <= budget) {
                    return this.choose(current, delay, InputMode.ROLLBACK);
                }

                this.overBudget = true;
                LOGGER.info("ROLLBACK: rollback work of {0} ns per tick over the budget of {1} ns at tick {2}, delay mode for the rest of the game.",
                            work, budget, tick);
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
}
