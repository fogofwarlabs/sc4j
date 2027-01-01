package org.fogofwarlabs.sc4j.exampleclient.client;

import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.QuadrilateralUtils;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.UnitView;
import org.fogofwarlabs.sc4j.engine.client.world.layer.WorldLayer;
import org.fogofwarlabs.sc4j.engine.client.world.sprite.UnitDrawOrder;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Draws the units of the example's world as diamonds: each unit and dying unit the viewed player sees is the quadrilateral that joins the
 * midpoints of the edges of its projected bounds, filled in the owner's team colour and outlined light, in depth order ({@link UnitDrawOrder}).
 * Without a viewed player every unit is drawn.
 */
public final class ShapeLayer implements WorldLayer {
    private static final int FILL_ALPHA = 0xE0;
    private static final int OUTLINE_COLOR = 0xF0F0E0A0;

    private static final float OUTLINE_THICKNESS = 1;
    private static final float HALF = 0.5f;

    private final @NotNull Canvas canvas;
    private final @NotNull GameView view;

    private final @NotNull UnitDrawOrder order;
    private final float @NotNull [] bounds;
    private final float @NotNull [] diamond;

    /**
     * Creates a {@link ShapeLayer} instance.
     *
     * @param canvas the canvas the layer draws on
     * @param view   the game view
     */
    public ShapeLayer(@NotNull Canvas canvas, @NotNull GameView view) {
        this.canvas = canvas;
        this.view   = view;

        this.order   = new UnitDrawOrder();
        this.bounds  = new float[QuadrilateralUtils.CORNER_VALUES];
        this.diamond = new float[QuadrilateralUtils.CORNER_VALUES];
    }

    /**
     * Draws the layer for a frame: the diamond of every shown unit and dying unit the viewed player sees, in depth order.
     *
     * @param viewport the frame's viewport
     */
    @Override
    public void draw(@NotNull ViewTransform viewport) {
        Player player = this.view.findViewedPlayer();
        List<Unit> units = this.order.sort(this.view, viewport.getProjection());

        for (int index = 0; index < units.size(); index++) {
            Unit unit = units.get(index);
            UnitView unitView = this.view.getUnitView(unit);
            Player owner = unitView.findOwner();

            if (owner == null || !unitView.isPlaced() || player != null && !this.view.isUnitVisible(player, unit)) {
                continue;
            }

            viewport.outlineOnScreen(unitView.getLeft(), unitView.getTop(), unitView.getRight() + 1, unitView.getBottom() + 1, this.bounds);

            if (!QuadrilateralUtils.overlaps(this.bounds, 0, 0, viewport.getWidth(), viewport.getHeight())) {
                continue;
            }

            this.drawDiamond(this.view.getPlayerView(owner).getColor());
        }
    }

    private void drawDiamond(int teamColor) {
        float[] corners = this.bounds;
        float[] shape = this.diamond;

        for (int value = 0; value < QuadrilateralUtils.CORNER_VALUES; value++) {
            shape[value] = (corners[value] + corners[(value + 2) % QuadrilateralUtils.CORNER_VALUES]) * HALF;
        }

        this.canvas.fillQuadrilateral(shape, teamColor << Byte.SIZE | FILL_ALPHA);
        this.canvas.drawQuadrilateral(shape, OUTLINE_THICKNESS, OUTLINE_COLOR);
    }
}
