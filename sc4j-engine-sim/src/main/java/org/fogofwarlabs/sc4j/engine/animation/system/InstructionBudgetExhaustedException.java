package org.fogofwarlabs.sc4j.engine.animation.system;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.animation.InstructionBudget;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.jetbrains.annotations.NotNull;

import java.io.Serial;

/**
 * Thrown by an animation update ({@link AnimationRunner#update(VisualState, Entity)}) when its {@link InstructionBudget} is used up before an
 * instruction. The visual state then names the instruction that did not run.
 */
public final class InstructionBudgetExhaustedException extends IllegalStateException {
    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Creates an {@link InstructionBudgetExhaustedException} instance with the standard message.
     *
     * @param index    the index of the entity being updated
     * @param position the position of the instruction that did not run
     * @return the created {@link InstructionBudgetExhaustedException} instance
     */
    public static @NotNull InstructionBudgetExhaustedException create(int index, int position) {
        String message = Exceptions.format("The instruction budget of entity {0} is used up at position {1}.", index, position);

        return new InstructionBudgetExhaustedException(index, position, message);
    }


    private final int index;
    private final int position;

    /**
     * Creates an {@link InstructionBudgetExhaustedException} instance.
     *
     * @param index    the index of the entity being updated
     * @param position the position of the instruction that did not run
     * @param message  the message
     */
    private InstructionBudgetExhaustedException(int index, int position, @NotNull String message) {
        super(message);

        this.index    = index;
        this.position = position;
    }

    /**
     * @return the index of the entity being updated
     */
    public int getIndex() {
        return this.index;
    }

    /**
     * @return the position of the instruction that did not run
     */
    public int getPosition() {
        return this.position;
    }
}
