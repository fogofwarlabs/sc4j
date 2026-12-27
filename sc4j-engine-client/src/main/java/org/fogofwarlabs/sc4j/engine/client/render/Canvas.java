package org.fogofwarlabs.sc4j.engine.client.render;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.render.material.DrawStage;
import org.fogofwarlabs.sc4j.engine.client.render.material.MaterialSlot;
import org.fogofwarlabs.sc4j.engine.client.render.material.SpriteMaterial;
import org.fogofwarlabs.sc4j.engine.client.render.material.StandardMaterials;
import org.fogofwarlabs.sc4j.engine.client.render.sprite.SpriteDraw;
import org.fogofwarlabs.sc4j.engine.client.render.sprite.SpritePlacement;
import org.fogofwarlabs.sc4j.engine.client.render.upload.SheetTextures;
import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerRoles;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteLayout;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;

/**
 * Draws textures, sprites, distance field glyphs, rectangles and lines into the window or a {@link RenderTarget}, in drawing coordinates with
 * a top-left origin. Drawing happens between {@link #begin} and {@link #end} and may be batched until then.
 * <p>
 * Drawing colours are packed {@code 0xRRGGBBAA} with straight alpha and blend with {@link BlendMode#ALPHA_COVERAGE} unless {@link #setBlendMode}
 * changes it.
 * <p>
 * Every drawing starts with the identity transform, full opacity, {@link BlendMode#ALPHA_COVERAGE} and no clip of its own. The transform
 * ({@link #translate}, {@link #scale}, {@link #rotate}, {@link #transform}) maps the coordinates of the following drawing calls onto the drawing
 * coordinates; {@link #save} keeps the transform, the opacity, the blend mode and the clip until its {@link CanvasState} is closed.
 */
public interface Canvas {
    /**
     * The distance field value at a glyph's outline, out of {@code 255} ({@link #drawDistanceField}).
     */
    int DISTANCE_FIELD_EDGE = 180;

    /**
     * Begins drawing over the whole window, in window pixel coordinates.
     *
     * @param width  the window framebuffer width in pixels
     * @param height the window framebuffer height in pixels
     */
    void begin(int width, int height);

    /**
     * Begins drawing over the whole window as {@link #begin(int, int)} does, limited to a clip rectangle for the whole drawing.
     * {@link #setClip} limits the drawing within that rectangle, and a lifted clip returns to it. No clip set before the drawing applies.
     * <p>
     * The default supports no clip for the whole drawing.
     *
     * @param width      the window framebuffer width in pixels
     * @param height     the window framebuffer height in pixels
     * @param clipX      the left coordinate of the drawing's clip
     * @param clipY      the top coordinate of the drawing's clip
     * @param clipWidth  the width of the drawing's clip, a negative width counting as none
     * @param clipHeight the height of the drawing's clip, a negative height counting as none
     * @throws UnsupportedOperationException if the canvas does not limit a whole drawing to a clip
     */
    default void begin(int width, int height, int clipX, int clipY, int clipWidth, int clipHeight) {
        throw Exceptions.newUnsupportedOperationException("The canvas {0} does not clip a whole drawing.", this.getClass().getSimpleName());
    }

    /**
     * Begins drawing over the whole window in the logical units of an interface surface; {@link #getWidth} and {@link #getHeight} return its
     * logical size.
     * <p>
     * The default supports only a surface whose logical units are framebuffer pixels and begins as {@link #begin(int, int)}.
     *
     * @param surface the interface surface of the frame
     * @throws UnsupportedOperationException if the canvas cannot scale and the surface's units are not framebuffer pixels
     */
    default void begin(@NotNull UiSurface surface) {
        if (!surface.isPixelExact()) {
            throw Exceptions.newUnsupportedOperationException("The canvas {0} does not draw in scaled units: {1}", this.getClass().getSimpleName(),
                                                              surface);
        }

        this.begin(surface.getFramebufferWidth(), surface.getFramebufferHeight());
    }

