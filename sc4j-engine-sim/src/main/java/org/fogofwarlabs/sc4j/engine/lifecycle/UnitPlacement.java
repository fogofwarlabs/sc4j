package org.fogofwarlabs.sc4j.engine.lifecycle;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.jetbrains.annotations.NotNull;

/**
 * Finds where a new unit is put down near a requested position ({@link UnitLifecycle#spawn(org.fogofwarlabs.sc4j.engine.player.Player,
 * org.fogofwarlabs.sc4j.engine.content.type.UnitType, int, int, UnitPlacement)}) or where a unit off the map comes back onto it
 * ({@link UnitLifecycle#exitContainer(Unit, int, int, UnitPlacement)}), for example the
 * {@link org.fogofwarlabs.sc4j.engine.collision.CollisionSystem} or, as a lambda, its search around the unit the unit comes out of
 * ({@link org.fogofwarlabs.sc4j.engine.collision.CollisionSystem#findFreePosition(Unit, int, int, Unit, MutablePoint)}).
 */
@FunctionalInterface
public interface UnitPlacement {
    /**
     * Finds a free position for a unit near a position, within the implementation's search area: the requested position if the unit can stand
     * there, else the nearest free one found.
     *
     * @param unit     the unit to put down
     * @param x        the x coordinate to search around
     * @param y        the y coordinate to search around
     * @param position receives the found position
     * @return {@code true} if a free position was found and written, {@code false} otherwise
     */
    boolean findFreePosition(@NotNull Unit unit, int x, int y, @NotNull MutablePoint position);
}
