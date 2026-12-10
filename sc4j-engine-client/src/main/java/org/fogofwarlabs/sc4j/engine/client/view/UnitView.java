package org.fogofwarlabs.sc4j.engine.client.view;

import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.movement.Direction;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Reads the state of one unit at each call: type, owner, position, bounds, order and its target, heading, motion, visual, and the facets of the
 * game's systems ({@link #find}, {@link UnitFacets}). The engine default is the unit view of {@link StandardGameView}.
 */
public interface UnitView {
    /**
     * @return the unit
     */
    @NotNull Unit getUnit();

    /**
     * @return the unit's type, or {@code null} for a free pool slot
     */
    @Nullable UnitType getType();

    /**
     * @return the owner, or {@code null} for a free pool slot
     */
    @Nullable Player getOwner();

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
    @Nullable OrderType getOrderType();

    /**
     * @return the unit the current order aims at, or {@code null} if the order has no target unit
     */
    @Nullable Unit getOrderTarget();

    /**
     * @return the direction the unit faces, in the resolution of the simulation's motion model
     */
    @NotNull Direction getHeading();

    /**
     * @return {@code true} if the unit moves, {@code false} otherwise
     */
    boolean isMoving();

    /**
     * @return the visual type the unit shows, or {@code null} for none (a unit drawn as its footprint)
     */
    @Nullable VisualType getVisualType();

    /**
     * @return the frame the unit's visual shows; the facing row comes from the heading
     */
    int getVisualFrame();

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