    /**
     * Begins drawing into colour target {@code 0} of a render target; drawing coordinates of {@code coordinateWidth} by
     * {@code coordinateHeight} map onto the whole target.
     * <p>
     * The default supports no render target.
     *
     * @param target           the target, of the canvas's device
     * @param coordinateWidth  the drawing coordinates' width
     * @param coordinateHeight the drawing coordinates' height
     * @throws UnsupportedOperationException if the canvas draws into no render target
     * @throws IllegalArgumentException      if the target belongs to another device or has no colour target {@code 0}
     */
    default void begin(@NotNull RenderTarget target, int coordinateWidth, int coordinateHeight) {
        throw Exceptions.newUnsupportedOperationException("The canvas {0} draws into no render target.", this.getClass().getSimpleName());
    }

    /**
     * Begins drawing into a render target as {@link #begin(RenderTarget, int, int)} does, limited to a clip rectangle for the whole drawing.
     * {@link #setClip} limits the drawing within that rectangle, and a lifted clip returns to it. No clip set before the drawing applies.
     * <p>
     * The default supports no render target.
     *
     * @param target           the target, of the canvas's device
     * @param coordinateWidth  the drawing coordinates' width
     * @param coordinateHeight the drawing coordinates' height
     * @param clipX            the left coordinate of the drawing's clip
     * @param clipY            the top coordinate of the drawing's clip
     * @param clipWidth        the width of the drawing's clip, a negative width counting as none
     * @param clipHeight       the height of the drawing's clip, a negative height counting as none
     * @throws UnsupportedOperationException if the canvas draws into no render target
     * @throws IllegalArgumentException      if the target belongs to another device or has no colour target {@code 0}
     */
    default void begin(@NotNull RenderTarget target, int coordinateWidth, int coordinateHeight, int clipX, int clipY, int clipWidth, int clipHeight) {
        throw Exceptions.newUnsupportedOperationException("The canvas {0} draws into no render target.", this.getClass().getSimpleName());
    }

    /**
     * @return the width of the drawing coordinates of the current drawing
     */
    int getWidth();

    /**
     * @return the height of the drawing coordinates of the current drawing
     */
    int getHeight();

    /**
     * Returns the framebuffer pixels one drawing unit covers across in the current drawing, whatever the transform. The default returns
     * {@code 1}.
     *
     * @return the pixels per drawing unit across
     */
    default float getPixelScaleX() {
        return 1;
    }

    /**
     * Returns the framebuffer pixels one drawing unit covers down in the current drawing, whatever the transform. The default returns
     * {@link #getPixelScaleX}.
     *
     * @return the pixels per drawing unit down
     */
    default float getPixelScaleY() {
        return this.getPixelScaleX();
    }

    /**
     * Returns whether the canvas draws a material's passes ({@link #drawSprite}); a canvas that does not draws the first material of the
     * material's fallbacks that it draws ({@link StandardMaterials#findDrawn}). The default returns {@code false}.
     *
     * @param material the material
     * @return {@code true} if the canvas draws the material's passes, {@code false} otherwise
     */
    default boolean supportsMaterial(@NotNull SpriteMaterial material) {
        return false;
    }

    /**
     * Saves the transform, the opacity, the blend mode and the clip of the current drawing; closing the returned state restores them. Ending
     * the drawing drops the saved states. A later save may return a closed or dropped state again; closing it then closes that save.
     *
     * @return the saved state
     */
    @NotNull CanvasState save();

    /**
     * Moves the coordinates of the following drawing by an offset before the present transform.
     *
     * @param x the offset across
     * @param y the offset down
     */
    void translate(float x, float y);

    /**
     * Scales the coordinates of the following drawing about the origin before the present transform.
     *
     * @param x the factor across
     * @param y the factor down
     */
    void scale(float x, float y);

    /**
     * Rotates the coordinates of the following drawing about the origin before the present transform; a positive angle turns clockwise.
     *
     * @param radians the angle in radians
     */
    void rotate(float radians);

    /**
     * Applies a transform to the coordinates of the following drawing before the present transform ({@link Affine2#concatenate}).
     *
     * @param transform the transform, read at the call
     */
    void transform(@NotNull Affine2 transform);

