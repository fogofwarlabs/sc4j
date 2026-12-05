package org.fogofwarlabs.sc4j.engine.path;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.jetbrains.annotations.NotNull;

/**
 * Sends every unit straight to its destination: the {@link PathfindingSystem} of a game without path finding, which the game definition
 * registers when the mod registers none. Every point is reachable and no unit holds a path, so the movement system heads a unit for its
 * destination itself. It keeps no state.
 */
public final class StraightLinePathfinding implements PathfindingSystem {
    /**
     * Creates a {@link StraightLinePathfinding} instance.
     */
    public StraightLinePathfinding() {
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * The straight-line path finding uses nothing.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
    }

    /**
     * Brings the path of a unit to a destination up to date: a unit that has not reached its current waypoint keeps it, a unit at its waypoint
     * advances to the next one, and a unit without a usable path gets a new one. The current waypoint afterwards is read with {@link #getWaypoint}.
     * <p>
     * The straight line always reaches the destination and needs no waypoint.
     *
     * @param unit    the unit
     * @param targetX the x coordinate of the destination
     * @param targetY the y coordinate of the destination
     * @return {@code true}: the unit goes straight to the destination
     */
    @Override
    public boolean updatePath(@NotNull Unit unit, int targetX, int targetY) {
        return true;
    }

    /**
     * Checks whether a unit can reach a point over the terrain.
     *
     * @param unit    the unit
     * @param targetX the x coordinate of the point
     * @param targetY the y coordinate of the point
     * @return {@code true}: every point is reachable
     */
    @Override
    public boolean isReachable(@NotNull Unit unit, int targetX, int targetY) {
        return true;
    }

    /**
     * Reads the current waypoint of a unit's path.
     *
     * @param unit     the unit
     * @param waypoint receives the waypoint
     * @return {@code false}: no unit holds a path, the destination is the only waypoint
     */
    @Override
    public boolean getWaypoint(@NotNull Unit unit, @NotNull MutablePoint waypoint) {
        return false;
    }

    /**
     * Releases the path of a unit, for example when it stops or dies.
     * <p>
     * No unit holds a path, so nothing is released.
     *
     * @param unit the unit
     */
    @Override
    public void releasePath(@NotNull Unit unit) {
    }
}
