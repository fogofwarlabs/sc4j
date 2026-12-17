package org.fogofwarlabs.sc4j.engine.animation.system;

import org.fogofwarlabs.sc4j.engine.animation.AnimationLibrary;
import org.fogofwarlabs.sc4j.engine.animation.AnimationServices;
import org.fogofwarlabs.sc4j.engine.animation.AnimationSet;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;

/**
 * Runs the animation programs of the visual components of a game ({@link VisualState}) for the {@link StandardAnimationSystem}: starts
 * animations and updates one entity at a time. The engine default is {@link AnimationRunner}, which runs the programs of the content's
 * {@link AnimationLibrary}. A game with its own programs sets its own interpreter ({@link StandardAnimationSystem.Builder#setInterpreter}) and
 * may store raw program values in the same columns ({@link VisualState#setRawProgram}, {@link VisualState#startRaw}).
 * <p>
 * An interpreter changes the visual state and, through the effect services, the game; it draws random values only from the game's random generator.
 */
public interface AnimationInterpreter {
    /**
     * Creates {@link AnimationInterpreter} instances, one per game when the animation system is attached.
     */
    @FunctionalInterface
    interface Factory {
        /**
         * Creates an {@link AnimationInterpreter} instance for the animation system of one game.
         *
         * @param game             the game the system is attached to
         * @param services         the effect services of the system, attached to the game
         * @param instructionLimit the number of instructions one update of an entity may run, the nested updates its instructions start included
         * @return the created {@link AnimationInterpreter} instance
         */
        @NotNull AnimationInterpreter create(@NotNull Game game, @NotNull AnimationServices services, int instructionLimit);
    }

    /**
     * @return the number of instructions one update of an entity may run, the nested updates its instructions start included
     */
    int getInstructionLimit();

    /**
     * Starts an animation of a set on an entity; no instruction runs until the next update.
     *
     * @param state  the visual state of the entity's pool
     * @param entity the entity
     * @param set    the animation set of the entity's visual
     * @param kind   the kind
     * @return {@code true} if the animation was started, {@code false} if the set has none of the kind and the state is unchanged
     */
    boolean start(@NotNull VisualState state, @NotNull Entity entity, @NotNull AnimationSet set, @NotNull AnimationKind kind);

    /**
     * Updates one entity once: counts its wait down or runs its program until it waits or ends. An entity whose program does not run is left
     * unchanged.
     *
     * @param state  the visual state of the entity's pool
     * @param entity the entity
     * @return {@code false} if an instruction of this update ended the program, {@code true} otherwise
     * @throws IllegalStateException if the update uses up its budget or runs past the end of the program, or an instruction fails
     */
    boolean update(@NotNull VisualState state, @NotNull Entity entity);
}
