package org.fogofwarlabs.sc4j.engine.animation.system;

import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.entity.EntityKind;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.jetbrains.annotations.NotNull;

/**
 * Binds an entity kind to {@link StandardAnimationSystem}: which visual an entity of the kind shows and which animation it plays
 * ({@link #bind}), how the visual columns reset ({@link #getColumnReset()}) and whether a visual type change keeps the animation
 * ({@link #isAnimationKeptOnVisualChange()}). The system reads the last two once, when it is built.
 * <p>
 * The system asks the binding once per tick for each allocated entity of the kind in pool order, then for each retired entity
 * ({@link EntityPool#findFirstRetired()}) in retire order. The binding only reads simulation state and draws no random value; state it keeps
 * per entity is in columns it declares ({@link #declareColumns}).
 *
 * @param <E> the entity type of the kind
 */
public interface VisualBinding<E extends Entity> {
    /**
     * @return the entity kind the binding animates
     */
    @NotNull EntityKind<E> getKind();

    /**
     * Declares the columns the binding keeps per entity of its kind, after the visual columns. Called once per game, before the pools exist,
     * for a kind the game has a pool of.
     *
     * @param registrar receives the columns
     * @implSpec Declares nothing.
     */
    default void declareColumns(@NotNull ColumnRegistrar registrar) {
    }

    /**
     * Resolves what the binding uses from the game. Called once when the animation system is attached.
     *
     * @param game the game
     * @implSpec Does nothing.
     */
    default void attach(@NotNull Game game) {
    }

    /**
     * Says what happens to the visual columns of a slot of the kind when it is allocated again.
     *
     * @return {@link ColumnReset#ON_ALLOCATE} to clear visual and animation, {@link ColumnReset#KEEP} to keep the values until the game initializes the slot
     * @implSpec Returns {@link ColumnReset#ON_ALLOCATE}.
     */
    default @NotNull ColumnReset getColumnReset() {
        return ColumnReset.ON_ALLOCATE;
    }

    /**
     * Says whether a change of an entity's visual type keeps the frame and the running animation.
     *
     * @return {@code true} to keep them ({@link VisualState#setVisualTypeKeepingAnimation}), {@code false} to start the new visual type at frame {@code 0} without animation ({@link VisualState#setVisualType})
     * @implSpec Returns {@code false}.
     */
    default boolean isAnimationKeptOnVisualChange() {
        return false;
    }

    /**
     * Selects what an entity shows: its visual type, usually the one its type names, and the animation it plays. The selection comes reset (no
     * visual type, no animation kind, no restart); an entity left without visual type shows nothing and plays no animation.
     *
     * @param entity    the allocated or retired entity
     * @param selection receives the visual type, the animation kind and the restart
     */
    void bind(@NotNull E entity, @NotNull VisualSelection selection);
}
