package org.fogofwarlabs.sc4j.engine.animation;

import org.fogofwarlabs.sc4j.engine.random.DeterministicRandom;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Gives an instruction the running animation of one entity while it executes. The animation system reuses one context for every instruction,
 * so an instruction never keeps it.
 * <p>
 * The running state of an entity is its program, its position, its wait timer and its {@link CallStack}. The instruction acts on the entity
 * through {@link #getAnimated()} and on the rest of the game through the effect services of the game ({@link #require}). A jump and a wait take
 * effect when the instruction returns; a call stack change takes effect at once.
 */
public interface AnimationContext {
    /**
     * @return the animated entity; the context holds it for the whole update, so an instruction reads no pool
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
     * Sets the position the program continues at after this instruction, instead of the next position.
     *
     * @param position the position, {@code 0} up to the program length minus one
     * @throws IndexOutOfBoundsException if the position is outside the program
     */
    void jump(int position);

    /**
     * Sets how long a {@link AnimationStep#WAIT} pauses the program: it goes on in the update {@code ticks} updates after this one, and the
     * updates in between only count the wait timer down.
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
     * @return the budget of the update, shared with the nested updates the instruction starts; an instruction that hands a limit to another part of the game reads the remaining count
     */
    @NotNull InstructionBudget getInstructionBudget();

    /**
     * @return the random generator of the game, the stream every instruction draws from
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
