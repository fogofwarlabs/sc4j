package org.fogofwarlabs.sc4j.engine.collision;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitPlacement;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.jetbrains.annotations.NotNull;

/**
 * Lets units pass through each other: the {@link CollisionSystem} of a game without collision, which the game definition registers when the mod
 * registers none. No unit blocks another, a new unit stands exactly where it is put down, and no unit is pushed, so making one immovable changes
 * nothing. It keeps no state, and its phase does nothing.
 */
public final class NoCollision implements CollisionSystem, TickPhase {
    /**
     * Creates a {@link NoCollision} instance.
     */
    public NoCollision() {
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * The system without collision uses nothing.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
    }

    /**
     * Checks whether one unit blocks the movement of another.
     *
     * @param unit      the moving unit
     * @param otherUnit the unit in the way
     * @return {@code false}: no unit blocks another
     */
    @Override
    public boolean isBlocking(@NotNull Unit unit, @NotNull Unit otherUnit) {
        return false;
    }

    /**
     * Finds a free position for a unit near a position, within the search area of the implementation: the requested position itself if the unit can
     * stand there, else the nearest free one the search meets. The unit lifecycle asks it for a new unit ({@link UnitPlacement}), before the unit is
     * in the spatial index.
     * <p>
     * Without collision a unit can stand anywhere: the requested position is the free position.
     *
     * @param unit     the unit to put down
     * @param x        the x coordinate to search around
     * @param y        the y coordinate to search around
     * @param position receives the found position
     * @return {@code true}: the requested position was written
     */
    @Override
    public boolean findFreePosition(@NotNull Unit unit, int x, int y, @NotNull MutablePoint position) {
        position.set(x, y);

        return true;
    }

    /**
     * Makes a unit immovable for other units: pushing does not move it until it moves again by itself.
     * <p>
     * Without collision no unit is pushed, so nothing changes.
     *
     * @param unit the unit
     */
    @Override
    public void makeImmovable(@NotNull Unit unit) {
    }

    /**
     * Runs this phase of the current tick.
     * <p>
     * The system without collision has no overlaps to resolve.
     *
     * @param game the game
     */
    @Override
    public void run(@NotNull Game game) {
    }
}
