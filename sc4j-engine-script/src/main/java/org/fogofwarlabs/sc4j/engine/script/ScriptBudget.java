package org.fogofwarlabs.sc4j.engine.script;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the budget of every call from outside of a script machine ({@link ScriptMachine#setBudget}): a step limit and a soft fuel limit, which
 * end the call cleanly ({@link ScriptBudgetException}), and a hard fuel limit, which traps it ({@link ScriptTrapException}).
 * <p>
 * A step is one interrupt poll of QuickJS: a function call or a jump of the code (a loop test, the end of a loop body, a branch), so that a
 * short loop iteration takes two steps, or an element that some built-in functions visit. The steps of a call depend only on the code that it
 * runs, so machines whose heaps took different paths agree on them, unlike on fuel. QuickJS checks the step limit and the soft fuel limit
 * every 10,000 polls, so a call ends at the first check at or after a limit; code without polls, such as one long call of a built-in function,
 * takes no steps and runs on, so a call overshoots its soft fuel limit by up to some tens of millions and the hard fuel limit sits that far
 * above it. Without a soft limit ({@link #UNLIMITED_FUEL}) a finite hard limit is the only fuel bound, as for a call whose clean end the step
 * limit gives.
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
     * The budget without a limit, the budget of a new machine.
     */
    public static final @NotNull ScriptBudget UNLIMITED = new ScriptBudget(UNLIMITED_STEPS, UNLIMITED_FUEL, UNLIMITED_FUEL);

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
