package org.fogofwarlabs.sc4j.engine.visibility;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.grid.CellRange;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Checks whether a player sees any cell of the game's map ({@link MapModel#getTopology()}) under a world rectangle, such as the bounds of a unit.
 * A check reads the visibility system at the center of each cell the rectangle overlaps, in row order until one is seen, and allocates nothing.
 */
final class GroundSight {
    private final @NotNull Game game;

    private final @NotNull CellRange range;

    /**
     * Creates a {@link GroundSight} instance over the map of a game.
     *
     * @param game the game
     */
    GroundSight(@NotNull Game game) {
        this.game = game;

        this.range = new CellRange();
    }

    /**
     * Checks whether a player currently sees any cell a rectangle overlaps.
     *
     * @param visibility the visibility of the game
     * @param player     the player
     * @param left       the left edge of the rectangle, inclusive
     * @param top        the top edge, inclusive
     * @param right      the right edge, inclusive
     * @param bottom     the bottom edge, inclusive
     * @return {@code true} if a cell under the rectangle is in the player's sight, {@code false} otherwise or if the game has no map
     */
    boolean isVisible(@NotNull VisibilitySystem visibility, @NotNull Player player, int left, int top, int right, int bottom) {
        MapModel map = this.game.findMap();

        if (map == null) {
            return false;
        }

        GridTopology cells = map.getTopology();

        this.range.set(cells, left, top, right, bottom);

        for (int row = this.range.getFirstRow(); row <= this.range.getLastRow(); row++) {
            for (int column = this.range.getFirstColumn(); column <= this.range.getLastColumn(); column++) {
                if (cells.overlaps(column, row, left, top, right, bottom) &&
                    visibility.isVisible(player, cells.getCenterX(column, row), cells.getCenterY(column, row))) {
                    return true;
                }
            }
        }

        return false;
    }
}
