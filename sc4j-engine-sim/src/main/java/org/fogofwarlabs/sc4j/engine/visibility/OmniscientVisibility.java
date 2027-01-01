package org.fogofwarlabs.sc4j.engine.visibility;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.spatial.UnitBounds;
import org.jetbrains.annotations.NotNull;

/**
 * Implements {@link VisibilitySystem} without fog: every point is visible and explored, every unit visible but a unit in the game off the map
 * ({@link Unit#isInWorld()}), every unit detected, no unit has a sight range, and cloaking hides nothing. Keeps no state; its phase does nothing.
 */
public final class OmniscientVisibility implements VisibilitySystem, TickPhase {
    /**
     * Creates an {@link OmniscientVisibility} instance.
     */
    public OmniscientVisibility() {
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
     * Checks whether a player currently sees a point.
     *
     * @param player the player
     * @param x      the x coordinate
     * @param y      the y coordinate
     * @return {@code true}
     */
    @Override
    public boolean isVisible(@NotNull Player player, int x, int y) {
        return true;
    }

    /**
     * Checks whether a player has ever seen a point.
     *
     * @param player the player
     * @param x      the x coordinate
     * @param y      the y coordinate
     * @return {@code true}
     */
    @Override
    public boolean isExplored(@NotNull Player player, int x, int y) {
        return true;
    }

    /**
     * Checks whether a player sees a unit: any part of the ground it covers is in the player's sight and, if it is cloaked, the player detects it.
     * <p>
     * A unit covers the cell of its position and, while its bounds are placed ({@link UnitBounds#isPlaced}), every cell they overlap.
     *
     * @param player the player
     * @param unit   the unit
     * @return {@code false} if the unit is in the game off the map, {@code true} otherwise
     */
    @Override
    public boolean isUnitVisible(@NotNull Player player, @NotNull Unit unit) {
        return unit.isInWorld() || !unit.isInGame();
    }

    /**
     * Checks whether a player detects a unit that may be hidden from it, such as a cloaked unit.
     *
     * @param player the player
     * @param unit   the unit
     * @return {@code true}
     */
    @Override
    public boolean isDetected(@NotNull Player player, @NotNull Unit unit) {
        return true;
    }

    /**
     * Returns the current sight range of a unit, after its stat modifiers.
     *
     * @param unit the unit
     * @return {@code 0}
     */
    @Override
    public int getSightRange(@NotNull Unit unit) {
        return 0;
    }

    /**
     * Updates the sight a unit gives its owner after it moved, changed type or changed its sight range.
     * <p>
     * Does nothing.
     *
     * @param unit the unit
     */
    @Override
    public void updateSight(@NotNull Unit unit) {
    }

    /**
     * Sets whether a unit is cloaked: hidden from the players that do not detect it.
     * <p>
     * Does nothing.
     *
     * @param unit    the unit
     * @param cloaked whether the unit is cloaked
     */
    @Override
    public void setCloaked(@NotNull Unit unit, boolean cloaked) {
    }

    /**
     * Tells whether a unit is cloaked, whichever players detect it.
     *
     * @param unit the unit
     * @return {@code false}: cloaking hides nothing here and is not kept
     */
    @Override
    public boolean isCloaked(@NotNull Unit unit) {
        return false;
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