    /**
     * Sets the rectangle the following drawing is limited to, or lifts the limit. Within a drawing begun with a clip of its own
     * ({@link #begin(int, int, int, int, int, int)}, {@link #begin(RenderTarget, int, int, int, int, int, int)}) the rectangle is limited to that
     * clip, and lifting the limit returns to it.
     * <p>
     * The rectangle passes through the present transform; the clip is the axis-aligned rectangle around the transformed one.
     *
     * @param x      the left coordinate
     * @param y      the top coordinate
     * @param width  the width, or a negative value to lift the limit
     * @param height the height
     */
    void setClip(int x, int y, int width, int height);

    /**
     * @return the opacity of the following drawing, {@code 0} to {@code 1}
     */
    float getOpacity();

    /**
     * Sets the opacity of the following drawing, until the drawing ends: the drawn alpha is multiplied by it, and under a blend mode that takes
     * the drawn colour channels whole ({@link BlendFactor#ONE}, as {@link BlendMode#PREMULTIPLIED}) the colour channels too.
     *
     * @param opacity the opacity, {@code 0} to {@code 1}
     * @throws IllegalArgumentException if the opacity is outside {@code 0} to {@code 1}
     */
    void setOpacity(float opacity);

    /**
     * @return how the following drawing combines with what is drawn below
     */
    @NotNull BlendMode getBlendMode();

    /**
     * Sets how the following drawing combines with what is drawn below, until the drawing ends; every drawing starts with
     * {@link BlendMode#ALPHA_COVERAGE}.
     * <p>
     * The default supports only {@link BlendMode#ALPHA_COVERAGE}.
     *
     * @param mode the blend mode
     * @throws UnsupportedOperationException if the canvas does not blend in that mode
     */
    default void setBlendMode(@NotNull BlendMode mode) {
        if (!mode.equals(BlendMode.ALPHA_COVERAGE)) {
            throw Exceptions.newUnsupportedOperationException("The canvas {0} does not blend in {1}.", this.getClass().getSimpleName(), mode);
        }
    }

    /**
     * Uploads an image as an {@link TexelFormat#RGBA8} texture of the canvas's device.
     *
     * @param width    the image width in pixels
     * @param height   the image height in pixels
     * @param colors   the row-major pixels, top row first, packed {@code 0xAARRGGBB} with straight alpha
     * @param sampling how the texture is sampled
     * @return the created {@link Texture} instance, closed by the caller
     * @throws IllegalArgumentException if a dimension is not positive or the pixels do not match the dimensions
     */
    @NotNull Texture uploadTexture(int width, int height, int @NotNull [] colors, @NotNull TextureSampling sampling);

    /**
     * Draws a whole texture into a rectangle.
     *
     * @param texture the texture, of the canvas's device
     * @param x       the left coordinate
     * @param y       the top coordinate
     * @param width   the drawn width
     * @param height  the drawn height
     * @param color   the packed colour multiplied with the texture
     */
    void drawTexture(@NotNull Texture texture, float x, float y, float width, float height, int color);

    /**
     * Draws part of a texture into a rectangle.
     *
     * @param texture the texture, of the canvas's device
     * @param x       the left coordinate
     * @param y       the top coordinate
     * @param width   the drawn width
     * @param height  the drawn height
     * @param left    the left texture coordinate, {@code 0} to {@code 1}
     * @param top     the top texture coordinate
     * @param right   the right texture coordinate
     * @param bottom  the bottom texture coordinate
     * @param color   the packed colour multiplied with the texture
     */
    void drawTexture(@NotNull Texture texture, float x, float y, float width, float height,
                     float left, float top, float right, float bottom,
                     int color);

    /**
     * Draws a whole layer of a texture array into a rectangle.
     * <p>
     * The default draws the part of the layer from texture coordinates {@code 0} to {@code 1}.
     *
     * @param array  the texture array, of the canvas's device
     * @param layer  the layer, from {@code 0} below the array's layer count
     * @param x      the left coordinate
     * @param y      the top coordinate
     * @param width  the drawn width
     * @param height the drawn height
     * @param color  the packed colour multiplied with the layer
     * @throws UnsupportedOperationException if the canvas draws no texture arrays
     * @throws IndexOutOfBoundsException     if the layer is outside the array
     */
    default void drawTextureLayer(@NotNull TextureArray array, int layer, float x, float y, float width, float height, int color) {
        this.drawTextureLayer(array, layer, x, y, width, height, 0, 0, 1, 1, color);
    }

