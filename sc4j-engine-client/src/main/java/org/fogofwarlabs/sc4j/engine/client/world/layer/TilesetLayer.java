package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.display.DetailSet;
import org.fogofwarlabs.sc4j.engine.client.projection.WorldProjection;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.QuadrilateralUtils;
import org.fogofwarlabs.sc4j.engine.client.render.Texture;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelFormat;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelLayer;
import org.fogofwarlabs.sc4j.engine.resource.graphics.TileGraphics;
import org.fogofwarlabs.sc4j.engine.resource.graphics.TilesetLegend;
import org.fogofwarlabs.sc4j.engine.terrain.GameTerrain;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainLayerKey;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Draws the terrain of a game with the pictures of a tileset: the engine default terrain {@link WorldLayer} of a mod with tile pictures. Every
 * tile the viewport may show draws the picture its tile code selects ({@link TilesetLegend#selectTile}) into the box of the tile's screen
 * outline through the projection, so square pictures fit the top-down projection and diamond pictures
 * ({@link org.fogofwarlabs.sc4j.engine.resource.graphics.TileShape#DIAMOND}) the isometric one; the transparent corners of a diamond picture show the
 * neighbouring tiles drawn before it. Tiles draw row by row, top row first. A code the legend does not know leaves its tile undrawn.
 * <p>
 * The tile code of a tile is its value in the tile layer of the game's terrain ({@link TerrainLayerKey#TILE}, {@link GameView#getTerrain()}),
 * read through a {@link TerrainTileCache}: the picture of a tile is selected when the tile first shows and again after the terrain changed its
 * tile, so a tile the game changes shows its new picture at the next frame. The layer hears the terrain from its first draw until it is closed.
 * <p>
 * The tile pictures may have detail pictures ({@link DetailSet}) with the same tiles at a multiple of the tile size; a tile is drawn from the
 * detail of the canvas's pixel scale times the canvas units per tile pixel of its box. The pictures are uploaded to the canvas one by one when
 * a tile first shows them, and released by {@link #close}.
 */
public final class TilesetLayer implements WorldLayer, AutoCloseable {
    /**
     * The picture of a tile whose code the legend does not know, which stays undrawn.
     */
    public static final int NO_TILE = -1;

    private static final int OPAQUE_WHITE = 0xFFFFFFFF;

    /**
     * Selects the picture of a tile: the tile layer's value is the tile code.
     */
    private static int selectTile(@NotNull TilesetLegend legend, @NotNull GameTerrain terrain, int column, int row) {
        char code = (char) terrain.get(TerrainLayerKey.TILE, column, row);

        return legend.hasCode(code) ? legend.selectTile(code, column, row) : NO_TILE;
    }


    private final @NotNull Canvas canvas;
    private final @NotNull DetailSet<TileGraphics> graphics;

    private final @NotNull TerrainTileCache tiles;

    private final @NotNull VisibleCellRange cells;
    private final float @NotNull [] corners;

    /**
     * The uploaded tile pictures: row {@code 0} the tileset's own, row {@code n} those of detail {@code n - 1}.
     */
    private final @Nullable Texture @NotNull [] @NotNull [] textures;

    /**
     * Creates a {@link TilesetLayer} instance of the terrain of the view's game; it hears the terrain and uploads nothing until it draws.
     *
     * @param canvas   the canvas the layer draws on
     * @param view     the game view
     * @param graphics the tile pictures, RGBA, with their detail pictures
     * @param legend   the pictures of each tile code
     * @throws IllegalArgumentException if the pictures are not RGBA
     */
    public TilesetLayer(@NotNull Canvas canvas, @NotNull GameView view, @NotNull DetailSet<TileGraphics> graphics, @NotNull TilesetLegend legend) {
        PixelFormat format = graphics.getResource().getPixels().getFormat();

        if (format != PixelFormat.RGBA_8888) {
            throw Exceptions.newIllegalArgumentException("A tileset layer draws RGBA tile pictures, not {0}", format);
        }

        this.canvas   = canvas;
        this.graphics = graphics;

        this.tiles = new TerrainTileCache(view.getTerrain(), List.of(TerrainLayerKey.TILE),
                                          (terrain, column, row) -> selectTile(legend, terrain, column, row));

        this.cells   = new VisibleCellRange();
        this.corners = new float[WorldProjection.OUTLINE_LENGTH];

        this.textures = new Texture[graphics.getDetailCount() + 1][graphics.getResource().getTileCount()];
    }

    /**
     * Returns the picture the layer draws a tile with, selected from the tile layer at the first call and after a change of the tile.
     *
     * @param column the column of the tile
     * @param row    the row of the tile
     * @return the index of the picture in the tile pictures, or {@link #NO_TILE} if the legend does not know the tile's code
     * @throws IndexOutOfBoundsException if the tile is outside the terrain
     */
    int getTile(int column, int row) {
        return this.tiles.get(column, row);
    }

    /**
     * Draws the layer for a frame: the picture of every tile the viewport may show.
     *
     * @param viewport the frame's viewport
     */
    @Override
    public void draw(@NotNull ViewTransform viewport) {
        GridTopology grid = this.tiles.getTerrain().getTileGrid();
        float pixelScale = this.canvas.getPixelScale();
        int tileWidth = this.graphics.getResource().getTileWidth();

        this.cells.update(viewport, grid);

        for (int row = this.cells.getFirstRow(); row <= this.cells.getLastRow(); row++) {
            for (int column = this.cells.getFirstColumn(); column <= this.cells.getLastColumn(); column++) {
                int tile = this.tiles.get(column, row);

                if (tile == NO_TILE) {
                    continue;
                }

                this.cells.outlineCell(viewport, grid, column, row, this.corners);

                float width = QuadrilateralUtils.getWidth(this.corners);
                int detail = this.graphics.findDetail(pixelScale * width / tileWidth);

                this.canvas.drawTexture(this.getTexture(detail, tile),
                                        QuadrilateralUtils.getLeft(this.corners), QuadrilateralUtils.getTop(this.corners),
                                        width, QuadrilateralUtils.getHeight(this.corners), OPAQUE_WHITE);
            }
        }
    }

    /**
     * Returns the texture of a tile picture, uploading it at the first call.
     *
     * @param detail the index of the detail the picture comes from, or {@code -1} for the tileset's own pictures
     * @param tile   the tile index
     * @return the texture
     */
    private @NotNull Texture getTexture(int detail, int tile) {
        Texture[] detailTextures = this.textures[detail + 1];
        Texture texture = detailTextures[tile];

        if (texture == null) {
            TileGraphics drawn = detail < 0 ? this.graphics.getResource() : this.graphics.getDetail(detail);
            PixelLayer pixels = drawn.getPixels();
            int offset = drawn.getTileOffset(tile);
            int[] colors = new int[drawn.getTileWidth() * drawn.getTileHeight()];

            for (int index = 0; index < colors.length; index++) {
                colors[index] = pixels.getValue(offset + index);
            }

            texture              = this.canvas.uploadTexture(drawn.getTileWidth(), drawn.getTileHeight(), colors);
            detailTextures[tile] = texture;
        }

        return texture;
    }

    /**
     * Disposes resources: stops hearing the terrain and releases the uploaded tile pictures.
     */
    @Override
    public void close() {
        this.tiles.close();

        for (Texture[] detailTextures : this.textures) {
            for (int tile = 0; tile < detailTextures.length; tile++) {
                Texture texture = detailTextures[tile];

                detailTextures[tile] = null;

                if (texture != null) {
                    texture.close();
                }
            }
        }
    }
}
