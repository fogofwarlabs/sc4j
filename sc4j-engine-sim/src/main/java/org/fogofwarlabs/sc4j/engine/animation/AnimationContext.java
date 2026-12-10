package org.fogofwarlabs.sc4j.engine.animation;

import org.fogofwarlabs.sc4j.engine.random.DeterministicRandom;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Gives an executing instruction the running animation of one entity: its program, position, wait timer and {@link CallStack}, the entity
 * ({@link #getAnimated()}) and the game's effect services ({@link #require}). The context is reused and must not be kept.
 * <p>
 * A jump and a wait take effect when the instruction returns; a call stack change takes effect at once.
 */
public interface AnimationContext {
    /**
     * @return the animated entity
     */
    @NotNull Animated getAnimated();

    /**
     * @return the running program
     */
    @NotNull AnimationProgram getProgram();

    /**
     * @return the position of the executing instruction in the program
     */
    int getPosition();

    /**
     * Sets the position the program continues at after this instruction.
     *
     * @param position the position, {@code 0} up to the program length minus one
     * @throws IndexOutOfBoundsException if the position is outside the program
     */
    void jump(int position);

    /**
     * Sets how many updates a {@link AnimationStep#WAIT} pauses the program.
     *
     * @param ticks the number of updates, at least {@code 1}
     * @throws IllegalArgumentException if the ticks are below {@code 1}
     */
    void setWait(int ticks);

    /**
     * @return the call stack of the animated entity
     */
    @NotNull CallStack getCallStack();

    /**
     * @return the instruction budget of the update, shared with the nested updates the instruction starts
     */
    @NotNull InstructionBudget getInstructionBudget();

    /**
     * @return the random generator of the game
     */
    @NotNull DeterministicRandom getRandom();

    /**
     * Finds an effect service of the game.
     *
     * @param <S>  the service interface
     * @param type the service interface
     * @return the service, or {@code null} if the game has none of the interface
     */
    <S extends AnimationService> @Nullable S find(@NotNull Class<S> type);

    /**
     * Returns an effect service of the game.
     *
     * @param <S>  the service interface
     * @param type the service interface
     * @return the service
     * @throws IllegalStateException if the game has no service of the interface
     */
    <S extends AnimationService> @NotNull S require(@NotNull Class<S> type);
}
