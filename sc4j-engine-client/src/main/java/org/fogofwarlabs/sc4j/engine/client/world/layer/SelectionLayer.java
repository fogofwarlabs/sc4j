package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.command.Selection;
import org.fogofwarlabs.sc4j.engine.client.projection.WorldProjection;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.QuadrilateralUtils;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.view.CombatView;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.UnitFacets;
import org.fogofwarlabs.sc4j.engine.client.view.UnitView;
import org.fogofwarlabs.sc4j.engine.client.world.pick.SelectionDrag;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Engine default selection {@link WorldLayer}: outlines the bounds of each placed selected unit with its hit point and damage layer bars below,
 * and the box of a running {@link SelectionDrag}, in the theme's {@link WorldStyles#SELECTION_COLOR}.
 * <p>
 * The layer draws every unit bar of the world view: with {@link #setDamagedUnitBarsShown} it also draws the bars of the damaged units that are not
 * selected, under the outlines, so that each unit shows its bars once.
 */
public final class SelectionLayer implements WorldLayer {
    private static final float OUTLINE_THICKNESS = 1;

    private final @NotNull Canvas canvas;
    private final @NotNull GameView view;
    private final @NotNull Selection selection;
    private final @NotNull SelectionDrag drag;

    private final float @NotNull [] corners;

    private @NotNull StatusBar statusBar;
    private boolean damagedUnitBarsShown;
    private int selectionColor;

    /**
     * Creates a {@link SelectionLayer} instance in the default look of the bars and the {@link WorldStyles}.
     *
     * @param canvas    the canvas the layer draws on
     * @param view      the game view
     * @param selection the local player's selection
     * @param drag      the selection drag, whose box the layer outlines
     */
    public SelectionLayer(@NotNull Canvas canvas, @NotNull GameView view, @NotNull Selection selection, @NotNull SelectionDrag drag) {
        this.canvas    = canvas;
        this.view      = view;
        this.selection = selection;
        this.drag      = drag;

        this.corners = new float[WorldProjection.OUTLINE_LENGTH];

        this.statusBar            = StatusBar.DEFAULT;
        this.damagedUnitBarsShown = false;
        this.selectionColor       = Theme.EMPTY.getColor(WorldStyles.SELECTION_COLOR);
    }

    /**
     * Sets the look of the hit point and damage layer bars.
     *
     * @param statusBar the bar look
     */
    public void setStatusBar(@NotNull StatusBar statusBar) {
        this.statusBar = statusBar;
    }

    /**
     * Sets whether the layer also draws the bars of each placed unit the viewed player sees that is below its full hit points or damage layer
     * points ({@link StatusBar#isFull}). Without a viewed player every damaged unit shows its bars.
     *
     * @param damagedUnitBarsShown {@code true} to draw the bars of damaged units, {@code false} to draw the bars of selected units only
     */
    public void setDamagedUnitBarsShown(boolean damagedUnitBarsShown) {
        this.damagedUnitBarsShown = damagedUnitBarsShown;
    }

    /**
     * Sets the theme whose {@link WorldStyles#SELECTION_COLOR} the outlines take.
     *
     * @param theme the theme
     */
    @Override
    public void setTheme(@NotNull Theme theme) {
        this.selectionColor = theme.getColor(WorldStyles.SELECTION_COLOR);
    }


    /**
     * Draws the layer for a frame: the bars of the damaged units that are not selected if shown, the outlines and bars of the selected units and
     * the box of a running selection drag.
     *
     * @param viewport the frame's viewport
     */
    @Override
    public void draw(@NotNull ViewTransform viewport) {
        if (this.damagedUnitBarsShown) {
            this.drawDamagedUnitBars(viewport);
        }

        List<Unit> units = this.selection.getUnits();

        for (int index = 0; index < units.size(); index++) {
            UnitView unitView = this.view.getUnitView(units.get(index));

            if (!unitView.isPlaced()) {
                continue;
            }

            viewport.outlineOnScreen(unitView.getLeft(), unitView.getTop(), unitView.getRight() + 1, unitView.getBottom() + 1, this.corners);
            this.canvas.drawQuadrilateral(this.corners, OUTLINE_THICKNESS, this.selectionColor);

            CombatView combat = unitView.find(UnitFacets.COMBAT);

            if (combat != null) {
                this.statusBar.drawUnitBars(this.canvas, this.corners, combat);
            }
        }

        if (this.drag.isDragging()) {
            float left = this.drag.getLeft();
            float top = this.drag.getTop();

            this.canvas.drawRectangle(left, top, this.drag.getRight() - left, this.drag.getBottom() - top, OUTLINE_THICKNESS, this.selectionColor);
        }
    }

    /**
     * Draws the bars of every placed unit the viewed player sees that is below its full points and not selected, unless it lies outside the shown
     * area.
     */
    private void drawDamagedUnitBars(@NotNull ViewTransform viewport) {
        Player player = this.view.findViewedPlayer();
        List<Unit> units = this.view.getUnits();

        for (int index = 0; index < units.size(); index++) {
            Unit unit = units.get(index);
            UnitView unitView = this.view.getUnitView(unit);
            CombatView combat = unitView.find(UnitFacets.COMBAT);

            if (combat == null || StatusBar.isFull(combat) || !unitView.isPlaced() || this.selection.contains(unit) ||
                player != null && !this.view.isUnitVisible(player, unit)) {
                continue;
            }

            viewport.outlineOnScreen(unitView.getLeft(), unitView.getTop(), unitView.getRight() + 1, unitView.getBottom() + 1, this.corners);

            if (QuadrilateralUtils.overlaps(this.corners, 0, 0, viewport.getWidth(), viewport.getHeight())) {
                this.statusBar.drawUnitBars(this.canvas, this.corners, combat);
            }
        }
    }
}
