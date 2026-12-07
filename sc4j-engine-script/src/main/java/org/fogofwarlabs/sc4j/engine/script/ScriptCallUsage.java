package org.fogofwarlabs.sc4j.engine.script;

import org.jetbrains.annotations.NotNull;

/**
 * Represents the steps and the fuel that a call of a script machine used, with the budget of the call ({@link ScriptMachine#getLastCallUsage()},
 * {@link ScriptMachine#getRunningCallUsage()}). The steps depend only on the code that ran; the fuel also depends on the history of the heap.
 */
public final class ScriptCallUsage {
    private final long steps;
    private final long fuel;

    private final @NotNull ScriptBudget budget;

    /**
     * Creates a {@link ScriptCallUsage} instance.
     *
     * @param steps  the steps that the call took
     * @param fuel   the fuel that the call used
     * @param budget the budget of the call
     */
    ScriptCallUsage(long steps, long fuel, @NotNull ScriptBudget budget) {
        this.steps = steps;
        this.fuel  = fuel;

        this.budget = budget;
    }

    /**
     * @return the steps that the call took
     */
    public long getSteps() {
        return this.steps;
    }

    /**
     * @return the fuel that the call used
     */
    public long getFuel() {
        return this.fuel;
    }

    /**
     * @return the budget of the call
     */
    public @NotNull ScriptBudget getBudget() {
        return this.budget;
    }


    /**
     * Computes the share of the step limit that the steps take: {@code 1} at the limit, close to {@code 0} for
     * {@link ScriptBudget#UNLIMITED_STEPS}.
     *
     * @return the steps divided by the step limit
     */
    public double computeStepShare() {
        return (double) this.steps / this.budget.getStepLimit();
    }

    /**
     * Computes the share of the fuel limit that ends the call first ({@link ScriptBudget#getEffectiveFuelLimit()}) that the fuel takes:
     * {@code 1} at the limit, close to {@code 0} for {@link ScriptBudget#UNLIMITED_FUEL}.
     *
     * @return the fuel divided by the fuel limit that ends the call first
     */
    public double computeFuelShare() {
        return (double) this.fuel / this.budget.getEffectiveFuelLimit();
    }

    /**
     * Creates a {@link ScriptCallUsage} instance of the steps and the fuel that the call used after an earlier usage of the same call, with
     * the same budget.
     *
     * @param earlier the earlier usage of the same call
     * @return the created {@link ScriptCallUsage} instance
     */
    public @NotNull ScriptCallUsage subtract(@NotNull ScriptCallUsage earlier) {
        return new ScriptCallUsage(this.steps - earlier.steps, this.fuel - earlier.fuel, this.budget);
    }
}
