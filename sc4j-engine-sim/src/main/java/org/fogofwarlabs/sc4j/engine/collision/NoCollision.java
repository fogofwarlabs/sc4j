package org.fogofwarlabs.sc4j.engine.collision;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitPlacement;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.jetbrains.annotations.NotNull;

/**
 * Lets units pass through each other: the {@link CollisionSystem} the game definition registers when the mod registers none. No unit blocks
 * another, a new unit stands exactly where it is put down, and no unit is pushed. It keeps no state, and its phase does nothing.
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
     * Uses nothing.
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
     * Finds a free position for a unit near a position, within the implementation's search area: the requested position if the unit can stand
     * there, else the nearest free one found. The unit lifecycle calls it for a new unit ({@link UnitPlacement}) before the unit is in the spatial
     * index.
     * <p>
     * The requested position is the free position.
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
     * Does nothing.
     *
     * @param unit the unit
     */
    @Override
    public void makeImmovable(@NotNull Unit unit) {
    }

    /**
     * Runs this phase of the current tick.
     * <p>
     * Does nothing.
     *
     * @param game the game
     */
    @Override
    public void run(@NotNull Game game) {
    }
}
