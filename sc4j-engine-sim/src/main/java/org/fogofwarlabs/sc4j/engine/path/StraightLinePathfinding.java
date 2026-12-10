package org.fogofwarlabs.sc4j.engine.path;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.jetbrains.annotations.NotNull;

/**
 * Implements {@link PathfindingSystem} without paths: every point is reachable and no unit holds a path, so units move straight to their
 * destination. Keeps no state.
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
     * Uses nothing.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
    }

    /**
     * Updates the path of a unit to a destination: the unit keeps its current waypoint until it reaches it, then advances to the next one; a
     * unit without a usable path gets a new one. {@link #getWaypoint} reads the current waypoint.
     * <p>
     * Always succeeds without a waypoint.
     *
     * @param unit    the unit
     * @param targetX the x coordinate of the destination
     * @param targetY the y coordinate of the destination
     * @return {@code true}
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
     * @return {@code true}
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
     * @return {@code false}
     */
    @Override
    public boolean getWaypoint(@NotNull Unit unit, @NotNull MutablePoint waypoint) {
        return false;
    }

    /**
     * Releases the path of a unit.
     * <p>
     * Does nothing.
     *
     * @param unit the unit
     */
    @Override
    public void releasePath(@NotNull Unit unit) {
    }
}
