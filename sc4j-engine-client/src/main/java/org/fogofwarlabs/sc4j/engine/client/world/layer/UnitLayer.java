package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.projection.WorldProjection;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.QuadrilateralUtils;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.UnitView;
import org.fogofwarlabs.sc4j.engine.client.world.sprite.UnitDrawOrder;
import org.fogofwarlabs.sc4j.engine.content.type.MovementLayer;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.visibility.Sighting;
import org.fogofwarlabs.sc4j.engine.visibility.SightingMemory;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Engine default unit {@link WorldLayer} without pictures: draws the units and dying units the viewed player sees as shapes in depth order
 * ({@link UnitDrawOrder}), filled in the owner's team colour and outlined darker. A structure ({@link UnitTag#STRUCTURE}) shows the projected
 * footprint of its bounds, a unit on the {@link MovementLayer#AIR} layer a diamond and any other unit a circle inside its bounds. A unit that holds
 * resources ({@link UnitTag#RESOURCE_CONTAINER}) takes the theme's {@link WorldStyles#RESOURCE_COLOR}. Without a viewed player every unit is
 * drawn.
 * <p>
 * With the sighting memory of the viewed player ({@link #setSightingMemory}) the layer first draws, under the units, each sighting whose unit
 * left the game or the player does not see, as the shape of the unit's type when seen at its bounds when seen, in depth order. The fog layer
 * over the units dims them.
 * <p>
 * The engine default unit layer of a world view is a {@link WorldView} of this layer and a {@link ProjectileLayer} ({@link #createStandardView}).
 */
public final class UnitLayer implements WorldLayer {
    private static final int FILL_ALPHA = 0xC0;
    private static final int OUTLINE_ALPHA = 0xFF;
    private static final int OUTLINE_SHADE_MASK = 0x7F7F7F;

    private static final float OUTLINE_THICKNESS = 1;

    /**
     * The number of edges of the polygon a circle is drawn as.
     */
    private static final int CIRCLE_EDGES = 16;
    /**
     * The x of each corner of the right half of the unit circle, from the top to the bottom.
     */
    private static final float @NotNull [] HALF_CIRCLE_X;
    /**
     * The y of each corner of the right half of the unit circle, from the top to the bottom.
     */
    private static final float @NotNull [] HALF_CIRCLE_Y;

    static {
        int halfEdges = CIRCLE_EDGES / 2;

        HALF_CIRCLE_X = new float[halfEdges + 1];
        HALF_CIRCLE_Y = new float[halfEdges + 1];

        for (int index = 0; index <= halfEdges; index++) {
            double angle = Math.PI * index / halfEdges;

            HALF_CIRCLE_X[index] = (float) Math.sin(angle);
            HALF_CIRCLE_Y[index] = (float) -Math.cos(angle);
        }
    }

    /**
     * Creates the engine default unit layer of a world view without pictures: the units as shapes ({@link UnitLayer}) and the projectiles as dots
     * over them ({@link ProjectileLayer}).
     *
     * @param canvas the canvas the layers draw on
     * @param view   the game view
     * @return the created {@link WorldView} instance
     */
    public static @NotNull WorldView createStandardView(@NotNull Canvas canvas, @NotNull GameView view) {
        return new WorldView(List.of(new UnitLayer(canvas, view), new ProjectileLayer(canvas, view)));
    }

    /**
     * Checks whether a layer draws a sighting of a player: its unit left its pool slot or the game, or the player does not see the unit.
     *
     * @param view     the game view
     * @param player   the player of the sighting's memory
     * @param sighting the sighting
     * @return {@code true} if the layer draws the sighting, {@code false} if it draws the unit or nothing
     */
    static boolean isSightingDrawn(@NotNull GameView view, @NotNull Player player, @NotNull Sighting sighting) {
        Unit unit = sighting.findUnit();

        return unit == null || !unit.isInGame() || !view.isUnitVisible(player, unit);
    }


    private final @NotNull Canvas canvas;
    private final @NotNull GameView view;

    private final @NotNull UnitDrawOrder order;
    private final float @NotNull [] corners;
    private final float @NotNull [] shapeCorners;

    private int resourceColor;
    private @Nullable SightingMemory sightingMemory;

    /**
     * Creates a {@link UnitLayer} instance in the default look of the {@link WorldStyles}.
     *
     * @param canvas the canvas the layer draws on
     * @param view   the game view
     */
    public UnitLayer(@NotNull Canvas canvas, @NotNull GameView view) {
        this.canvas = canvas;
        this.view   = view;

        this.order        = new UnitDrawOrder();
        this.corners      = new float[WorldProjection.OUTLINE_LENGTH];
        this.shapeCorners = new float[QuadrilateralUtils.CORNER_VALUES];

        this.resourceColor  = Theme.EMPTY.getColor(WorldStyles.RESOURCE_COLOR);
        this.sightingMemory = null;
    }

    /**
     * Sets the theme whose {@link WorldStyles#RESOURCE_COLOR} the units that hold resources take.
     *
     * @param theme the theme
     */
    @Override
    public void setTheme(@NotNull Theme theme) {
        this.resourceColor = theme.getColor(WorldStyles.RESOURCE_COLOR);
    }

    /**
     * Sets the memory whose sightings the layer draws while it is the memory of the viewed player.
     *
     * @param memory the memory, or {@code null} for none
     */
    @Override
    public void setSightingMemory(@Nullable SightingMemory memory) {
        this.sightingMemory = memory;
    }


    /**
     * Draws the layer for a frame: the shape of each sighting of the viewed player whose unit left the game or the player does not see, then the
     * shape of every shown unit and dying unit the viewed player sees, both in depth order.
     *
     * @param viewport the frame's viewport
     */
    @Override
    public void draw(@NotNull ViewTransform viewport) {
        Player player = this.view.findViewedPlayer();
        SightingMemory memory = this.sightingMemory;

        if (memory != null && player != null && memory.getPlayer() == player) {
            List<Sighting> sightings = this.order.sort(memory, viewport.getProjection());

            for (int index = 0; index < sightings.size(); index++) {
                Sighting sighting = sightings.get(index);
                Player owner = sighting.findOwner();

                if (owner != null && isSightingDrawn(this.view, player, sighting)) {
                    this.drawShape(viewport, sighting, this.view.getPlayerView(owner).getColor());
                }
            }
        }

        List<Unit> units = this.order.sort(this.view, viewport.getProjection());

        for (int index = 0; index < units.size(); index++) {
            Unit unit = units.get(index);
            UnitView unitView = this.view.getUnitView(unit);
            Player owner = unitView.findOwner();

            if (owner == null || !unitView.isPlaced() || player != null && !this.view.isUnitVisible(player, unit)) {
                continue;
            }

            this.drawShape(viewport, unitView, this.view.getPlayerView(owner).getColor());
        }
    }

    /**
     * Draws the shape of one unit in a team colour, or in the resource colour for a unit that holds resources, unless it lies outside the shown
     * area.
     *
     * @param viewport  the frame's viewport
     * @param unitView  the unit's view
     * @param teamColor the owner's team colour, packed {@code 0xRRGGBB}
     */
    void drawShape(@NotNull ViewTransform viewport, @NotNull UnitView unitView, int teamColor) {
        if (this.outline(viewport, unitView.getLeft(), unitView.getTop(), unitView.getRight(), unitView.getBottom())) {
            this.fillShape(unitView.hasTag(UnitTag.RESOURCE_CONTAINER), unitView.hasTag(UnitTag.STRUCTURE),
                           unitView.findMovementLayer() == MovementLayer.AIR, teamColor);
        }
    }

    /**
     * Draws the shape of one sighting as {@link #drawShape(ViewTransform, UnitView, int)} draws a unit, from the type and the bounds when seen.
     *
     * @param viewport  the frame's viewport
     * @param sighting  the sighting
     * @param teamColor the owner's team colour, packed {@code 0xRRGGBB}
     */
    void drawShape(@NotNull ViewTransform viewport, @NotNull Sighting sighting, int teamColor) {
        if (this.outline(viewport, sighting.getLeft(), sighting.getTop(), sighting.getRight(), sighting.getBottom())) {
            this.fillShape(sighting.hasTag(UnitTag.RESOURCE_CONTAINER), sighting.hasTag(UnitTag.STRUCTURE),
                           sighting.findMovementLayer() == MovementLayer.AIR, teamColor);
        }
    }

    /**
     * Projects bounds with inclusive edges into the outline corners and checks whether the outline overlaps the shown area.
     */
    private boolean outline(@NotNull ViewTransform viewport, int left, int top, int right, int bottom) {
        viewport.outlineOnScreen(left, top, right + 1, bottom + 1, this.corners);

        return QuadrilateralUtils.overlaps(this.corners, 0, 0, viewport.getWidth(), viewport.getHeight());
    }

    /**
     * Draws the shape of the outline: the outline itself for a structure, else a diamond for an air unit or a circle.
     */
    private void fillShape(boolean resource, boolean structure, boolean air, int teamColor) {
        int fill = resource ? this.resourceColor : teamColor << Byte.SIZE | FILL_ALPHA;
        int outline = (fill >>> (Byte.SIZE + 1) & OUTLINE_SHADE_MASK) << Byte.SIZE | OUTLINE_ALPHA;

        if (structure) {
            this.canvas.fillQuadrilateral(this.corners, fill);
            this.canvas.drawQuadrilateral(this.corners, OUTLINE_THICKNESS, outline);
        } else if (air) {
            this.drawDiamond(fill, outline);
        } else {
            this.drawCircle(fill, outline);
        }
    }

    /**
     * Draws the diamond that touches the middle of each side of the box around the outline.
     */
    private void drawDiamond(int fill, int outline) {
        float left = QuadrilateralUtils.getLeft(this.corners);
        float top = QuadrilateralUtils.getTop(this.corners);
        float right = QuadrilateralUtils.getRight(this.corners);
        float bottom = QuadrilateralUtils.getBottom(this.corners);
        float centerX = (left + right) / 2;
        float centerY = (top + bottom) / 2;
        float[] diamond = this.shapeCorners;

        diamond[0] = centerX;
        diamond[1] = top;
        diamond[2] = right;
        diamond[3] = centerY;
        diamond[4] = centerX;
        diamond[5] = bottom;
        diamond[6] = left;
        diamond[7] = centerY;

        this.canvas.fillQuadrilateral(diamond, fill);
        this.canvas.drawQuadrilateral(diamond, OUTLINE_THICKNESS, outline);
    }

    /**
     * Draws the circle in the middle of the box around the outline, as wide as the box's shorter side: a polygon of {@value #CIRCLE_EDGES} edges
     * filled as horizontal strips from the top down.
     */
    private void drawCircle(int fill, int outline) {
        float centerX = (QuadrilateralUtils.getLeft(this.corners) + QuadrilateralUtils.getRight(this.corners)) / 2;
        float centerY = (QuadrilateralUtils.getTop(this.corners) + QuadrilateralUtils.getBottom(this.corners)) / 2;
        float radius = Math.min(QuadrilateralUtils.getWidth(this.corners), QuadrilateralUtils.getHeight(this.corners)) / 2;
        float[] strip = this.shapeCorners;

        for (int index = 1; index < HALF_CIRCLE_X.length; index++) {
            float upperX = radius * HALF_CIRCLE_X[index - 1];
            float upperY = centerY + radius * HALF_CIRCLE_Y[index - 1];
            float lowerX = radius * HALF_CIRCLE_X[index];
            float lowerY = centerY + radius * HALF_CIRCLE_Y[index];

            strip[0] = centerX + upperX;
            strip[1] = upperY;
            strip[2] = centerX + lowerX;
            strip[3] = lowerY;
            strip[4] = centerX - lowerX;
            strip[5] = lowerY;
            strip[6] = centerX - upperX;
            strip[7] = upperY;

            this.canvas.fillQuadrilateral(strip, fill);
            this.canvas.drawLine(centerX + upperX, upperY, centerX + lowerX, lowerY, OUTLINE_THICKNESS, outline);
            this.canvas.drawLine(centerX - upperX, upperY, centerX - lowerX, lowerY, OUTLINE_THICKNESS, outline);
        }
    }
}
