package org.fogofwarlabs.sc4j.engine.visibility;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Lets every player see everything: the {@link VisibilitySystem} of a game without fog, which the game definition registers when the mod registers
 * none. Every point is visible and explored, every unit visible and detected, no unit has a sight range, and cloaking hides nothing. It keeps no
 * state, and its phase does nothing.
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
     * The omniscient visibility uses nothing.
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
     * @return {@code true}: every player sees every point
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
     * @return {@code true}: every point is explored
     */
    @Override
    public boolean isExplored(@NotNull Player player, int x, int y) {
        return true;
    }

    /**
     * Checks whether a player sees a unit: the unit is in the player's sight and, if it is cloaked, detected by the player.
     *
     * @param player the player
     * @param unit   the unit
     * @return {@code true}: every player sees every unit
     */
    @Override
    public boolean isUnitVisible(@NotNull Player player, @NotNull Unit unit) {
        return true;
    }

    /**
     * Checks whether a player detects a cloaked or burrowed unit.
     *
     * @param player the player
     * @param unit   the unit
     * @return {@code true}: no unit is hidden
     */
    @Override
    public boolean isDetected(@NotNull Player player, @NotNull Unit unit) {
        return true;
    }

    /**
     * Returns the current sight range of a unit, after its stat modifiers.
     *
     * @param unit the unit
     * @return {@code 0}: sight does not limit what a player sees
     */
    @Override
    public int getSightRange(@NotNull Unit unit) {
        return 0;
    }

    /**
     * Updates the sight a unit gives its owner after it moved, changed type or changed its sight range.
     * <p>
     * The omniscient visibility has no sight to update.
     *
     * @param unit the unit
     */
    @Override
    public void updateSight(@NotNull Unit unit) {
    }

    /**
     * Sets whether a unit is cloaked: hidden from the players that do not detect it.
     * <p>
     * The omniscient visibility ignores it: every player detects every unit.
     *
     * @param unit    the unit
     * @param cloaked whether the unit is cloaked
     */
    @Override
    public void setCloaked(@NotNull Unit unit, boolean cloaked) {
    }

    /**
     * Runs this phase of the current tick.
     * <p>
     * The omniscient visibility has nothing to update.
     *
     * @param game the game
     */
    @Override
    public void run(@NotNull Game game) {
    }
}
