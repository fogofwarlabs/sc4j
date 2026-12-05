package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.command.Selection;
import org.fogofwarlabs.sc4j.engine.client.projection.WorldProjection;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.RallyPointView;
import org.fogofwarlabs.sc4j.engine.client.view.UnitFacets;
import org.fogofwarlabs.sc4j.engine.client.view.UnitView;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Draws the rally points of the selection in the world view: the engine default rally {@link WorldLayer}. Each selected, placed unit of the local
 * player (any selected unit without a local player) that has a rally point ({@link UnitFacets#RALLY_POINT}) gets a line from its position to the
 * rally point and a marker there: a small square of the ground, through the projection, filled and outlined, in the theme's
 * {@link WorldStyles#RALLY_COLOR} and {@link WorldStyles#RALLY_MARKER_COLOR} ({@link #setTheme}).
 */
public final class RallyLayer implements WorldLayer {
    private static final float LINE_THICKNESS = 1;
    /**
     * The half side of the marker's ground square in world units.
     */
    private static final int MARKER_HALF_SIZE = 6;

    private final @NotNull Canvas canvas;
    private final @NotNull GameView view;
    private final @NotNull Selection selection;

    private final float @NotNull [] corners;

    private int rallyColor;
    private int markerColor;

    /**
     * Creates a {@link RallyLayer} instance in the default look of the {@link WorldStyles}.
     *
     * @param canvas    the canvas the layer draws on
     * @param view      the game view
     * @param selection the local player's selection
     */
    public RallyLayer(@NotNull Canvas canvas, @NotNull GameView view, @NotNull Selection selection) {
        this.canvas    = canvas;
        this.view      = view;
        this.selection = selection;

        this.corners = new float[WorldProjection.OUTLINE_LENGTH];

        this.rallyColor  = Theme.EMPTY.getColor(WorldStyles.RALLY_COLOR);
        this.markerColor = Theme.EMPTY.getColor(WorldStyles.RALLY_MARKER_COLOR);
    }

    /**
     * Sets the theme whose {@link WorldStyles#RALLY_COLOR} and {@link WorldStyles#RALLY_MARKER_COLOR} the lines and markers take.
     *
     * @param theme the theme
     */
    @Override
    public void setTheme(@NotNull Theme theme) {
        this.rallyColor  = theme.getColor(WorldStyles.RALLY_COLOR);
        this.markerColor = theme.getColor(WorldStyles.RALLY_MARKER_COLOR);
    }

    /**
     * Draws the layer for a frame: the line and the marker of each selected unit's rally point.
     *
     * @param viewport the frame's viewport
     */
    @Override
    public void draw(@NotNull ViewTransform viewport) {
        Player player = this.view.getLocalPlayer();
        WorldProjection projection = viewport.getProjection();
        List<Unit> units = this.selection.getUnits();

        for (int index = 0; index < units.size(); index++) {
            UnitView unitView = this.view.getUnitView(units.get(index));
            RallyPointView rallyPoint = unitView.find(UnitFacets.RALLY_POINT);

            if (!unitView.isPlaced() || player != null && unitView.getOwner() != player || rallyPoint == null) {
                continue;
            }

            int rallyX = rallyPoint.getX();
            int rallyY = rallyPoint.getY();

            this.canvas.drawLine(viewport.toScreenX(projection.toProjectedX(unitView.getX(), unitView.getY())),
                                 viewport.toScreenY(projection.toProjectedY(unitView.getX(), unitView.getY())),
                                 viewport.toScreenX(projection.toProjectedX(rallyX, rallyY)),
                                 viewport.toScreenY(projection.toProjectedY(rallyX, rallyY)),
                                 LINE_THICKNESS, this.rallyColor);
            viewport.outlineOnScreen(rallyX - MARKER_HALF_SIZE, rallyY - MARKER_HALF_SIZE, rallyX + MARKER_HALF_SIZE, rallyY + MARKER_HALF_SIZE,
                                     this.corners);
            this.canvas.fillQuadrilateral(this.corners, this.markerColor);
            this.canvas.drawQuadrilateral(this.corners, LINE_THICKNESS, this.rallyColor);
        }
    }
}
