package org.fogofwarlabs.sc4j.engine.animation.system;

import org.fogofwarlabs.sc4j.engine.animation.AnimationLibrary;
import org.fogofwarlabs.sc4j.engine.animation.AnimationService;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.entity.EntityKind;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Gives the entities of a game their visuals and runs the animation programs that show their frames; the system is its own tick phase, which
 * updates every animated entity once. The engine default is {@link StandardAnimationSystem}; a game replaces the whole system by registering
 * another implementation under {@link #KEY}.
 * <p>
 * Every animated kind has the visual component ({@link VisualState}): the visual type an entity shows, its frame and its running animation.
 * The animation set of an entity is the set its visual type names in the per-game visual type table, a set of the content's animation library
 * ({@link AnimationLibrary}). The instructions reach the rest of the game through the effect services of the system ({@link #findService}).
 * <p>
 * The system owns the run budget of its programs ({@link #getInstructionLimit()}): no gameplay operation and no effect passes an instruction
 * limit; an effect that an instruction starts runs inside the budget of the update that runs the instruction.
 * <p>
 * Determinism contract: entities are updated once per running tick, kind by kind in the order the system animates them and each kind in pool
 * order of the used slots, after the phases registered before the animation phase; random values come only from the game generator; starting
 * and stopping an animation draws nothing and runs no instruction.
 * <p>
 * The interface does not force a tick phase: the standard implementation is also a {@link TickPhase} that the mod lists by the system's key
 * (the default), and a game that runs this step inside its own sequence of another system implements the interface alone and calls its own
 * implementation where its sequence needs it.
 */
public interface AnimationSystem extends GameSystem {
    /**
     * The key of the animation system.
     */
    @NotNull SystemKey<AnimationSystem> KEY = SystemKey.of("animation", AnimationSystem.class);

    /**
     * @return the animation library of the game
     */
    @NotNull AnimationLibrary getLibrary();

    /**
     * @return the number of instructions one update of an entity may run, the nested updates its instructions start included
     */
    int getInstructionLimit();

    /**
     * Finds an effect service the system gives its instructions.
     *
     * @param <S>  the service interface
     * @param type the service interface
     * @return the service, or {@code null} if the system has none of the interface
     */
    <S extends AnimationService> @Nullable S findService(@NotNull Class<S> type);

    /**
     * Finds the visual component of an entity kind, which the client draws from.
     *
     * @param kind the entity kind
     * @return the visual state of the kind's pool, or {@code null} if the system does not animate the kind
     */
    @Nullable VisualState findVisuals(@NotNull EntityKind<?> kind);


    /**
     * Starts an animation of the set of an entity's visual; the first instruction runs in the next update of the entity.
     *
     * @param entity the allocated entity of an animated kind
     * @param kind   the kind
     * @return {@code true} if the entity's set has the animation and it was started, {@code false} otherwise
     * @throws IllegalArgumentException if the system does not animate the entity's kind
     */
    boolean play(@NotNull Entity entity, @NotNull AnimationKind kind);

    /**
     * Stops the animation of an entity; it keeps the frame it shows.
     *
     * @param entity the entity of an animated kind
     * @throws IllegalArgumentException if the system does not animate the entity's kind
     */
    void stop(@NotNull Entity entity);

    /**
     * Checks whether an entity runs its animation program.
     *
     * @param entity the entity of an animated kind
     * @return {@code true} if the program runs, {@code false} if it ended, was stopped or never started
     * @throws IllegalArgumentException if the system does not animate the entity's kind
     */
    boolean isPlaying(@NotNull Entity entity);

    /**
     * Updates the animation of one entity outside the tick phase, for example right after it is started; an update that an instruction starts
     * runs inside the budget of the instruction's update.
     *
     * @param entity the entity of an animated kind
     * @throws IllegalArgumentException if the system does not animate the entity's kind
     * @throws IllegalStateException    if the update uses up its budget or runs past the end of the program, or an instruction fails
     */
    void update(@NotNull Entity entity);
}
