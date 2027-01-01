package org.fogofwarlabs.sc4j.engine.path;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.jetbrains.annotations.NotNull;

/**
 * Finds paths for units over the terrain and holds each unit's current path. Positions are world units. A unit in the game off the map
 * ({@link Unit#isInWorld()}) is no obstacle to other units' paths.
 * <p>
 * A path update depends only on the simulation state and the unit, draws no random value and allocates nothing. The queries change nothing and
 * allocate nothing. The engine default is {@link StandardPathfindingSystem}; a game without pathfinding system gets
 * {@link StraightLinePathfinding}.
 * <p>
 * Events: a path update that finds no path announces it ({@link PathFailedEvent}). The queries an implementation cannot answer throw
 * {@link UnsupportedOperationException}.
 */
public interface PathfindingSystem extends GameSystem {
    /**
     * The key of the path finding system.
     */
    @NotNull SystemKey<PathfindingSystem> KEY = SystemKey.of("pathfinding", PathfindingSystem.class, StraightLinePathfinding::new);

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
     * Checks whether a unit of its size has room to stand at a position, as far as the terrain and the obstacles of its movement layer tell.
     * <p>
     * The default throws {@link UnsupportedOperationException}.
     *
     * @param unit the unit
     * @param x    the x coordinate of the position
     * @param y    the y coordinate of the position
     * @return {@code true} if the unit has room at the position, {@code false} otherwise
     * @throws UnsupportedOperationException if the implementation cannot tell the room of a position
     */
    default boolean hasRoom(@NotNull Unit unit, int x, int y) {
        throw Exceptions.newUnsupportedOperationException("The path finding system {0} cannot tell the room of a position.", this);
    }

    /**
     * Checks whether a unit of its size can walk straight from one position to another, as far as the terrain and the obstacles of its movement
     * layer tell.
     * <p>
     * The default throws {@link UnsupportedOperationException}.
     *
     * @param unit  the unit
     * @param fromX the x coordinate of the start
     * @param fromY the y coordinate of the start
     * @param toX   the x coordinate of the end
     * @param toY   the y coordinate of the end
     * @return {@code true} if the straight walk is clear for the unit, {@code false} otherwise
     * @throws UnsupportedOperationException if the implementation cannot tell whether a straight walk is clear
     */
    default boolean isClear(@NotNull Unit unit, int fromX, int fromY, int toX, int toY) {
        throw Exceptions.newUnsupportedOperationException("The path finding system {0} cannot tell whether a straight walk is clear.", this);
    }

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
