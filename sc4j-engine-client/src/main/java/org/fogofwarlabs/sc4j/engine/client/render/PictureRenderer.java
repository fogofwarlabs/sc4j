package org.fogofwarlabs.sc4j.engine.client.render;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.client.display.DetailSet;
import org.fogofwarlabs.sc4j.engine.client.display.DetailUtils;
import org.fogofwarlabs.sc4j.engine.client.render.material.SpriteMaterial;
import org.fogofwarlabs.sc4j.engine.client.render.material.StandardMaterials;
import org.fogofwarlabs.sc4j.engine.client.render.material.TeamColorRule;
import org.fogofwarlabs.sc4j.engine.client.render.residency.MissAction;
import org.fogofwarlabs.sc4j.engine.client.render.residency.ResidencyPool;
import org.fogofwarlabs.sc4j.engine.client.render.residency.ResidentResource;
import org.fogofwarlabs.sc4j.engine.client.render.residency.ResidentSheet;
import org.fogofwarlabs.sc4j.engine.client.render.sprite.SpriteDraw;
import org.fogofwarlabs.sc4j.engine.client.render.upload.PicturePreparation;
import org.fogofwarlabs.sc4j.engine.client.render.upload.SheetTextureOptions;
import org.fogofwarlabs.sc4j.engine.client.render.upload.SheetTextures;
import org.fogofwarlabs.sc4j.engine.client.render.upload.UploadedTexture;
import org.fogofwarlabs.sc4j.engine.resource.ResourceKey;
import org.fogofwarlabs.sc4j.engine.resource.ResourceNotFoundException;
import org.fogofwarlabs.sc4j.engine.resource.ResourceProvider;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Picture;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteFrame;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteLayout;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Loads the {@link Picture}s of a resource provider once and draws them on one {@link Canvas}: scaled ({@link PictureScaling}), sliced by their
 * borders ({@link SliceFill}) or tiled, each piece as a source region of the picture's sheet ({@link Canvas#drawSprite}). A picture with a team
 * colour mask is drawn in a team colour with {@link StandardMaterials#teamColor} of {@link TeamColorRule#LERP}; a picture without mask ignores
 * the team colour. On a canvas that does not draw that material, a masked picture is drawn as its texture composed in the team colour
 * ({@link #getTexture}). The pictures' textures are tracked in a residency pool, uploaded at their first drawing and released at
 * {@link #close()}.
 * <p>
 * A picture may have detail pictures at whole multiples of its size, named {@code <key>-2x}, {@code <key>-3x} and {@code <key>-4x}
 * ({@link DetailUtils#loadPictures}). A picture is laid out at its own size and drawn from the smallest detail whose multiple is at least the
 * framebuffer pixels per picture pixel ({@link Canvas#getPixelScaleX} times the canvas units per picture pixel), or else from the largest one;
 * a picture without details is scaled.
 */
public final class PictureRenderer implements AutoCloseable {
    /**
     * The team colour a picture is drawn in when it shows no player: its mask, if any, mixes in black.
     */
    public static final int NO_TEAM_COLOR = 0;
    /**
     * The colour that draws a picture as it is.
     */
    public static final int OPAQUE_WHITE = 0xFFFFFFFF;

    private static final float HALF_DIVISOR = 2;

    private static final int TEAM_COLOR_SHIFT = 8;
    private static final int OPAQUE_ALPHA = 0xFF;
    private static final int RGB_MASK = 0xFFFFFF;
    private static final int PICTURE_FRAME = 0;

    private static final @NotNull SpriteMaterial TEAM_COLOR_MATERIAL = StandardMaterials.teamColor(TeamColorRule.LERP);

    private static int toTeamColor(int teamColor) {
        return teamColor << TEAM_COLOR_SHIFT | OPAQUE_ALPHA;
    }


    private final @NotNull Canvas canvas;
    private final @NotNull ResourceProvider resources;
    private final @NotNull ResidencyPool pool;
    private final @NotNull SheetTextureOptions options;

    private final @NotNull Map<@NotNull ResourceKey, @NotNull DetailSet<Picture>> pictures;
    private final @NotNull Map<@NotNull Picture, @NotNull DetailSet<Picture>> details;
    private final @NotNull Map<@NotNull Picture, @NotNull ResidentSheet> sheets;
    private final @NotNull Map<@NotNull Picture, @NotNull Map<@NotNull Integer, @NotNull ResidentResource<UploadedTexture>>> composed;

    private final @NotNull SpriteDraw draw;

    /**
     * Creates a {@link PictureRenderer} instance; it loads and uploads nothing until a picture is asked for.
     *
     * @param canvas    the canvas the pictures are drawn on
     * @param resources the provider the pictures are loaded from
     * @param pool      the pool the pictures' textures are tracked in, of the canvas's device
     * @param sampling  how the pictures' textures are sampled, {@link TextureSampling#LINEAR} for the look of the engine
     */
    public PictureRenderer(@NotNull Canvas canvas, @NotNull ResourceProvider resources,
                           @NotNull ResidencyPool pool, @NotNull TextureSampling sampling) {
        this.canvas    = canvas;
        this.resources = resources;
        this.pool      = pool;
        this.options   = SheetTextureOptions.of(sampling);

        this.pictures = new HashMap<>();
        this.details  = new IdentityHashMap<>();
        this.sheets   = new IdentityHashMap<>();
        this.composed = new IdentityHashMap<>();

        this.draw = new SpriteDraw();
    }

    /**
     * @return the canvas the pictures are drawn on
     */
    public @NotNull Canvas getCanvas() {
        return this.canvas;
    }

    /**
     * @return the pool the pictures' textures are tracked in
     */
    public @NotNull ResidencyPool getPool() {
        return this.pool;
    }

    /**
     * @return how the pictures' textures are sampled
     */
    public @NotNull TextureSampling getSampling() {
        return this.options.getSampling();
    }

    /**
     * Returns a picture of the provider, loading it and its detail pictures at the first call.
     *
     * @param key the key of the picture
     * @return the picture
     * @throws ResourceNotFoundException if the provider has no picture under the key
     * @throws IOException               if the picture or a detail picture cannot be read
     * @throws IllegalArgumentException  if a detail picture does not place its size, anchor or borders at its multiple of the picture's
     */
    public @NotNull Picture getPicture(@NotNull ResourceKey key) throws IOException {
        return this.getDetails(key).getResource();
    }

    /**
     * Returns a picture of the provider with its detail pictures, loading them at the first call; every call for a key returns the same set.
     *
     * @param key the key of the picture
     * @return the picture with its details
     * @throws ResourceNotFoundException if the provider has no picture under the key
     * @throws IOException               if the picture or a detail picture cannot be read
     * @throws IllegalArgumentException  if a detail picture does not place its size, anchor or borders at its multiple of the picture's
     */
    public @NotNull DetailSet<Picture> getDetails(@NotNull ResourceKey key) throws IOException {
        DetailSet<Picture> pictureDetails = this.pictures.get(key);

        if (pictureDetails == null) {
            pictureDetails = DetailUtils.loadPictures(this.resources, key);
            this.pictures.put(key, pictureDetails);
            this.details.put(pictureDetails.getResource(), pictureDetails);
        }

        return pictureDetails;
    }

    /**
     * Finds a picture of the provider, loading it at the first call.
     *
     * @param key the key of the picture
     * @return the picture, or {@code null} if the provider has no picture under the key
     * @throws IOException if the picture exists but cannot be read
     */
    public @Nullable Picture findPicture(@NotNull ResourceKey key) throws IOException {
        try {
            return this.getPicture(key);
        } catch (ResourceNotFoundException exception) {
            return null;
        }
    }

    /**
     * Returns the multiple of the detail picture a picture is drawn from at a scale on the canvas of this renderer.
     *
     * @param picture the picture
     * @param scale   the canvas units per picture pixel of the drawing, {@code 1} at the picture's own size
     * @return {@code 1} for the picture itself or a picture this renderer did not load, else the multiple of the picked detail picture
     */
    public int findDrawnMultiple(@NotNull Picture picture, float scale) {
        DetailSet<Picture> pictureDetails = this.details.get(picture);

        return pictureDetails != null ? pictureDetails.findMultiple(this.canvas.getPixelScaleX() * scale) : 1;
    }

    private @NotNull Picture findDrawnPicture(@NotNull Picture picture, float scale) {
        DetailSet<Picture> pictureDetails = this.details.get(picture);

        return pictureDetails != null ? pictureDetails.find(this.canvas.getPixelScaleX() * scale) : picture;
    }

    /**
     * Returns the texture of a picture in a team colour ({@link PicturePreparation}), tracked in the pool and uploaded at the first call; it stays
     * the same texture while it is resident.
     *
     * @param picture   the picture
     * @param teamColor the team colour, packed {@code 0xRRGGBB}; ignored for a picture without team colour mask
     * @return the texture, owned by the pool
     * @throws UncheckedIOException  if the picture cannot be read
     * @throws IllegalStateException if the pool is closed
     */
    public @NotNull Texture getTexture(@NotNull Picture picture, int teamColor) {
        int color = picture.findTeamMask() != null ? teamColor & RGB_MASK : NO_TEAM_COLOR;
        Map<Integer, ResidentResource<UploadedTexture>> byColor = this.composed.computeIfAbsent(picture, key -> new HashMap<>());
        ResidentResource<UploadedTexture> entry = byColor.get(color);

        if (entry == null) {
            entry = this.pool.track(() -> new PicturePreparation(picture, toTeamColor(color), this.options.getSampling()));
            byColor.put(color, entry);
        }

        UploadedTexture texture = entry.acquire(MissAction.WAIT);

        if (texture == null) {
            IOException failure = this.pool.findFailure(entry);

            throw failure != null ? Exceptions.newUncheckedIOException(failure)
                                  : Exceptions.newIllegalStateException("The picture texture is not resident.");
        }

        return texture.getTexture();
    }


    /**
     * Draws a picture scaled into a rectangle, from the detail picture of the drawn size.
     *
     * @param canvas    the canvas of this renderer, between its begin and end
     * @param picture   the picture
     * @param x         the left coordinate of the rectangle
     * @param y         the top coordinate of the rectangle
     * @param width     the width of the rectangle
     * @param height    the height of the rectangle
     * @param scaling   how the picture is scaled into the rectangle
     * @param teamColor the team colour, packed {@code 0xRRGGBB}, or {@link #NO_TEAM_COLOR}
     * @param color     the packed {@code 0xRRGGBBAA} colour multiplied with the picture, {@link #OPAQUE_WHITE} for none
     * @throws IllegalArgumentException if the canvas is not the canvas of this renderer
     */
    public void draw(@NotNull Canvas canvas, @NotNull Picture picture,
                     float x, float y, float width, float height,
                     @NotNull PictureScaling scaling, int teamColor, int color) {
        this.checkCanvas(canvas);

        float scaleX = width / picture.getWidth();
        float scaleY = height / picture.getHeight();
        float scale = scaling == PictureScaling.FIT ? Math.min(scaleX, scaleY) : Math.max(scaleX, scaleY);
        Picture drawn = this.findDrawnPicture(picture, scale);

        switch (scaling) {
            case STRETCH -> this.drawPart(drawn, teamColor, x, y, width, height, 0, 0, 1, 1, color);
            case FIT -> {
                float drawnWidth = picture.getWidth() * scale;
                float drawnHeight = picture.getHeight() * scale;

                this.drawPart(drawn, teamColor, x + (width - drawnWidth) / HALF_DIVISOR, y + (height - drawnHeight) / HALF_DIVISOR,
                              drawnWidth, drawnHeight, 0, 0, 1, 1, color);
            }
            case FILL -> {
                float shownWidth = width / scale / picture.getWidth();
                float shownHeight = height / scale / picture.getHeight();
                float left = (1 - shownWidth) / HALF_DIVISOR;
                float top = (1 - shownHeight) / HALF_DIVISOR;

                this.drawPart(drawn, teamColor, x, y, width, height, left, top, left + shownWidth, top + shownHeight, color);
            }
        }
    }

    /**
     * Draws a picture sliced into a rectangle by its borders (nine-slice) with stretched edges and center ({@link SliceFill#STRETCH}).
     *
     * @param canvas  the canvas of this renderer, between its begin and end
     * @param picture the picture
     * @param x       the left coordinate of the rectangle
     * @param y       the top coordinate of the rectangle
     * @param width   the width of the rectangle
     * @param height  the height of the rectangle
     * @param color   the packed {@code 0xRRGGBBAA} colour multiplied with the picture, {@link #OPAQUE_WHITE} for none
     * @throws IllegalArgumentException if the canvas is not the canvas of this renderer
     */
    public void drawSliced(@NotNull Canvas canvas, @NotNull Picture picture, float x, float y, float width, float height, int color) {
        this.drawSliced(canvas, picture, x, y, width, height, SliceFill.STRETCH, color);
    }

    /**
     * Draws a picture sliced into a rectangle by its borders (nine-slice): the corners keep their size, the edges run along their side and the
     * center fills the rest, stretched or repeated at the picture's own size by the fill.
     * <p>
     * A rectangle narrower or lower than the borders of an axis shrinks those borders in proportion. The pieces come from the detail picture of
     * the picture's own size, cut by that detail's borders. A picture without borders is all center.
     *
     * @param canvas  the canvas of this renderer, between its begin and end
     * @param picture the picture
     * @param x       the left coordinate of the rectangle
     * @param y       the top coordinate of the rectangle
     * @param width   the width of the rectangle
     * @param height  the height of the rectangle
     * @param fill    how the edges and the center fill their parts
     * @param color   the packed {@code 0xRRGGBBAA} colour multiplied with the picture, {@link #OPAQUE_WHITE} for none
     * @throws IllegalArgumentException if the canvas is not the canvas of this renderer
     */
    public void drawSliced(@NotNull Canvas canvas, @NotNull Picture picture,
                           float x, float y, float width, float height,
                           @NotNull SliceFill fill, int color) {
        this.checkCanvas(canvas);

        Picture drawn = this.findDrawnPicture(picture, 1);
        float drawnWidth = drawn.getWidth();
        float drawnHeight = drawn.getHeight();
        int horizontalBorders = picture.getBorderLeft() + picture.getBorderRight();
        int verticalBorders = picture.getBorderTop() + picture.getBorderBottom();
        float horizontalScale = horizontalBorders > width ? width / horizontalBorders : 1;
        float verticalScale = verticalBorders > height ? height / verticalBorders : 1;
        float[] columns = {x, x + picture.getBorderLeft() * horizontalScale, x + width - picture.getBorderRight() * horizontalScale, x + width};
        float[] rows = {y, y + picture.getBorderTop() * verticalScale, y + height - picture.getBorderBottom() * verticalScale, y + height};
        float[] textureColumns = {0, drawn.getBorderLeft() / drawnWidth, 1 - drawn.getBorderRight() / drawnWidth, 1};
        float[] textureRows = {0, drawn.getBorderTop() / drawnHeight, 1 - drawn.getBorderBottom() / drawnHeight, 1};
        float[] pieceWidths = {picture.getBorderLeft() * horizontalScale, picture.getWidth() - horizontalBorders,
                               picture.getBorderRight() * horizontalScale};
        float[] pieceHeights = {picture.getBorderTop() * verticalScale, picture.getHeight() - verticalBorders,
                                picture.getBorderBottom() * verticalScale};

        for (int row = 0; row < rows.length - 1; row++) {
            for (int column = 0; column < columns.length - 1; column++) {
                float partWidth = columns[column + 1] - columns[column];
                float partHeight = rows[row + 1] - rows[row];

                if (partWidth <= 0 || partHeight <= 0) {
                    continue;
                }

                if (fill == SliceFill.TILE && pieceWidths[column] > 0 && pieceHeights[row] > 0) {
                    this.drawRepeated(drawn, columns[column], rows[row], partWidth, partHeight, pieceWidths[column], pieceHeights[row],
                                      textureColumns[column], textureRows[row], textureColumns[column + 1], textureRows[row + 1], color);
                } else {
                    this.drawPart(drawn, NO_TEAM_COLOR, columns[column], rows[row], partWidth, partHeight,
                                  textureColumns[column], textureRows[row], textureColumns[column + 1], textureRows[row + 1], color);
                }
            }
        }
    }

    /**
     * Repeats a whole picture at its own size over a rectangle in a grid of tiles aligned to an origin; the tiles at the rectangle's edges are
     * cut to it. Rectangles drawn with the same origin show one continuous texture. The tiles come from the detail picture of the picture's own
     * size.
     *
     * @param canvas  the canvas of this renderer, between its begin and end
     * @param picture the picture, a seamless texture
     * @param x       the left coordinate of the rectangle
     * @param y       the top coordinate of the rectangle
     * @param width   the width of the rectangle
     * @param height  the height of the rectangle
     * @param originX the left coordinate of one tile of the grid
     * @param originY the top coordinate of one tile of the grid
     * @param color   the packed {@code 0xRRGGBBAA} colour multiplied with the picture, {@link #OPAQUE_WHITE} for none
     * @throws IllegalArgumentException if the canvas is not the canvas of this renderer
     */
    public void drawTiled(@NotNull Canvas canvas, @NotNull Picture picture,
                          float x, float y, float width, float height,
                          float originX, float originY, int color) {
        this.checkCanvas(canvas);

        float tileWidth = picture.getWidth();
        float tileHeight = picture.getHeight();

        if (width <= 0 || height <= 0 || tileWidth <= 0 || tileHeight <= 0) {
            return;
        }

        Picture drawn = this.findDrawnPicture(picture, 1);
        float firstX = originX + (float) Math.floor((x - originX) / tileWidth) * tileWidth;
        float firstY = originY + (float) Math.floor((y - originY) / tileHeight) * tileHeight;

        for (float tileY = firstY; tileY < y + height; tileY += tileHeight) {
            float top = Math.max(y, tileY);
            float bottom = Math.min(y + height, tileY + tileHeight);

            for (float tileX = firstX; tileX < x + width; tileX += tileWidth) {
                float left = Math.max(x, tileX);
                float right = Math.min(x + width, tileX + tileWidth);

                this.drawPart(drawn, NO_TEAM_COLOR, left, top, right - left, bottom - top, (left - tileX) / tileWidth, (top - tileY) / tileHeight,
                              (right - tileX) / tileWidth, (bottom - tileY) / tileHeight, color);
            }
        }
    }

    /**
     * Repeats a piece of a picture over a part at the piece's size, from the part's top left corner; the last piece of each row and column is
     * cut to the part.
     */
    private void drawRepeated(@NotNull Picture drawn,
                              float x, float y, float width, float height,
                              float pieceWidth, float pieceHeight,
                              float left, float top, float right, float bottom,
                              int color) {
        for (float pieceY = 0; pieceY < height; pieceY += pieceHeight) {
            float shownHeight = Math.min(pieceHeight, height - pieceY);
            float pieceBottom = top + (bottom - top) * shownHeight / pieceHeight;

            for (float pieceX = 0; pieceX < width; pieceX += pieceWidth) {
                float shownWidth = Math.min(pieceWidth, width - pieceX);
                float pieceRight = left + (right - left) * shownWidth / pieceWidth;

                this.drawPart(drawn, NO_TEAM_COLOR, x + pieceX, y + pieceY, shownWidth, shownHeight, left, top, pieceRight, pieceBottom, color);
            }
        }
    }

    /**
     * Draws a part of a picture, given in texture coordinates from {@code 0} to {@code 1}, into a rectangle: as a source region of the picture's
     * sheet, or as the texture composed in the team colour on a canvas that does not draw the team colour material.
     */
    private void drawPart(@NotNull Picture drawn, int teamColor,
                          float x, float y, float width, float height,
                          float left, float top, float right, float bottom,
                          int color) {
        boolean masked = drawn.findTeamMask() != null;

        if (masked && !this.canvas.supportsMaterial(TEAM_COLOR_MATERIAL)) {
            this.canvas.drawTexture(this.getTexture(drawn, teamColor), x, y, width, height, left, top, right, bottom, color);

            return;
        }

        SpriteMaterial material = masked ? TEAM_COLOR_MATERIAL : StandardMaterials.COLOR;
        SheetTextures textures = this.findSheet(drawn).acquire(material.getRoles());

        if (textures == null) {
            return;
        }

        SpriteLayout layout = textures.getLayout();
        SpriteFrame frame = layout.getFrame(PICTURE_FRAME);
        float regionX = left * frame.getWidth();
        float regionY = top * frame.getHeight();
        float regionWidth = (right - left) * frame.getWidth();
        float regionHeight = (bottom - top) * frame.getHeight();

        if (regionWidth == 0 || regionHeight == 0) {
            return;
        }

        SpriteDraw part = this.draw;

        part.reset();
        part.setTextures(textures);
        part.setMaterial(material);
        part.setTint(color);
        part.setTeamColor(toTeamColor(teamColor));
        part.setSourceRegion(regionX, regionY, regionWidth, regionHeight);
        part.setDestinationSize(width, height);
        part.setPosition(x - (frame.getX() + regionX - layout.getAnchorX()) * width / regionWidth,
                         y - (frame.getY() + regionY - layout.getAnchorY()) * height / regionHeight);
        this.canvas.drawSprite(part);
        part.reset();
    }

    private @NotNull ResidentSheet findSheet(@NotNull Picture drawn) {
        ResidentSheet entry = this.sheets.get(drawn);

        if (entry == null) {
            entry = this.pool.trackSheet(drawn.getSheet(), this.options);
            this.sheets.put(drawn, entry);
        }

        return entry;
    }

    private void checkCanvas(@NotNull Canvas canvas) {
        if (canvas != this.canvas) {
            throw Exceptions.newIllegalArgumentException("The picture renderer draws on another canvas.");
        }
    }

    /**
     * Disposes resources: closes the pool entries of the pictures' textures and forgets the loaded pictures and their details.
     */
    @Override
    public void close() {
        for (ResidentSheet entry : this.sheets.values()) {
            IgnoreException.execute(
                    entry::close
            );
        }

        for (Map<Integer, ResidentResource<UploadedTexture>> byColor : this.composed.values()) {
            for (ResidentResource<UploadedTexture> entry : byColor.values()) {
                IgnoreException.execute(
                        entry::close
                );
            }
        }

        this.composed.clear();
        this.sheets.clear();
        this.details.clear();
        this.pictures.clear();
    }
}
