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
 * Gives the entities of a game their visuals and runs the animation programs that show their frames. The engine default is
 * {@link StandardAnimationSystem}, which is also a {@link TickPhase}.
 * <p>
 * Every animated kind has a visual component ({@link VisualState}): the visual type an entity shows, its frame and its running animation. The
 * animation set of an entity is the one its visual type names, from the content's {@link AnimationLibrary}. Instructions reach the rest of the
 * game through the system's effect services ({@link #findService}) and run within the system's instruction limit
 * ({@link #getInstructionLimit()}).
 * <p>
 * Entities are updated once per tick, kind by kind in the order the system animates them and in pool order within a kind. Random values come
 * only from the game's random generator; starting and stopping an animation draws nothing and runs no instruction.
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
     * Finds the visual component of an entity kind.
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
     * Updates the animation of one entity outside the tick phase. An update started by an instruction runs within the budget of the
     * instruction's update.
     *
     * @param entity the entity of an animated kind
     * @throws IllegalArgumentException if the system does not animate the entity's kind
     * @throws IllegalStateException    if the update uses up its budget or runs past the end of the program, or an instruction fails
     */
    void update(@NotNull Entity entity);
}
