package org.fogofwarlabs.sc4j.engine.script;

import org.jetbrains.annotations.NotNull;

/**
 * Represents the steps and the fuel that a call of a script machine used, with the step limit and the hard fuel limit of the call
 * ({@link ScriptMachine#getLastCallUsage()}, {@link ScriptMachine#getRunningCallUsage()}). The steps depend only on the code that ran; the fuel
 * also depends on the history of the heap.
 */
public final class ScriptCallUsage {
    private final long steps;
    private final long fuel;

    private final long stepLimit;
    private final long hardFuelLimit;

    /**
     * Creates a {@link ScriptCallUsage} instance.
     *
     * @param steps         the steps that the call took
     * @param fuel          the fuel that the call used
     * @param stepLimit     the step limit of the call, or {@link ScriptMachine#UNLIMITED_STEPS}
     * @param hardFuelLimit the hard fuel limit of the call, or {@link ScriptMachine#UNLIMITED_FUEL}
     */
    ScriptCallUsage(long steps, long fuel, long stepLimit, long hardFuelLimit) {
        this.steps = steps;
        this.fuel  = fuel;

        this.stepLimit     = stepLimit;
        this.hardFuelLimit = hardFuelLimit;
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
     * @return the step limit of the call, or {@link ScriptMachine#UNLIMITED_STEPS}
     */
    public long getStepLimit() {
        return this.stepLimit;
    }

    /**
     * @return the hard fuel limit of the call, or {@link ScriptMachine#UNLIMITED_FUEL}
     */
    public long getHardFuelLimit() {
        return this.hardFuelLimit;
    }


    /**
     * Computes the share of the step limit that the steps take: {@code 1} at the limit, close to {@code 0} for
     * {@link ScriptMachine#UNLIMITED_STEPS}.
     *
     * @return the steps divided by the step limit
     */
    public double computeStepShare() {
        return (double) this.steps / this.stepLimit;
    }

    /**
     * Computes the share of the hard fuel limit that the fuel takes: {@code 1} at the limit, close to {@code 0} for
     * {@link ScriptMachine#UNLIMITED_FUEL}.
     *
     * @return the fuel divided by the hard fuel limit
     */
    public double computeFuelShare() {
        return (double) this.fuel / this.hardFuelLimit;
    }

    /**
     * Creates a {@link ScriptCallUsage} instance of the steps and the fuel that the call used after an earlier usage of the same call, with
     * the same limits.
     *
     * @param earlier the earlier usage of the same call
     * @return the created {@link ScriptCallUsage} instance
     */
    public @NotNull ScriptCallUsage subtract(@NotNull ScriptCallUsage earlier) {
        return new ScriptCallUsage(this.steps - earlier.steps, this.fuel - earlier.fuel, this.stepLimit, this.hardFuelLimit);
    }
}
