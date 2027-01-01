package org.fogofwarlabs.sc4j.engine.script;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the budget of every call from outside of a script machine ({@link ScriptMachine#setBudget}): a step limit and a soft fuel limit, which
 * end the call cleanly ({@link ScriptBudgetException}), and a hard fuel limit, which traps it ({@link ScriptTrapException}).
 * <p>
 * A step is one interrupt poll of QuickJS: a function call, a jump of the code (a loop test, the end of a loop body, a branch) or an element
 * that some built-in functions visit; a short loop iteration takes two steps. The steps of a call depend only on the code that it runs, so
 * machines with different heaps agree on them, unlike on fuel.
 * <p>
 * The step limit and the soft fuel limit are checked every 10,000 polls, so a call ends at the first check at or after a limit. Code without
 * polls, such as one long call of a built-in function, takes no steps; a call can overshoot its soft fuel limit by some tens of millions, and
 * the hard fuel limit sits that far above it. Without a soft limit ({@link #UNLIMITED_FUEL}) a finite hard limit is the only fuel bound.
 */
public final class ScriptBudget {
    /**
     * The step limit that ends no call.
     */
    public static final long UNLIMITED_STEPS = Long.MAX_VALUE;
    /**
     * The fuel limit that ends no call.
     */
    public static final long UNLIMITED_FUEL = Long.MAX_VALUE;

    /**
     * The hard fuel limit of {@link #ofSteps} for each step of its step limit.
     */
    private static final long HARD_FUEL_PER_STEP = 40_000L;

    /**
     * The budget without a limit, the budget of a new machine.
     */
    public static final @NotNull ScriptBudget UNLIMITED = new ScriptBudget(UNLIMITED_STEPS, UNLIMITED_FUEL, UNLIMITED_FUEL);

    /**
     * Creates a {@link ScriptBudget} instance with a step limit, no soft fuel limit and a hard fuel limit of {@code 40,000} for each step of the step
     * limit, which traps a call that runs long without a check of its steps. If that product exceeds the range of a {@code long}, there is no
     * hard fuel limit.
     *
     * @param stepLimit the steps after which a call is ended cleanly, or {@link #UNLIMITED_STEPS}
     * @return the created {@link ScriptBudget} instance
     * @throws IllegalArgumentException if the limit is not positive
     */
    public static @NotNull ScriptBudget ofSteps(long stepLimit) {
        return of(stepLimit, UNLIMITED_FUEL, stepLimit > UNLIMITED_FUEL / HARD_FUEL_PER_STEP ? UNLIMITED_FUEL : stepLimit * HARD_FUEL_PER_STEP);
    }

    /**
     * Creates a {@link ScriptBudget} instance.
     *
     * @param stepLimit     the steps after which a call is ended cleanly, or {@link #UNLIMITED_STEPS}
     * @param softFuelLimit the fuel after which a call is ended cleanly, or {@link #UNLIMITED_FUEL}
     * @param hardFuelLimit the fuel after which a call traps, at least a finite soft limit, or {@link #UNLIMITED_FUEL}
     * @return the created {@link ScriptBudget} instance
     * @throws IllegalArgumentException if a limit is not positive or the hard fuel limit is below a finite soft fuel limit
     */
    public static @NotNull ScriptBudget of(long stepLimit, long softFuelLimit, long hardFuelLimit) {
        if (stepLimit < 1) {
            throw Exceptions.newIllegalArgumentException("The step limit {0} is not positive", stepLimit);
        }

        if (softFuelLimit < 1 || hardFuelLimit < 1 || softFuelLimit != UNLIMITED_FUEL && hardFuelLimit < softFuelLimit) {
            throw Exceptions.newIllegalArgumentException("The fuel limits {0} and {1} are not positive and ascending", softFuelLimit, hardFuelLimit);
        }

        return new ScriptBudget(stepLimit, softFuelLimit, hardFuelLimit);
    }


    private final long stepLimit;
    private final long softFuelLimit;
    private final long hardFuelLimit;

    private ScriptBudget(long stepLimit, long softFuelLimit, long hardFuelLimit) {
        this.stepLimit     = stepLimit;
        this.softFuelLimit = softFuelLimit;
        this.hardFuelLimit = hardFuelLimit;
    }

    /**
     * @return the steps after which a call is ended cleanly, or {@link #UNLIMITED_STEPS}
     */
    public long getStepLimit() {
        return this.stepLimit;
    }

    /**
     * @return the fuel after which a call is ended cleanly, or {@link #UNLIMITED_FUEL}
     */
    public long getSoftFuelLimit() {
        return this.softFuelLimit;
    }

    /**
     * @return the fuel after which a call traps, or {@link #UNLIMITED_FUEL}
     */
    public long getHardFuelLimit() {
        return this.hardFuelLimit;
    }

    /**
     * @return the fuel limit that ends a call first: the soft fuel limit, or the hard fuel limit without a soft one
     */
    public long getEffectiveFuelLimit() {
        return this.softFuelLimit != UNLIMITED_FUEL ? this.softFuelLimit : this.hardFuelLimit;
    }


    /**
     * Creates a {@link ScriptBudget} instance with another step limit and the fuel limits of this budget.
     *
     * @param stepLimit the steps after which a call is ended cleanly, or {@link #UNLIMITED_STEPS}
     * @return the created {@link ScriptBudget} instance
     * @throws IllegalArgumentException if the limit is not positive
     */
    public @NotNull ScriptBudget withStepLimit(long stepLimit) {
        return of(stepLimit, this.softFuelLimit, this.hardFuelLimit);
    }

    /**
     * Creates a {@link ScriptBudget} instance with other fuel limits and the step limit of this budget.
     *
     * @param softFuelLimit the fuel after which a call is ended cleanly, or {@link #UNLIMITED_FUEL}
     * @param hardFuelLimit the fuel after which a call traps, at least a finite soft limit, or {@link #UNLIMITED_FUEL}
     * @return the created {@link ScriptBudget} instance
     * @throws IllegalArgumentException if a limit is not positive or the hard fuel limit is below a finite soft fuel limit
     */
    public @NotNull ScriptBudget withFuelLimits(long softFuelLimit, long hardFuelLimit) {
        return of(this.stepLimit, softFuelLimit, hardFuelLimit);
    }
}
