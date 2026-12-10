package org.fogofwarlabs.sc4j.engine.animation;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;

/**
 * Counts down the instructions an update may still execute. One budget covers an update and the nested updates its instructions start
 * ({@link AnimationContext#getInstructionBudget()}). A budget is a mutable counter that can be reused with {@link #reset}.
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
     * Sets the number of instructions the budget allows.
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
     * @return {@code true} if one instruction was taken, {@code false} if the budget is used up
     */
    public boolean consume() {
        if (this.remaining == 0) {
            return false;
        }

        this.remaining--;

        return true;
    }
}
