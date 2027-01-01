package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.command.Selection;
import org.fogofwarlabs.sc4j.engine.client.projection.WorldProjection;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.UnitView;
import org.fogofwarlabs.sc4j.engine.client.world.pick.WorldPicker;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.map.grid.CellRange;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.order.QueuedOrder;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.PlacementRules;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Engine default placement {@link WorldLayer}: shows where a building would stand by the game's {@link PlacementRules}
 * ({@link GameView#findPlacementRules}), as the local player knows the site.
 * <p>
 * While a footprint is shown ({@link #show}), the layer snaps it to the rules' site grid under the pointer and draws each covered cell in its own
 * shape and the colour of its verdict ({@link PlacementRules#checkCell}), then the {@link PlacementGhost} and the outline in the colour of the
 * site's verdict ({@link PlacementRules#checkSite}), in the theme's {@link WorldStyles}. The builder is the builder of every check. Rules
 * without a site grid show the footprint alone; a view without placement rules shows none.
 * <p>
 * A layer with a selection also shows the sites of the queued construction orders of each selected, placed unit of the local player (any
 * selected unit without a local player) the same way, with the unit as builder: every queued order ({@link UnitView#getQueuedOrders}) at a
 * point whose operand is a unit type with a footprint.
 */
public class PlacementLayer implements WorldLayer {
    /**
     * The colour the ghost of a building is drawn in where it may stand: its own colours, see-through.
     */
    public static final int GHOST_COLOR = 0xFFFFFFA0;
    /**
     * The colour the ghost of a building is drawn in where it may not stand: reddened, see-through.
     */
    public static final int BLOCKED_GHOST_COLOR = 0xFF8080A0;

    private static final float OUTLINE_THICKNESS = 1;
    private static final int HALF_DIVISOR = 2;

    private final @NotNull Canvas canvas;
    private final @NotNull GameView view;
    private final @NotNull WorldPicker picker;
    private final @Nullable Selection selection;

    private final float @NotNull [] corners;
    private final @NotNull VisibleCellRange cellOutlines;
    private final @NotNull CellRange footprintCells;

    private @Nullable PlacementGhost ghost;

    private int placeableColor;
    private int blockedColor;
    private int placeableOutlineColor;
    private int blockedOutlineColor;

    private @Nullable UnitType type;
    private @Nullable Unit builder;

    private int footprintWidth;
    private int footprintHeight;
    private int left;
    private int top;

    /**
     * Creates a {@link PlacementLayer} instance that shows no footprint, no ghost and no queued site.
     *
     * @param canvas the canvas the layer draws on
     * @param view   the game view
     * @param picker the picker that converts the pointer to the world
     */
    public PlacementLayer(@NotNull Canvas canvas, @NotNull GameView view, @NotNull WorldPicker picker) {
        this(canvas, view, picker, null);
    }

    /**
     * Creates a {@link PlacementLayer} instance that shows no footprint and no ghost, and the queued sites of a selection's units.
     *
     * @param canvas    the canvas the layer draws on
     * @param view      the game view
     * @param picker    the picker that converts the pointer to the world
     * @param selection the local player's selection, or {@code null} to show no queued site
     */
    public PlacementLayer(@NotNull Canvas canvas, @NotNull GameView view, @NotNull WorldPicker picker, @Nullable Selection selection) {
        this.canvas    = canvas;
        this.view      = view;
        this.picker    = picker;
        this.selection = selection;

        this.corners        = new float[WorldProjection.OUTLINE_LENGTH];
        this.cellOutlines   = new VisibleCellRange();
        this.footprintCells = new CellRange();

        this.ghost = null;

        this.placeableColor        = Theme.EMPTY.getColor(WorldStyles.PLACEABLE_COLOR);
        this.blockedColor          = Theme.EMPTY.getColor(WorldStyles.BLOCKED_COLOR);
        this.placeableOutlineColor = Theme.EMPTY.getColor(WorldStyles.PLACEABLE_OUTLINE_COLOR);
        this.blockedOutlineColor   = Theme.EMPTY.getColor(WorldStyles.BLOCKED_OUTLINE_COLOR);

        this.type    = null;
        this.builder = null;

        this.footprintWidth  = 0;
        this.footprintHeight = 0;
        this.left            = 0;
        this.top             = 0;
    }

    /**
     * @return {@code true} if a footprint is shown, {@code false} otherwise
     */
    public boolean isShown() {
        return this.type != null;
    }

    /**
     * @return the building type whose footprint is shown, or {@code null} while none is shown
     */
    public @Nullable UnitType findType() {
        return this.type;
    }

    /**
     * @return the unit that places the shown building, or {@code null} while none is shown or the site has no builder
     */
    public @Nullable Unit findBuilder() {
        return this.builder;
    }

    /**
     * @return the world x of the snapped footprint's center
     */
    public int getCenterX() {
        return this.left + this.footprintWidth / HALF_DIVISOR;
    }

    /**
     * @return the world y of the snapped footprint's center
     */
    public int getCenterY() {
        return this.top + this.footprintHeight / HALF_DIVISOR;
    }

    /**
     * @return the drawer of the building's picture over the footprint, or {@code null} for the footprint alone
     */
    public @Nullable PlacementGhost findGhost() {
        return this.ghost;
    }

    /**
     * Sets the drawer of the building's picture over the footprint.
     *
     * @param ghost the drawer, or {@code null} for the footprint alone
     */
    public void setGhost(@Nullable PlacementGhost ghost) {
        this.ghost = ghost;
    }

    /**
     * Sets the theme whose {@link WorldStyles} the cells and the outline take.
     *
     * @param theme the theme
     */
    @Override
    public void setTheme(@NotNull Theme theme) {
        this.placeableColor        = theme.getColor(WorldStyles.PLACEABLE_COLOR);
        this.blockedColor          = theme.getColor(WorldStyles.BLOCKED_COLOR);
        this.placeableOutlineColor = theme.getColor(WorldStyles.PLACEABLE_OUTLINE_COLOR);
        this.blockedOutlineColor   = theme.getColor(WorldStyles.BLOCKED_OUTLINE_COLOR);
    }


    /**
     * Shows the footprint of a building type without builder until {@link #hide}; a view without placement rules shows none.
     *
     * @param type the building type
     */
    public void show(@NotNull UnitType type) {
        this.show(type, null);
    }

    /**
     * Shows the footprint of a building type that a builder places until {@link #hide}; a view without placement rules shows none.
     *
     * @param type    the building type
     * @param builder the unit that places the building, or {@code null} for a site without builder
     */
    public void show(@NotNull UnitType type, @Nullable Unit builder) {
        PlacementRules rules = this.view.findPlacementRules();

        if (rules == null) {
            return;
        }

        this.type            = type;
        this.builder         = builder;
        this.footprintWidth  = Math.max(rules.getFootprintWidth(type), 1);
        this.footprintHeight = Math.max(rules.getFootprintHeight(type), 1);
    }

    /**
     * Hides the footprint.
     */
    public void hide() {
        this.type    = null;
        this.builder = null;
    }

    /**
     * Moves the footprint to the pointer: its center under the pointer, snapped to the rules' site grid.
     *
     * @param x the logical column of the pointer
     * @param y the logical row of the pointer
     */
    public void moveTo(float x, float y) {
        PlacementRules rules = this.view.findPlacementRules();
        GridTopology grid = rules != null ? rules.findSiteGrid() : null;
        int pointedLeft = this.picker.toWorldX(x, y) - this.footprintWidth / HALF_DIVISOR;
        int pointedTop = this.picker.toWorldY(x, y) - this.footprintHeight / HALF_DIVISOR;

        if (grid == null) {
            this.left = pointedLeft;
            this.top  = pointedTop;

            return;
        }

        int snappedX = pointedLeft + grid.getCellWidth() / HALF_DIVISOR;
        int snappedY = pointedTop + grid.getCellHeight() / HALF_DIVISOR;
        int column = grid.findColumn(snappedX, snappedY);
        int row = grid.findRow(snappedX, snappedY);

        this.left = grid.getCenterX(column, row) - grid.getCellWidth() / HALF_DIVISOR;
        this.top  = grid.getCenterY(column, row) - grid.getCellHeight() / HALF_DIVISOR;
    }

    /**
     * Checks the snapped site by the game's placement rules as the local player knows it, counting every unit if there is no local player.
     *
     * @return {@link ActionVerdict#ALLOWED} if the site takes the building, else why not, {@link ActionVerdict#NOT_BUILDABLE} while no
     *         footprint is shown
     */
    public @NotNull ActionVerdict checkSite() {
        UnitType shown = this.type;
        PlacementRules rules = this.view.findPlacementRules();

        if (shown == null || rules == null) {
            return ActionVerdict.NOT_BUILDABLE;
        }

        return rules.checkSite(this.builder, shown, this.getCenterX(), this.getCenterY(), this.view.findLocalPlayer());
    }

    /**
     * Checks whether the building may stand on the snapped site ({@link #checkSite}).
     *
     * @return {@code true} if the building may stand on the snapped site, {@code false} otherwise
     */
    public boolean isBuildable() {
        return this.checkSite().isAllowed();
    }

    /**
     * Draws the layer for a frame: the cells, ghost and outline of each queued site of the selection, then of the shown footprint.
     *
     * @param viewport the frame's viewport
     */
    @Override
    public void draw(@NotNull ViewTransform viewport) {
        UnitType shown = this.type;
        PlacementRules rules = this.view.findPlacementRules();

        if (rules == null) {
            return;
        }

        this.drawQueuedSites(viewport, rules);

        if (shown != null) {
            this.drawFootprint(viewport, rules, shown, this.builder, this.getCenterX(), this.getCenterY(), this.checkSite().isAllowed());
        }
    }

    /**
     * Draws the footprints of the queued construction orders of the selected units.
     */
    private void drawQueuedSites(@NotNull ViewTransform viewport, @NotNull PlacementRules rules) {
        Selection shownSelection = this.selection;

        if (shownSelection == null) {
            return;
        }

        Player player = this.view.findLocalPlayer();
        List<Unit> units = shownSelection.getUnits();

        for (int index = 0; index < units.size(); index++) {
            Unit unit = units.get(index);
            UnitView unitView = this.view.getUnitView(unit);

            if (!unitView.isPlaced() || player != null && unitView.findOwner() != player) {
                continue;
            }

            List<QueuedOrder> orders = unitView.getQueuedOrders();

            for (int position = 0; position < orders.size(); position++) {
                QueuedOrder order = orders.get(position);
                ContentType operand = order.findOperand();

                if (order.findTargetUnit() != null || !(operand instanceof UnitType site) || rules.getFootprintWidth(site) <= 0) {
                    continue;
                }

                int centerX = order.getTargetX();
                int centerY = order.getTargetY();

                this.drawFootprint(viewport, rules, site, unit, centerX, centerY, rules.checkSite(unit, site, centerX, centerY, player).isAllowed());
            }
        }
    }

    /**
     * Draws one footprint centered on a point: its site grid cells in the colours of their verdicts, the ghost and the outline in the colour of the
     * site's verdict.
     */
    private void drawFootprint(@NotNull ViewTransform viewport, @NotNull PlacementRules rules, @NotNull UnitType shown, @Nullable Unit siteBuilder,
                               int centerX, int centerY, boolean placeable) {
        GridTopology grid = rules.findSiteGrid();
        int width = Math.max(rules.getFootprintWidth(shown), 1);
        int height = Math.max(rules.getFootprintHeight(shown), 1);
        int footprintLeft = centerX - width / HALF_DIVISOR;
        int footprintTop = centerY - height / HALF_DIVISOR;
        int right = footprintLeft + width - 1;
        int bottom = footprintTop + height - 1;

        if (grid != null) {
            CellRange range = this.footprintCells;

            range.set(grid, footprintLeft, footprintTop, right, bottom);

            for (int row = range.getFirstRow(); row <= range.getLastRow(); row++) {
                for (int column = range.getFirstColumn(); column <= range.getLastColumn(); column++) {
                    if (!grid.overlaps(column, row, footprintLeft, footprintTop, right, bottom)) {
                        continue;
                    }

                    ActionVerdict verdict = rules.checkCell(siteBuilder, shown, centerX, centerY, column, row, this.view.findLocalPlayer());

                    this.cellOutlines.outlineCell(viewport, grid, column, row, this.corners);
                    this.canvas.fillQuadrilateral(this.corners, verdict.isAllowed() ? this.placeableColor : this.blockedColor);
                }
            }
        }

        PlacementGhost current = this.ghost;

        if (current != null) {
            current.drawGhost(viewport, shown, centerX, centerY, placeable ? GHOST_COLOR : BLOCKED_GHOST_COLOR);
        }

        viewport.outlineOnScreen(footprintLeft, footprintTop, footprintLeft + width, footprintTop + height, this.corners);
        this.canvas.drawQuadrilateral(this.corners, OUTLINE_THICKNESS, placeable ? this.placeableOutlineColor : this.blockedOutlineColor);
    }
}
