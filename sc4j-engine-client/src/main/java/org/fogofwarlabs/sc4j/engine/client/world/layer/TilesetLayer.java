package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.display.DetailSet;
import org.fogofwarlabs.sc4j.engine.client.projection.IsometricProjection;
import org.fogofwarlabs.sc4j.engine.client.projection.WorldProjection;
import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.fogofwarlabs.sc4j.engine.client.render.residency.ResidencyPool;
import org.fogofwarlabs.sc4j.engine.client.render.residency.ResidentResource;
import org.fogofwarlabs.sc4j.engine.client.render.upload.TileArrayPreparation;
import org.fogofwarlabs.sc4j.engine.client.render.upload.TileTextures;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.map.format.json.JsonMapLoader;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.map.grid.IsometricGridTopology;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelFormat;
import org.fogofwarlabs.sc4j.engine.resource.graphics.TileGraphics;
import org.fogofwarlabs.sc4j.engine.resource.graphics.TileShape;
import org.fogofwarlabs.sc4j.engine.terrain.BoundaryTileSelector;
import org.fogofwarlabs.sc4j.engine.terrain.GameTerrain;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainLayerKey;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Engine default terrain {@link WorldLayer} with tile pictures: draws the final tile of every cell, the tile the map or the game placed there,
 * into the cell's screen outline, row by row, top row first. The final tile is the cell's value in a tile layer of the terrain, the
 * index of its picture in the tile pictures; a value past the last picture leaves the cell undrawn. The layer selects no picture: the variant
 * and the boundary tile of a cell are part of its final tile ({@link BoundaryTileSelector}).
 * <p>
 * A game on the engine map format draws {@link TerrainLayerKey#FINAL_TILE}, which the terrain has where the map stores final tiles
 * ({@link JsonMapLoader}); the format fills {@link TerrainLayerKey#TILE} with the tile codes of its legend. A game with its own map format
 * passes the layer its map reader writes the final tiles into.
 * <p>
 * A picture is drawn into the box of the outline where the cells show as rectangles, and where it is a {@link TileShape#DIAMOND} picture
 * ({@link TileGraphics#getShape}): the box of a diamond is the rectangle whose edge middles are its corners. Where the cells show as diamonds,
 * such as diamond cells ({@link IsometricGridTopology}) or square cells in an isometric projection ({@link IsometricProjection}), a
 * {@link TileShape#SQUARE} picture is transformed to fill the outline ({@link Canvas#transform}): its top-left corner lies on the cell's first
 * corner, its other corners follow in the cell's clockwise order ({@link VisibleCellRange#outlineCell}).
 * <p>
 * The final tiles are cached ({@link TerrainTileCache}) and read again after the terrain changed them. The layer listens to the terrain from its
 * first draw until it is closed.
 * <p>
 * A tile is drawn from the detail picture ({@link DetailSet}) of the canvas's pixel scale times the canvas units per tile pixel, as a layer of
 * the detail's texture arrays ({@link TileArrayPreparation}, {@link Canvas#drawTextureLayer}). The arrays of a detail are tracked in a residency
 * pool and uploaded when a tile first shows the detail; a tile whose detail is not resident yet stays undrawn. {@link #close} closes the pool
 * entries.
 */
public final class TilesetLayer implements WorldLayer, AutoCloseable {
    /**
     * The picture of a cell whose final tile names no picture, which stays undrawn.
     */
    public static final int NO_TILE = -1;

    private static final int OPAQUE_WHITE = 0xFFFFFFFF;

    /**
     * The indices of the x of the outline's corners on a picture's top-left, top-right and bottom-left corners, each followed by the y.
     */
    private static final int TOP_LEFT = 0;
    private static final int TOP_RIGHT = 2;
    private static final int BOTTOM_LEFT = 6;

    /**
     * Finds the picture of a cell: its final tile if the tile pictures have it.
     */
    private static int findTile(@NotNull GameTerrain terrain, @NotNull TerrainLayerKey tiles, int tileCount, int column, int row) {
        int tile = terrain.get(tiles, column, row);

        return tile < tileCount ? tile : NO_TILE;
    }

    /**
     * Returns the length of the outline's edge under the top edge of a picture.
     */
    private static float getEdgeLength(float @NotNull [] corners) {
        float width = corners[TOP_RIGHT] - corners[TOP_LEFT];
        float height = corners[TOP_RIGHT + 1] - corners[TOP_LEFT + 1];

        return (float) Math.sqrt(width * width + height * height);
    }


    private final @NotNull Canvas canvas;
    private final @NotNull DetailSet<TileGraphics> graphics;

    private final @NotNull TerrainTileCache tiles;

    private final @NotNull VisibleCellRange cells;
    private final float @NotNull [] corners;
    private final @NotNull Affine2 pictureTransform;

    /**
     * The pool entries of the tile arrays: index {@code 0} the tileset's own, index {@code n} those of detail {@code n - 1}.
     */
    private final @NotNull List<@NotNull ResidentResource<TileTextures>> arrays;

    /**
     * Creates a {@link TilesetLayer} instance for the terrain of the view's game that samples the pictures with {@link TextureSampling#PICTURE};
     * it uploads nothing until it draws.
     *
     * @param canvas   the canvas the layer draws on
     * @param view     the game view
     * @param graphics the tile pictures, RGBA, with their detail pictures
     * @param tiles    the layer of the final tiles, such as {@link TerrainLayerKey#FINAL_TILE}, a layer over the tiles of the view's terrain
     * @param pool     the pool the tile arrays are tracked in, of the canvas's device
     * @throws IllegalArgumentException if the pictures are not RGBA or the terrain has no tile layer of the key
     */
    public TilesetLayer(@NotNull Canvas canvas, @NotNull GameView view, @NotNull DetailSet<TileGraphics> graphics, @NotNull TerrainLayerKey tiles,
                        @NotNull ResidencyPool pool) {
        this(canvas, view, graphics, tiles, pool, TextureSampling.PICTURE);
    }

    /**
     * Creates a {@link TilesetLayer} instance for the terrain of the view's game; it uploads nothing until it draws.
     *
     * @param canvas   the canvas the layer draws on
     * @param view     the game view
     * @param graphics the tile pictures, RGBA, with their detail pictures
     * @param tiles    the layer of the final tiles, such as {@link TerrainLayerKey#FINAL_TILE}, a layer over the tiles of the view's terrain
     * @param pool     the pool the tile arrays are tracked in, of the canvas's device
     * @param sampling the sampling of the tile arrays, for example {@link TextureSampling#LINEAR} for painted pictures that stay smooth enlarged
     * @throws IllegalArgumentException if the pictures are not RGBA or the terrain has no tile layer of the key
     */
    public TilesetLayer(@NotNull Canvas canvas, @NotNull GameView view, @NotNull DetailSet<TileGraphics> graphics, @NotNull TerrainLayerKey tiles,
                        @NotNull ResidencyPool pool, @NotNull TextureSampling sampling) {
        PixelFormat format = graphics.getResource().getPixels().getPixelFormat();
        int tileCount = graphics.getResource().getTileCount();

        if (format != PixelFormat.RGBA_8888) {
            throw Exceptions.newIllegalArgumentException("A tileset layer draws RGBA tile pictures, not {0}", format);
        }

        if (tiles.getGrid() != TerrainLayerKey.Grid.TILES || view.getTerrain().findLayer(tiles) == null) {
            throw Exceptions.newIllegalArgumentException("The terrain has no tile layer {0}.", tiles);
        }

        this.canvas   = canvas;
        this.graphics = graphics;

        this.tiles = new TerrainTileCache(view.getTerrain(), List.of(tiles),
                                          (terrain, column, row) -> findTile(terrain, tiles, tileCount, column, row));

        this.cells            = new VisibleCellRange();
        this.corners          = new float[WorldProjection.OUTLINE_LENGTH];
        this.pictureTransform = new Affine2();

        this.arrays = new ArrayList<>(graphics.getDetailCount() + 1);

        for (int index = 0; index <= graphics.getDetailCount(); index++) {
            TileGraphics drawn = index == 0 ? graphics.getResource() : graphics.getDetail(index - 1);

            this.arrays.add(pool.track(() -> new TileArrayPreparation(drawn, sampling)));
        }
    }

    /**
     * Returns the picture the layer draws a tile with.
     *
     * @param column the column of the tile
     * @param row    the row of the tile
     * @return the index of the picture in the tile pictures, or {@link #NO_TILE} if the tile pictures do not have the cell's final tile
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
        float pixelScale = this.canvas.getPixelScaleX();
        int tileWidth = this.graphics.getResource().getTileWidth();
        boolean square = this.graphics.getResource().getShape() == TileShape.SQUARE;
        boolean acquired = false;
        int acquiredDetail = 0;
        TileTextures textures = null;

        this.cells.update(viewport, grid);

        for (int row = this.cells.getFirstRow(); row <= this.cells.getLastRow(); row++) {
            for (int column = this.cells.getFirstColumn(); column <= this.cells.getLastColumn(); column++) {
                int tile = this.tiles.get(column, row);

                if (tile == NO_TILE) {
                    continue;
                }

                this.cells.outlineCell(viewport, grid, column, row, this.corners);

                boolean transformed = square && !QuadrilateralUtils.isRectangle(this.corners);
                float width = transformed ? getEdgeLength(this.corners) : QuadrilateralUtils.getWidth(this.corners);
                int detail = this.graphics.findDetail(pixelScale * width / tileWidth);

                if (!acquired || detail != acquiredDetail) {
                    textures       = this.arrays.get(detail + 1).acquire();
                    acquired       = true;
                    acquiredDetail = detail;
                }

                if (textures == null) {
                    continue;
                }

                if (transformed) {
                    this.drawTransformed(textures.getTileArray(tile), textures.getTileLayer(tile));

                    continue;
                }

                this.canvas.drawTextureLayer(textures.getTileArray(tile), textures.getTileLayer(tile),
                                             QuadrilateralUtils.getLeft(this.corners), QuadrilateralUtils.getTop(this.corners),
                                             width, QuadrilateralUtils.getHeight(this.corners), OPAQUE_WHITE);
            }
        }
    }

    /**
     * Draws a picture at its own size, transformed to fill the parallelogram of the outline.
     */
    private void drawTransformed(@NotNull TextureArray array, int layer) {
        float width = this.graphics.getResource().getTileWidth();
        float height = this.graphics.getResource().getTileHeight();
        float left = this.corners[TOP_LEFT];
        float top = this.corners[TOP_LEFT + 1];

        this.pictureTransform.set((this.corners[TOP_RIGHT] - left) / width, (this.corners[BOTTOM_LEFT] - left) / height, left,
                                  (this.corners[TOP_RIGHT + 1] - top) / width, (this.corners[BOTTOM_LEFT + 1] - top) / height, top);

        CanvasState state = this.canvas.save();

        try {
            this.canvas.transform(this.pictureTransform);
            this.canvas.drawTextureLayer(array, layer, 0, 0, width, height, OPAQUE_WHITE);
        } finally {
            state.close();
        }
    }

    /**
     * Disposes resources: stops listening to the terrain and closes the pool entries of the tile arrays.
     */
    @Override
    public void close() {
        this.tiles.close();

        for (ResidentResource<TileTextures> entry : this.arrays) {
            IgnoreException.execute(
                    entry::close
            );
        }
    }
}
