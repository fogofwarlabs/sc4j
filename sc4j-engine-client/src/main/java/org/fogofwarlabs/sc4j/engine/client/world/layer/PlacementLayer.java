package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.projection.WorldProjection;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.world.pick.WorldPicker;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.map.grid.CellRange;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.production.AttachedFootprint;
import org.fogofwarlabs.sc4j.engine.production.PlacementRules;
import org.fogofwarlabs.sc4j.engine.production.PlacementVerdict;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Shows where a building would stand: the engine default placement {@link WorldLayer}. It decides nothing itself; the game's
 * {@link PlacementRules} ({@link GameView#findPlacementRules}) give the footprint, the grid sites line up on and every verdict, as the local player
 * knows the site (blockers the player does not see do not count). While a building's footprint is shown ({@link #show}), the layer snaps it to
 * the rules' site grid under the pointer (its top-left corner on the corner of the cell's box nearest to the pointed top-left corner) and draws
 * each cell of the grid the footprint covers in the cell's own shape through the projection (squares on a square grid, diamonds on an isometric
 * one), green where the rules place the cell ({@link PlacementRules#checkCell}) and red where they do not, the mod's {@link PlacementGhost} of the
 * building over them ({@link #setGhost}) and the footprint's outline, green when the rules take the site ({@link PlacementRules#checkSite}) and red
 * otherwise. The unit that places the building ({@link #show(UnitType, Unit)}) is the builder of every check, so a worker does not block its own
 * site, and a footprint that comes with the site ({@link PlacementRules#findAttachedFootprint}), such as an add-on, is drawn the same way at its
 * offset. Rules without a site grid show the footprint alone. The snapped centre ({@link #getCenterX}, {@link #getCenterY}) is the target of the
 * build command. The cell and outline colours are the theme's {@link WorldStyles} ({@link #setTheme}). A view without placement rules shows no
 * footprint: the build command then takes the target the pointer picks, and the game alone decides the site.
 */
public final class PlacementLayer implements WorldLayer {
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
    private @Nullable AttachedFootprint attached;

    private int footprintWidth;
    private int footprintHeight;
    private int left;
    private int top;

    /**
     * Creates a {@link PlacementLayer} instance that shows no footprint and no ghost.
     *
     * @param canvas the canvas the layer draws on
     * @param view   the game view
     * @param picker the picker that converts the pointer to the world
     */
    public PlacementLayer(@NotNull Canvas canvas, @NotNull GameView view, @NotNull WorldPicker picker) {
        this.canvas = canvas;
        this.view   = view;
        this.picker = picker;

        this.corners        = new float[WorldProjection.OUTLINE_LENGTH];
        this.cellOutlines   = new VisibleCellRange();
        this.footprintCells = new CellRange();

        this.ghost = null;

        this.placeableColor        = Theme.EMPTY.getColor(WorldStyles.PLACEABLE_COLOR);
        this.blockedColor          = Theme.EMPTY.getColor(WorldStyles.BLOCKED_COLOR);
        this.placeableOutlineColor = Theme.EMPTY.getColor(WorldStyles.PLACEABLE_OUTLINE_COLOR);
        this.blockedOutlineColor   = Theme.EMPTY.getColor(WorldStyles.BLOCKED_OUTLINE_COLOR);

        this.type     = null;
        this.builder  = null;
        this.attached = null;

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
    public @Nullable UnitType getType() {
        return this.type;
    }

    /**
     * @return the unit that places the shown building, or {@code null} while none is shown or the site has no builder
     */
    public @Nullable Unit findBuilder() {
        return this.builder;
    }

    /**
     * @return the footprint that comes with the shown site, such as an add-on, or {@code null} if it has none or none is shown
     */
    public @Nullable AttachedFootprint findAttachedFootprint() {
        return this.attached;
    }

    /**
     * @return the world x of the snapped footprint's centre
     */
    public int getCenterX() {
        return this.left + this.footprintWidth / HALF_DIVISOR;
    }

    /**
     * @return the world y of the snapped footprint's centre
     */
    public int getCenterY() {
        return this.top + this.footprintHeight / HALF_DIVISOR;
    }

    /**
     * @return the drawer of the building's picture over the footprint, or {@code null} for the footprint alone
     */
    public @Nullable PlacementGhost getGhost() {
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
     * Shows the footprint of a building type without builder until {@link #hide}, at the size the game's placement rules give it; a view without
     * placement rules shows none.
     *
     * @param type the building type
     */
    public void show(@NotNull UnitType type) {
        this.show(type, null);
    }

    /**
     * Shows the footprint of a building type that a builder places until {@link #hide}, at the size the game's placement rules give it, with the
     * footprint that comes with the site; a view without placement rules shows none.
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
        this.attached        = rules.findAttachedFootprint(builder, type);
        this.footprintWidth  = Math.max(rules.getFootprintWidth(type), 1);
        this.footprintHeight = Math.max(rules.getFootprintHeight(type), 1);
    }

    /**
     * Hides the footprint.
     */
    public void hide() {
        this.type     = null;
        this.builder  = null;
        this.attached = null;
    }

    /**
     * Moves the footprint to the pointer: its centre under the pointer, snapped to the rules' site grid.
     *
     * @param x the framebuffer column of the pointer
     * @param y the framebuffer row of the pointer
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
     * Checks the snapped site by the game's placement rules as the local player knows it (every unit counts without a local player).
     *
     * @return the verdict of the site, {@link PlacementVerdict#NOT_BUILDABLE} while no footprint is shown
     */
    public @NotNull PlacementVerdict checkSite() {
        UnitType shown = this.type;
        PlacementRules rules = this.view.findPlacementRules();

        if (shown == null || rules == null) {
            return PlacementVerdict.NOT_BUILDABLE;
        }

        return rules.checkSite(this.builder, shown, this.getCenterX(), this.getCenterY(), this.view.getLocalPlayer());
    }

    /**
     * Checks whether the building may stand on the snapped site: the game's placement rules take it ({@link #checkSite}).
     *
     * @return {@code true} if the building may stand on the snapped site, {@code false} otherwise
     */
    public boolean isBuildable() {
        return this.checkSite().isPlaceable();
    }

    /**
     * Draws the layer for a frame: each cell of the site grid under the shown footprint and under the footprint that comes with the site in its
     * own shape and the colour of its verdict, the ghosts of the buildings over them and the footprints' outlines in the colour of the site's
     * verdict.
     *
     * @param viewport the frame's viewport
     */
    @Override
    public void draw(@NotNull ViewTransform viewport) {
        UnitType shown = this.type;
        PlacementRules rules = this.view.findPlacementRules();

        if (shown == null || rules == null) {
            return;
        }

        boolean placeable = this.checkSite().isPlaceable();
        AttachedFootprint shownAttached = this.attached;

        this.drawFootprint(viewport, rules, shown, this.getCenterX(), this.getCenterY(), placeable);

        if (shownAttached != null) {
            this.drawFootprint(viewport, rules, shownAttached.getType(),
                               shownAttached.getCenterX(this.getCenterX()), shownAttached.getCenterY(this.getCenterY()), placeable);
        }
    }

    /**
     * Draws one footprint centered on a point: its cells of the site grid in the colours of their verdicts, the ghost of its building and its
     * outline in the colour of the site's verdict.
     */
    private void drawFootprint(@NotNull ViewTransform viewport, @NotNull PlacementRules rules, @NotNull UnitType shown,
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

                    PlacementVerdict verdict = rules.checkCell(this.builder, shown, centerX, centerY, column, row, this.view.getLocalPlayer());

                    this.cellOutlines.outlineCell(viewport, grid, column, row, this.corners);
                    this.canvas.fillQuadrilateral(this.corners, verdict.isPlaceable() ? this.placeableColor : this.blockedColor);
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
