package org.fogofwarlabs.sc4j.engine.path;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.jetbrains.annotations.NotNull;

/**
 * Finds paths for units over the terrain and holds each unit's current path. Positions are world units.
 * <p>
 * A path update depends only on the simulation state and the unit, draws no random value and allocates nothing. The queries change nothing and
 * allocate nothing. The engine default is {@link StandardPathfindingSystem}; a game without pathfinding system gets
 * {@link StraightLinePathfinding}.
 */
public interface PathfindingSystem extends GameSystem {
    /**
     * The key of the path finding system.
     */
    @NotNull SystemKey<PathfindingSystem> KEY = SystemKey.of("pathfinding", PathfindingSystem.class);

    /**
     * Updates the path of a unit to a destination: the unit keeps its current waypoint until it reaches it, then advances to the next one; a
     * unit without a usable path gets a new one. {@link #getWaypoint} reads the current waypoint.
     *
     * @param unit    the unit
     * @param targetX the x coordinate of the destination
     * @param targetY the y coordinate of the destination
     * @return {@code true} if the unit has a path afterwards, {@code false} if the destination cannot be reached
     */
    boolean updatePath(@NotNull Unit unit, int targetX, int targetY);

    /**
     * Checks whether a unit can reach a point over the terrain.
     *
     * @param unit    the unit
     * @param targetX the x coordinate of the point
     * @param targetY the y coordinate of the point
     * @return {@code true} if the point is reachable for the unit, {@code false} otherwise
     */
    boolean isReachable(@NotNull Unit unit, int targetX, int targetY);

    /**
     * Reads the current waypoint of a unit's path.
     *
     * @param unit     the unit
     * @param waypoint receives the waypoint
     * @return {@code true} if the unit has a path and the waypoint was written, {@code false} otherwise
     */
    boolean getWaypoint(@NotNull Unit unit, @NotNull MutablePoint waypoint);

    /**
     * Releases the path of a unit.
     *
     * @param unit the unit
     */
    void releasePath(@NotNull Unit unit);
}
