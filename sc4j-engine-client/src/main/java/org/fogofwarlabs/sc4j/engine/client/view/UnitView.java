package org.fogofwarlabs.sc4j.engine.client.view;

import org.fogofwarlabs.sc4j.engine.animation.AnimationClip;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.movement.Direction;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.order.QueuedOrder;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Reads the state of one unit at each call: type, owner, tags, movement layer, position, bounds, order and its target, heading, motion, visual, and
 * the facets of the game's systems ({@link #find}, {@link UnitFacets}). The engine default is the unit view of {@link StandardGameView}.
 */
public interface UnitView {
    /**
     * @return the unit
     */
    @NotNull Unit getUnit();

    /**
     * @return the unit's type, or {@code null} for a free pool slot
     */
    @Nullable UnitType findType();

    /**
     * @return the owner, or {@code null} for a free pool slot
     */
    @Nullable Player findOwner();

    /**
     * Checks whether the unit's type holds a tag. The default returns {@code false}.
     *
     * @param tag the tag
     * @return {@code true} if the unit has a type that holds the tag, {@code false} otherwise
     */
    default boolean hasTag(@NotNull UnitTag tag) {
        return false;
    }

    /**
     * Finds the movement layer the unit moves on. The default returns {@code null}.
     *
     * @return the movement layer, or {@code null} for a free pool slot or a view that does not know it
     */
    default @Nullable MovementLayer findMovementLayer() {
        return null;
    }

    /**
     * @return the world x of the position
     */
    int getX();

    /**
     * @return the world y of the position
     */
    int getY();

    /**
     * @return the left edge of the bounds
     */
    int getLeft();

    /**
     * @return the top edge of the bounds
     */
    int getTop();

    /**
     * @return the right edge of the bounds, inclusive
     */
    int getRight();

    /**
     * @return the bottom edge of the bounds, inclusive
     */
    int getBottom();

    /**
     * @return {@code true} if the unit is placed on the map, {@code false} otherwise
     */
    boolean isPlaced();

    /**
     * @return the current order type, or {@code null} if the unit has no order
     */
    @Nullable OrderType findOrderType();

    /**
     * @return the unit the current order aims at, or {@code null} if the order has no target unit
     */
    @Nullable Unit findOrderTarget();

    /**
     * Returns the orders queued after the current order, first to last, as the order system reads them ({@link OrderSystem#getQueuedOrders}).
     * The list is valid until the unit's orders change.
     * <p>
     * The default returns an empty list.
     *
     * @return the queued orders, empty if the unit has none
     */
    default @NotNull List<@NotNull QueuedOrder> getQueuedOrders() {
        return List.of();
    }

    /**
     * @return the direction the unit faces, in the resolution of the simulation's motion model
     */
    @NotNull Direction getHeading();

    /**
     * @return {@code true} if the unit moves, {@code false} otherwise
     */
    boolean isMoving();

    /**
     * @return the visual type the unit shows, or {@code null} for none (a unit drawn as its shape)
     */
    @Nullable VisualType findVisualType();

    /**
     * @return the frame the unit's visual shows; the facing row comes from the heading
     */
    int getVisualFrame();

    /**
     * Returns the animation kind the unit plays, which picks the clip whose sheet the frame is drawn from
     * ({@link AnimationClip}). The default returns {@code null}.
     *
     * @return the kind of the running or last animation, or {@code null} for none or a kind the view does not know
     */
    default @Nullable AnimationKind findAnimationKind() {
        return null;
    }

    /**
     * Finds a facet of the unit. The default returns {@code null}.
     *
     * @param <T>   the facet interface
     * @param facet the facet
     * @return the facet, or {@code null} if the game gives no such facet or the unit does not have the aspect
     */
    default <T extends UnitFacet> @Nullable T find(@NotNull ViewFacet<T> facet) {
        return null;
    }
}
