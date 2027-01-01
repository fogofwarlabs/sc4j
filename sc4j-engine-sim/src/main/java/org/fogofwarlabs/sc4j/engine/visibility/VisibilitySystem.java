package org.fogofwarlabs.sc4j.engine.visibility;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.spatial.UnitBounds;
import org.jetbrains.annotations.NotNull;

/**
 * Decides what each player sees: sight of units, explored and visible areas, cloaking and detection. Positions and ranges are world units. A
 * unit in the game off the map ({@link Unit#isInWorld()}) gives no sight, detects no unit and is seen by no player ({@link #isUnitVisible}).
 * <p>
 * Sight changes when {@link #updateSight} or the system's phase runs. The queries read the state of the last update, change nothing, draw no
 * random value and allocate nothing. Players are visited in ascending slot index order. The engine default is {@link OmniscientVisibility}.
 * <p>
 * The interface does not require a tick phase; {@link StandardVisibilitySystem} is also a {@link TickPhase}.
 */
public interface VisibilitySystem extends GameSystem {
    /**
     * The key of the visibility system.
     */
    @NotNull SystemKey<VisibilitySystem> KEY = SystemKey.of("visibility", VisibilitySystem.class, OmniscientVisibility::new);

    /**
     * Checks whether a player currently sees a point.
     *
     * @param player the player
     * @param x      the x coordinate
     * @param y      the y coordinate
     * @return {@code true} if the point is in the player's sight, {@code false} otherwise
     */
    boolean isVisible(@NotNull Player player, int x, int y);

    /**
     * Checks whether a player has ever seen a point.
     *
     * @param player the player
     * @param x      the x coordinate
     * @param y      the y coordinate
     * @return {@code true} if the point is explored by the player, {@code false} otherwise
     */
    boolean isExplored(@NotNull Player player, int x, int y);

    /**
     * Checks whether a player sees a unit: any part of the ground it covers is in the player's sight and, if it is cloaked, the player detects it.
     * <p>
     * A unit covers the cell of its position and, while its bounds are placed ({@link UnitBounds#isPlaced}), every cell they overlap.
     *
     * @param player the player
     * @param unit   the unit
     * @return {@code true} if the player sees the unit, {@code false} otherwise
     */
    boolean isUnitVisible(@NotNull Player player, @NotNull Unit unit);

    /**
     * Checks whether a player detects a unit that may be hidden from it, such as a cloaked unit.
     *
     * @param player the player
     * @param unit   the unit
     * @return {@code true} if the unit is not hidden from the player, {@code false} otherwise
     */
    boolean isDetected(@NotNull Player player, @NotNull Unit unit);

    /**
     * Returns the current sight range of a unit, after its stat modifiers.
     *
     * @param unit the unit
     * @return the sight range in world units
     */
    int getSightRange(@NotNull Unit unit);

    /**
     * Updates the sight a unit gives its owner after it moved, changed type or changed its sight range.
     *
     * @param unit the unit
     */
    void updateSight(@NotNull Unit unit);

    /**
     * Sets whether a unit is cloaked: hidden from the players that do not detect it.
     *
     * @param unit    the unit
     * @param cloaked whether the unit is cloaked
     */
    void setCloaked(@NotNull Unit unit, boolean cloaked);

    /**
     * Tells whether a unit is cloaked, whichever players detect it.
     *
     * @param unit the unit
     * @return {@code true} if the unit is cloaked, {@code false} otherwise
     */
    boolean isCloaked(@NotNull Unit unit);
}