    /**
     * Draws part of a layer of a texture array into a rectangle, as {@link #drawTexture} draws part of a texture.
     * <p>
     * The default supports no texture arrays.
     *
     * @param array  the texture array, of the canvas's device
     * @param layer  the layer, from {@code 0} below the array's layer count
     * @param x      the left coordinate
     * @param y      the top coordinate
     * @param width  the drawn width
     * @param height the drawn height
     * @param left   the left texture coordinate, {@code 0} to {@code 1}
     * @param top    the top texture coordinate
     * @param right  the right texture coordinate
     * @param bottom the bottom texture coordinate
     * @param color  the packed colour multiplied with the layer
     * @throws UnsupportedOperationException if the canvas draws no texture arrays
     * @throws IndexOutOfBoundsException     if the layer is outside the array
     */
    default void drawTextureLayer(@NotNull TextureArray array, int layer, float x, float y, float width, float height,
                                  float left, float top, float right, float bottom,
                                  int color) {
        throw Exceptions.newUnsupportedOperationException("The canvas {0} draws no texture arrays.", this.getClass().getSimpleName());
    }

    /**
     * Draws a frame of a sprite sheet's textures with the draw's material ({@link SpriteDraw}): the passes of the draw's stage, or every pass in
     * order without a stage, each with its blend mode, after which the canvas blends as before. A pass whose layer the textures lack samples the
     * default colour of the material's optional slot of the layer's role ({@link MaterialSlot}) and is left out for a required slot. Draws of
     * the same pass, textures and blend mode are batched; the order of the draws is kept.
     * <p>
     * The default draws the colour layer ({@link LayerRoles#COLOR}) in the {@link DrawStage#BODY} stage with {@link #drawTexture}, multiplied
     * with the draw's tint and unrotated: without palette, team colour or shadow.
     *
     * @param draw the draw, its textures of the canvas's device
     * @throws IllegalStateException if the draw has no textures
     */
    default void drawSprite(@NotNull SpriteDraw draw) {
        DrawStage stage = draw.findStage();
        SheetTextures textures = draw.getTextures();

        if (stage != null && stage != DrawStage.BODY || !(textures.findTexture(LayerRoles.COLOR) instanceof Texture color)) {
            return;
        }

        SpriteLayout layout = textures.getLayout();
        float[] corners = new float[QuadrilateralUtils.CORNER_VALUES];
        float[] coordinates = new float[SpritePlacement.COORDINATE_VALUES];

        SpritePlacement.place(layout, draw.getFrame(), draw, corners);
        SpritePlacement.placeTexture(layout, draw.getFrame(), draw, coordinates);

        float rotation = draw.getRotation();

        if (rotation != 0) {
            float cosine = (float) Math.cos(rotation);
            float sine = (float) Math.sin(rotation);

            for (int index = 0; index < QuadrilateralUtils.CORNER_VALUES; index += 2) {
                float offsetX = corners[index] - draw.getX();
                float offsetY = corners[index + 1] - draw.getY();

                corners[index]     = offsetX * cosine + offsetY * sine + draw.getX();
                corners[index + 1] = offsetY * cosine - offsetX * sine + draw.getY();
            }
        }

        // The first corner is the top left of the texels; a mirrored quad has it on the right.
        boolean mirrored = corners[0] > corners[2];
        float left = mirrored ? coordinates[2] : coordinates[0];
        float right = mirrored ? coordinates[0] : coordinates[2];

        this.drawTexture(color, QuadrilateralUtils.getLeft(corners), QuadrilateralUtils.getTop(corners), QuadrilateralUtils.getWidth(corners),
                         QuadrilateralUtils.getHeight(corners), left, coordinates[1], right, coordinates[3], draw.getTint());
    }

