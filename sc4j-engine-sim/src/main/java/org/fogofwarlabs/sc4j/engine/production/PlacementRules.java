package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Decides where a building may stand: its footprint around a site's center and whether the site takes it. The construction system
 * ({@link ConstructionSystem#getPlacementRules()}), the computer players and the client's placement footprint use the same rules.
 * <p>
 * Positions are world units; the footprint is centered on the site. A check with a viewer counts only the blockers the viewer sees; a check
 * without viewer counts every unit. A check may name the unit that places the building ({@code builder}): a builder that goes to the site or
 * becomes the building does not block its own site, one that stays where it stands does. A site that a game's own rules refuse gets the game's
 * own verdict ({@link ActionVerdict#ofSiteRefusal}); a game adds such refusals as listeners of {@link SiteCheckingEvent}, which the site check of
 * an implementation publishes for a site it finds placeable ({@link SiteCheckingEvent#askListeners}). The engine refusals are
 * {@link ActionVerdict#NOT_BUILDABLE} and {@link ActionVerdict#BLOCKED}.
 * <p>
 * Units off the map ({@link Unit#isInWorld()}) block no site.
 * <p>
 * Determinism contract: the checks read the simulation state, change nothing, draw no random value and allocate nothing.
 */
public interface PlacementRules {
    /**
     * Returns the width of a building's footprint.
     *
     * @param type the building type
     * @return the width in world units
     */
    int getFootprintWidth(@NotNull UnitType type);

    /**
     * Returns the height of a building's footprint.
     *
     * @param type the building type
     * @return the height in world units
     */
    int getFootprintHeight(@NotNull UnitType type);

    /**
     * Returns the distance between two neighbouring sites of a building type that a site search tries.
     *
     * @param type the building type
     * @return the distance in world units, at least {@code 1}
     */
    int getSiteStep(@NotNull UnitType type);

    /**
     * Checks whether a unit keeps a building from being placed over it.
     *
     * @param unit the unit
     * @return {@code true} if the unit blocks a building's placement, {@code false} otherwise
     */
    boolean isPlacementBlocker(@NotNull Unit unit);

    /**
     * Returns the grid whose cells a building's footprint covers and on which sites line up, such as the terrain's tile grid. A client snaps
     * its placement footprint to the grid and checks each covered cell ({@link #checkCell}).
     *
     * @return the grid, or {@code null} if sites do not line up on cells
     */
    @Nullable GridTopology findSiteGrid();


    /**
     * Checks whether a site takes a building: the terrain under its footprint and the units on it.
     *
     * @param type the building type
     * @param x    the x coordinate of the site's center
     * @param y    the y coordinate of the site's center
     * @return {@link ActionVerdict#ALLOWED} if the site takes the building, else why not
     */
    default @NotNull ActionVerdict checkSite(@NotNull UnitType type, int x, int y) {
        return this.checkSite(null, type, x, y, null);
    }

    /**
     * Checks whether a site takes a building as a viewer knows it: the terrain under its footprint and the units on it that the viewer sees.
     *
     * @param type   the building type
     * @param x      the x coordinate of the site's center
     * @param y      the y coordinate of the site's center
     * @param viewer the player whose view counts, or {@code null} for every unit
     * @return {@link ActionVerdict#ALLOWED} if the site takes the building, else why not
     */
    default @NotNull ActionVerdict checkSite(@NotNull UnitType type, int x, int y, @Nullable Player viewer) {
        return this.checkSite(null, type, x, y, viewer);
    }

    /**
     * Checks whether a site takes a building that a builder places, as a viewer knows it: the terrain under its footprint and the units on it
     * that the viewer sees, the builder only when it stays where it stands.
     *
     * @param builder the unit that places the building, or {@code null} for a site without builder
     * @param type    the building type
     * @param x       the x coordinate of the site's center
     * @param y       the y coordinate of the site's center
     * @param viewer  the player whose view counts, or {@code null} for every unit
     * @return {@link ActionVerdict#ALLOWED} if the site takes the building, else why not
     */
    @NotNull ActionVerdict checkSite(@Nullable Unit builder, @NotNull UnitType type, int x, int y, @Nullable Player viewer);

    /**
     * Checks one cell of the site grid under a building's footprint as a viewer knows it: the cell's terrain and the units the viewer sees on
     * the part of the footprint the cell covers. The site takes the building when it takes the footprint and every covered cell is placeable.
     *
     * @param type   the building type
     * @param x      the x coordinate of the site's center
     * @param y      the y coordinate of the site's center
     * @param column the column of the cell on the site grid ({@link #findSiteGrid})
     * @param row    the row of the cell on the site grid
     * @param viewer the player whose view counts, or {@code null} for every unit
     * @return {@link ActionVerdict#ALLOWED} if the cell is placeable, else why not
     */
    default @NotNull ActionVerdict checkCell(@NotNull UnitType type, int x, int y, int column, int row, @Nullable Player viewer) {
        return this.checkCell(null, type, x, y, column, row, viewer);
    }

    /**
     * Checks one cell of the site grid under the footprint of a building that a builder places, as a viewer knows it: the cell's terrain and the
     * units the viewer sees on the part of the footprint the cell covers, the builder only when it stays where it stands. The site takes the
     * building when it takes the footprint and every covered cell is placeable.
     *
     * @param builder the unit that places the building, or {@code null} for a site without builder
     * @param type    the building type
     * @param x       the x coordinate of the site's center
     * @param y       the y coordinate of the site's center
     * @param column  the column of the cell on the site grid ({@link #findSiteGrid})
     * @param row     the row of the cell on the site grid
     * @param viewer  the player whose view counts, or {@code null} for every unit
     * @return {@link ActionVerdict#ALLOWED} if the cell is placeable, else why not
     */
    @NotNull ActionVerdict checkCell(@Nullable Unit builder, @NotNull UnitType type, int x, int y, int column, int row, @Nullable Player viewer);
}
