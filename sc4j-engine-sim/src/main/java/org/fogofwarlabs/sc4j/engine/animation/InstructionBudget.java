package org.fogofwarlabs.sc4j.engine.animation;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;

/**
 * Counts down the instructions an update may still execute. The runner owns the budget of an update and shares it with the nested updates
 * an instruction starts (a unit that launches a projectile whose first animation runs at once), so that the whole update, nested updates
 * included, stays within one limit; an instruction that hands a limit to another part of the game reads the remaining count
 * ({@link AnimationContext#getInstructionBudget()}). No effect service takes a budget.
 * <p>
 * A budget is a mutable counter and allocates nothing while it runs; a caller that runs many bounded updates with its own budget keeps it and
 * resets it ({@link #reset}).
 */
public final class InstructionBudget {
    private int remaining;

    /**
     * Creates an {@link InstructionBudget} instance.
     *
     * @param limit the number of instructions, at least {@code 0}
     * @throws IllegalArgumentException if the limit is negative
     */
    public InstructionBudget(int limit) {
        if (limit < 0) {
            throw Exceptions.newIllegalArgumentException("An instruction budget must not be negative: {0}", limit);
        }

        this.remaining = limit;
    }

    /**
     * @return the number of instructions the budget still allows
     */
    public int getRemaining() {
        return this.remaining;
    }


    /**
     * Sets the number of instructions the budget allows, for a new run.
     *
     * @param limit the number of instructions, at least {@code 0}
     * @throws IllegalArgumentException if the limit is negative
     */
    public void reset(int limit) {
        if (limit < 0) {
            throw Exceptions.newIllegalArgumentException("An instruction budget must not be negative: {0}", limit);
        }

        this.remaining = limit;
    }

    /**
     * Takes one instruction from the budget.
     *
     * @return {@code true} if the budget allowed the instruction and now allows one fewer, {@code false} if it is used up and unchanged
     */
    public boolean consume() {
        if (this.remaining == 0) {
            return false;
        }

        this.remaining--;

        return true;
    }
}
