package org.fogofwarlabs.sc4j.engine.animation.system;

import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.entity.EntityKind;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Binds an entity kind to {@link StandardAnimationSystem}: which visual an entity of the kind shows and which animation it plays, how the
 * visual columns reset ({@link #getColumnReset()}) and whether a visual type change keeps the animation
 * ({@link #isAnimationKeptOnVisualChange()}). The system reads the last two once, when it is built.
 * <p>
 * The system asks the binding once per tick for each allocated entity of the kind in pool order, then for each retired entity
 * ({@link EntityPool#getFirstRetired()}) in retire order. The binding only reads simulation state and
 * draws no random value.
 *
 * @param <E> the entity type of the kind
 */
public interface VisualBinding<E extends Entity> {
    /**
     * @return the entity kind the binding animates
     */
    @NotNull EntityKind<E> getKind();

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
     * Finds the visual type an entity shows, usually the one its type names.
     *
     * @param entity the allocated or retired entity
     * @return the visual type, or {@code null} for an entity without visual
     */
    @Nullable VisualType findVisualType(@NotNull E entity);

    /**
     * Selects the animation an entity plays. The system starts it when it differs from the running one, and plays {@link AnimationKind#IDLE}
     * when the entity's set lacks it.
     *
     * @param entity the allocated or retired entity with a visual
     * @return the kind, or {@code null} to leave the animation to the game ({@link AnimationSystem#play})
     */
    @Nullable AnimationKind selectAnimation(@NotNull E entity);
}
