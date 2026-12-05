package org.fogofwarlabs.sc4j.engine.animation.system;

import org.fogofwarlabs.sc4j.engine.animation.AnimationLibrary;
import org.fogofwarlabs.sc4j.engine.animation.AnimationServices;
import org.fogofwarlabs.sc4j.engine.animation.AnimationSet;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;

/**
 * Runs the animation programs of the visual components of a game ({@link VisualState}) for the {@link StandardAnimationSystem}: starts the
 * animations the system selects and updates one entity at a time. The engine default is the {@link AnimationRunner}, which runs the programs of
 * the content's {@link AnimationLibrary}; a game with programs of its own, for example ones it addresses by byte offset, gives the system its own
 * interpreter ({@link StandardAnimationSystem.Builder#setInterpreter}) and keeps its values in the same columns, raw where the library has no
 * entry for them ({@link VisualState#setRawProgram}). Such a game starts its own programs through its own interpreter and lets its bindings
 * select no animation ({@link VisualBinding#selectAnimation}).
 * <p>
 * An interpreter reuses the parts of the engine runner that do not depend on the programs: the raw start ({@link VisualState#startRaw}), the
 * wait countdown of an update ({@link VisualState#countDown}) and the contexts of nested updates ({@link ContextStack}).
 * <p>
 * Determinism contract: an interpreter changes the visual state and, through the effect services, the game; it draws random values only from
 * the game generator, and the system calls it only in the order its own contract gives.
 */
public interface AnimationInterpreter {
    /**
     * Creates {@link AnimationInterpreter} instances: one for the animation system of each game, when the system is attached.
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
     * Updates one entity once: counts its wait down or runs its program until it waits or ends; an entity that does not run its program is left
     * as it is.
     *
     * @param state  the visual state of the entity's pool
     * @param entity the entity
     * @return {@code false} if an instruction of this update ended the program, {@code true} otherwise
     * @throws IllegalStateException if the update uses up its budget or runs past the end of the program, or an instruction fails
     */
    boolean update(@NotNull VisualState state, @NotNull Entity entity);
}
