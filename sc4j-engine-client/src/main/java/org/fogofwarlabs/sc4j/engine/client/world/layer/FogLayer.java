package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.render.Affine2;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.CellFieldTexture;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSampling;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Draws the engine default fog as a {@link WorldLayer}: covers each tile the viewed player has never seen with the unexplored colour and each
 * explored tile out of sight with the fog colour, by the visibility of the tile center. Without a viewed player the layer draws nothing.
 * <p>
 * The tiles' shades are one {@link CellFieldTexture} over the map ({@link #writeSight}), created at the first drawing. By default each tile is
 * one texel shown as a sharp tile, without smoothing or fade; {@link #setTexelsPerCell}, {@link #setSmoothingPasses},
 * {@link #setFadeMilliseconds} and {@link #setSampling} make the fog soft. A fading shade moves on the frame time ({@link #update}); the first
 * drawing, a new viewed player and a jump of the game's time show the fog at once.
 */
public final class FogLayer implements WorldLayer, AutoCloseable {
    /**
     * The default colour of unexplored tiles, packed {@code 0xRRGGBBAA}.
     */
    public static final int DEFAULT_UNEXPLORED_COLOR = 0x000000FF;
    /**
     * The default colour of explored tiles out of sight, packed {@code 0xRRGGBBAA}.
     */
    public static final int DEFAULT_FOG_COLOR = 0x00000080;
    /**
     * The cell value of a tile in sight.
     */
    public static final float VISIBLE_VALUE = 0;
    /**
     * The cell value of an explored tile out of sight.
     */
    public static final float EXPLORED_VALUE = 0.5f;
    /**
     * The cell value of an unexplored tile.
     */
    public static final float UNEXPLORED_VALUE = 1;

    private static final int ALPHA_MASK = 0xFF;


    /**
     * Writes a player's sight of the tiles into a field of one cell per tile: {@link #VISIBLE_VALUE} for a tile whose center the player sees,
     * {@link #EXPLORED_VALUE} for an explored tile out of sight and {@link #UNEXPLORED_VALUE} otherwise.
     *
     * @param view   the game view
     * @param player the player whose sight is written
     * @param field  the field, one cell per tile of the view's terrain
     * @param fading whether the cells fade to their values ({@link CellFieldTexture#setTarget}) instead of taking them at once
     * @throws IllegalArgumentException if the field does not have one cell per tile
     */
    public static void writeSight(@NotNull GameView view, @NotNull Player player, @NotNull CellFieldTexture field, boolean fading) {
        GridTopology tiles = view.getTerrain().getTileGrid();

        if (field.getColumnCount() != tiles.getColumnCount() || field.getRowCount() != tiles.getRowCount()) {
            throw Exceptions.newIllegalArgumentException("A field of {0} by {1} cells does not cover {2} by {3} tiles", field.getColumnCount(),
                                                         field.getRowCount(), tiles.getColumnCount(), tiles.getRowCount());
        }

        for (int tileY = 0; tileY < tiles.getRowCount(); tileY++) {
            for (int tileX = 0; tileX < tiles.getColumnCount(); tileX++) {
                int x = tiles.getCenterX(tileX, tileY);
                int y = tiles.getCenterY(tileX, tileY);
                float value = view.isVisible(player, x, y) ? VISIBLE_VALUE : view.isExplored(player, x, y) ? EXPLORED_VALUE : UNEXPLORED_VALUE;

                if (fading) {
                    field.setTarget(tileX, tileY, value);
                } else {
                    field.setValue(tileX, tileY, value);
                }
            }
        }
    }

    /**
     * Creates a {@link CellFieldTexture.TexelPainter} instance of the fog's colours for the values of {@link #writeSight}: transparent at
     * {@link #VISIBLE_VALUE}, the fog colour at {@link #EXPLORED_VALUE} and the unexplored colour at {@link #UNEXPLORED_VALUE}, mixed between.
     *
     * @param fogColor        the colour of explored tiles out of sight, packed {@code 0xRRGGBBAA}
     * @param unexploredColor the colour of unexplored tiles, packed {@code 0xRRGGBBAA}
     * @return the created {@link CellFieldTexture.TexelPainter} instance, whose texels are packed {@code 0xAARRGGBB}
     */
    public static @NotNull CellFieldTexture.TexelPainter createPainter(int fogColor, int unexploredColor) {
        return CellFieldTexture.TexelPainter.gradient(fogColor & ~ALPHA_MASK, fogColor, unexploredColor);
    }


    private final @NotNull Canvas canvas;
    private final @NotNull GameView view;

    private final int unexploredColor;
    private final int fogColor;

    private int texelsPerCell;
    private int smoothingPasses;
    private long fadeMilliseconds;
    private @NotNull TextureSampling sampling;

    private @Nullable CellFieldTexture field;
    private @Nullable Player sampledPlayer;
    private boolean sampled;
    private boolean jumped;

    private final @NotNull Affine2 cellTransform;
    private final @NotNull Affine2 screenTransform;

    /**
     * Creates a {@link FogLayer} instance with the default colours.
     *
     * @param canvas the canvas the layer draws on
     * @param view   the game view
     */
    public FogLayer(@NotNull Canvas canvas, @NotNull GameView view) {
        this(canvas, view, DEFAULT_UNEXPLORED_COLOR, DEFAULT_FOG_COLOR);
    }

    /**
     * Creates a {@link FogLayer} instance.
     *
     * @param canvas          the canvas the layer draws on
     * @param view            the game view
     * @param unexploredColor the colour of unexplored tiles, packed {@code 0xRRGGBBAA}
     * @param fogColor        the colour of explored tiles out of sight, packed {@code 0xRRGGBBAA}
     */
    public FogLayer(@NotNull Canvas canvas, @NotNull GameView view, int unexploredColor, int fogColor) {
        this.canvas = canvas;
        this.view   = view;

        this.unexploredColor = unexploredColor;
        this.fogColor        = fogColor;

        this.texelsPerCell    = 1;
        this.smoothingPasses  = 0;
        this.fadeMilliseconds = 0;
        this.sampling         = TextureSampling.NEAREST;

        this.field         = null;
        this.sampledPlayer = null;
        this.sampled       = false;
        this.jumped        = false;

        this.cellTransform   = new Affine2();
        this.screenTransform = new Affine2();
    }

    /**
     * @return the number of texels along a tile, {@code 1} by default
     */
    public int getTexelsPerCell() {
        return this.texelsPerCell;
    }

    /**
     * Sets the number of texels along a tile; a drawn fog is created again at the next drawing.
     *
     * @param texelsPerCell the number of texels, positive
     * @throws IllegalArgumentException if the number is not positive
     */
    public void setTexelsPerCell(int texelsPerCell) {
        if (texelsPerCell <= 0) {
            throw Exceptions.newIllegalArgumentException("Invalid texel count per cell: {0}", texelsPerCell);
        }

        if (texelsPerCell == this.texelsPerCell) {
            return;
        }

        this.texelsPerCell = texelsPerCell;

        this.closeField();
    }

    /**
     * @return the number of smoothing passes over the tiles' shades, {@code 0} by default
     */
    public int getSmoothingPasses() {
        return this.smoothingPasses;
    }

    /**
     * Sets the number of smoothing passes over the tiles' shades ({@link CellFieldTexture#setSmoothingPasses}).
     *
     * @param smoothingPasses the number of passes, not negative
     * @throws IllegalArgumentException if the number is negative
     */
    public void setSmoothingPasses(int smoothingPasses) {
        if (smoothingPasses < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid smoothing pass count: {0}", smoothingPasses);
        }

        this.smoothingPasses = smoothingPasses;

        if (this.field != null) {
            this.field.setSmoothingPasses(smoothingPasses);
        }
    }

    /**
     * @return the time a tile's shade takes to move from in sight to unexplored in milliseconds, {@code 0} by default
     */
    public long getFadeMilliseconds() {
        return this.fadeMilliseconds;
    }

    /**
     * Sets the time a tile's shade takes to move from in sight to unexplored ({@link CellFieldTexture#setFadeMilliseconds}).
     *
     * @param fadeMilliseconds the time in milliseconds, {@code 0} to change at once
     * @throws IllegalArgumentException if the time is negative
     */
    public void setFadeMilliseconds(long fadeMilliseconds) {
        if (fadeMilliseconds < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid fade time: {0}", fadeMilliseconds);
        }

        this.fadeMilliseconds = fadeMilliseconds;

        if (this.field != null) {
            this.field.setFadeMilliseconds(fadeMilliseconds);
        }
    }

    /**
     * @return the sampling of the fog's texture, {@link TextureSampling#NEAREST} by default
     */
    public @NotNull TextureSampling getSampling() {
        return this.sampling;
    }

    /**
     * Sets the sampling of the fog's texture: {@link TextureSampling#LINEAR} blends the shades between the texel centers.
     *
     * @param sampling the sampling
     */
    public void setSampling(@NotNull TextureSampling sampling) {
        this.sampling = sampling;

        if (this.field != null) {
            this.field.setSampling(sampling);
        }
    }


    /**
     * Updates the layer's timed visuals before the frame draws: moves the fading shades on by the frame's milliseconds. After a jump of the
     * game's time the next drawing shows the fog at once.
     *
     * @param time the time of the frame, filled again for the next frame
     */
    @Override
    public void update(@NotNull FrameTime time) {
        this.jumped = this.jumped || time.hasJumped();

        if (this.field != null) {
            this.field.update(time.getMilliseconds());
        }
    }

    /**
     * Draws the layer for a frame: takes the viewed player's sight of the tiles and draws the fog over the map. Without a viewed player the
     * layer draws nothing, and the next viewed player's sight is shown at once.
     *
     * @param viewport the frame's viewport
     */
    @Override
    public void draw(@NotNull ViewTransform viewport) {
        Player player = this.view.findViewedPlayer();

        if (player == null) {
            this.sampled = false;

            return;
        }

        GridTopology tiles = this.view.getTerrain().getTileGrid();
        CellFieldTexture shown = this.field;

        if (shown == null || shown.getColumnCount() != tiles.getColumnCount() || shown.getRowCount() != tiles.getRowCount()) {
            shown = this.createField(tiles);
        }

        writeSight(this.view, player, shown, this.sampled && player == this.sampledPlayer && !this.jumped);

        this.sampledPlayer = player;
        this.sampled       = true;
        this.jumped        = false;

        float width = tiles.getWorldWidth();
        float height = tiles.getWorldHeight();
        float originX = viewport.worldToScreenX(0, 0);
        float originY = viewport.worldToScreenY(0, 0);

        VisibleCellRange.writeCellTransform(tiles, this.cellTransform);

        this.screenTransform.set((viewport.worldToScreenX(width, 0) - originX) / width, (viewport.worldToScreenX(0, height) - originX) / height,
                                 originX, (viewport.worldToScreenY(width, 0) - originY) / width,
                                 (viewport.worldToScreenY(0, height) - originY) / height, originY)
                            .concatenate(this.cellTransform);

        shown.draw(this.screenTransform);
    }

    private @NotNull CellFieldTexture createField(@NotNull GridTopology tiles) {
        this.closeField();

        CellFieldTexture created = new CellFieldTexture(this.canvas, tiles.getColumnCount(), tiles.getRowCount(), this.texelsPerCell,
                                                        createPainter(this.fogColor, this.unexploredColor));

        created.setSmoothingPasses(this.smoothingPasses);
        created.setFadeMilliseconds(this.fadeMilliseconds);
        created.setSampling(this.sampling);

        this.field = created;

        return created;
    }

    private void closeField() {
        CellFieldTexture closed = this.field;

        this.field   = null;
        this.sampled = false;

        if (closed != null) {
            closed.close();
        }
    }


    /**
     * Disposes resources: releases the fog's texture. A later drawing creates it again.
     */
    @Override
    public void close() {
        this.closeField();
    }
}