    /**
     * Draws part of a one-byte signed distance field page ({@link TexelFormat#R8}) as a glyph filled with the colour, with an optional drop
     * shadow. The field value {@value #DISTANCE_FIELD_EDGE} is the outline, smoothed over the texels around it.
     * <p>
     * The default draws the page as a picture.
     *
     * @param page         the page texture, of the canvas's device
     * @param x            the left coordinate
     * @param y            the top coordinate
     * @param width        the drawn width
     * @param height       the drawn height
     * @param left         the left texture coordinate, {@code 0} to {@code 1}
     * @param top          the top texture coordinate
     * @param right        the right texture coordinate
     * @param bottom       the bottom texture coordinate
     * @param color        the packed glyph colour
     * @param shadowOffset the drop shadow offset in texels right and down, or {@code 0}
     * @param shadowPower  the drop shadow weight, or {@code 0} for none
     */
    default void drawDistanceField(@NotNull Texture page,
                                   float x, float y, float width, float height,
                                   float left, float top, float right, float bottom,
                                   int color,
                                   float shadowOffset, float shadowPower) {
        this.drawTexture(page, x, y, width, height, left, top, right, bottom, color);
    }

    /**
     * Fills a rectangle.
     *
     * @param x      the left coordinate
     * @param y      the top coordinate
     * @param width  the width
     * @param height the height
     * @param color  the packed colour
     */
    void fillRectangle(float x, float y, float width, float height, int color);

    /**
     * Draws a rectangle outline inside the rectangle.
     *
     * @param x         the left coordinate
     * @param y         the top coordinate
     * @param width     the width
     * @param height    the height
     * @param thickness the line thickness
     * @param color     the packed colour
     */
    void drawRectangle(float x, float y, float width, float height, float thickness, int color);

    /**
     * Draws a straight line of the given thickness.
     *
     * @param sourceX      the start x
     * @param sourceY      the start y
     * @param destinationX the end x
     * @param destinationY the end y
     * @param thickness    the line thickness
     * @param color        the packed colour
     */
    void drawLine(float sourceX, float sourceY, float destinationX, float destinationY, float thickness, int color);

    /**
     * Fills a convex quadrilateral.
     * <p>
     * An axis-aligned rectangle fills as {@link #fillRectangle}. The default fills other outlines row by row with one-pixel high rectangles.
     *
     * @param corners the x and y of the four corners in order around the outline, {@value QuadrilateralUtils#CORNER_VALUES} values
     * @param color   the packed colour
     * @throws IndexOutOfBoundsException if the array is shorter than {@value QuadrilateralUtils#CORNER_VALUES}
     */
    default void fillQuadrilateral(float @NotNull [] corners, int color) {
        if (QuadrilateralUtils.isRectangle(corners)) {
            this.fillRectangle(QuadrilateralUtils.getLeft(corners), QuadrilateralUtils.getTop(corners),
                               QuadrilateralUtils.getWidth(corners), QuadrilateralUtils.getHeight(corners), color);
        } else {
            QuadrilateralUtils.fillRows(this, corners, color);
        }
    }

    /**
     * Draws the outline of a quadrilateral: an axis-aligned rectangle inside the rectangle as {@link #drawRectangle}, other outlines as four
     * lines of the given thickness along the edges ({@link #drawLine}).
     *
     * @param corners   the x and y of the four corners in order around the outline, {@value QuadrilateralUtils#CORNER_VALUES} values
     * @param thickness the line thickness
     * @param color     the packed colour
     * @throws IndexOutOfBoundsException if the array is shorter than {@value QuadrilateralUtils#CORNER_VALUES}
     */
    default void drawQuadrilateral(float @NotNull [] corners, float thickness, int color) {
        if (QuadrilateralUtils.isRectangle(corners)) {
            this.drawRectangle(QuadrilateralUtils.getLeft(corners), QuadrilateralUtils.getTop(corners),
                               QuadrilateralUtils.getWidth(corners), QuadrilateralUtils.getHeight(corners), thickness, color);

            return;
        }

        for (int index = 0; index < QuadrilateralUtils.CORNER_VALUES; index += 2) {
            int next = (index + 2) % QuadrilateralUtils.CORNER_VALUES;

            this.drawLine(corners[index], corners[index + 1], corners[next], corners[next + 1], thickness, color);
        }
    }

    /**
     * Submits the pending drawing.
     */
    void end();
}
