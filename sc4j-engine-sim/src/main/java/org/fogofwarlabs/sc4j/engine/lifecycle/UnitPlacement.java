package org.fogofwarlabs.sc4j.engine.lifecycle;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.jetbrains.annotations.NotNull;

/**
 * Finds where a new unit is put down near a requested position ({@link UnitLifecycle#spawn(org.fogofwarlabs.sc4j.engine.player.Player,
 * org.fogofwarlabs.sc4j.engine.content.type.UnitType, int, int, UnitPlacement)}). The collision system is one
 * ({@link org.fogofwarlabs.sc4j.engine.collision.CollisionSystem}).
 */
@FunctionalInterface
public interface UnitPlacement {
    /**
     * Finds a free position for a unit near a position, within the search area of the implementation: the requested position itself if the unit can
     * stand there, else the nearest free one the search meets.
     *
     * @param unit     the unit to put down
     * @param x        the x coordinate to search around
     * @param y        the y coordinate to search around
     * @param position receives the found position
     * @return {@code true} if a free position was found and written, {@code false} otherwise
     */
    boolean findFreePosition(@NotNull Unit unit, int x, int y, @NotNull MutablePoint position);
}
