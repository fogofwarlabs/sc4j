package org.fogofwarlabs.sc4j.engine.client.render;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.jetbrains.annotations.NotNull;

/**
 * Draws textures, distance field glyphs, rectangles and lines into the window or a {@link RenderTarget}, in drawing coordinates with a top-left
 * origin. Drawing happens between {@link #begin} and {@link #end} and may be batched until then.
 * <p>
 * Drawing colours are packed {@code 0xRRGGBBAA} with straight alpha and blend with {@link BlendMode#ALPHA_COVERAGE} unless {@link #setBlendMode}
 * changes it.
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
     * Returns the framebuffer pixels one drawing unit covers in the current drawing. The default returns {@code 1}.
     *
     * @return the pixels per drawing unit across
     */
    default float getPixelScale() {
        return 1;
    }

    /**
     * Returns whether the canvas draws a texture with a team colour mask
     * ({@link #drawTexture(Texture, Texture, int, float, float, float, float, float, float, float, float, int)}). The default returns
     * {@code false}.
     *
     * @return {@code true} if the canvas draws team colour masks, {@code false} otherwise
     */
    default boolean supportsTeamColorMask() {
        return false;
    }

    /**
     * Sets the rectangle the following drawing is limited to, or lifts the limit. Within a drawing begun with a clip of its own
     * ({@link #begin(int, int, int, int, int, int)}, {@link #begin(RenderTarget, int, int, int, int, int, int)}) the rectangle is limited to that
     * clip, and lifting the limit returns to it.
     *
     * @param x      the left coordinate
     * @param y      the top coordinate
     * @param width  the width, or a negative value to lift the limit
     * @param height the height
     */
    void setClip(int x, int y, int width, int height);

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
     * Uploads an image as an {@link TextureFormat#RGBA8} texture of the canvas's device, sampled as {@link TextureSampling#PICTURE}.
     *
     * @param width  the image width in pixels
     * @param height the image height in pixels
     * @param colors the row-major pixels, top row first, packed {@code 0xAARRGGBB} with straight alpha
     * @return the created {@link Texture} instance, closed by the caller
     * @throws IllegalArgumentException if a dimension is not positive or the pixels do not match the dimensions
     */
    @NotNull Texture uploadTexture(int width, int height, int @NotNull [] colors);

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
     * Draws part of a texture with a team colour added through a mask. The mask is sampled at the texture's coordinates and its red channel,
     * {@code 0} to {@code 1}, weights the team colour: the drawn colour channels are {@code min(texture.rgb + mask.r * team.rgb, 1)}, the
     * drawn alpha is the texture's, and the result is multiplied with the colour.
     * <p>
     * The default supports no mask ({@link #supportsTeamColorMask}).
     *
     * @param texture   the texture, of the canvas's device
     * @param mask      the mask texture, of the canvas's device
     * @param teamColor the team colour, packed {@code 0xRRGGBB}
     * @param x         the left coordinate
     * @param y         the top coordinate
     * @param width     the drawn width
     * @param height    the drawn height
     * @param left      the left texture coordinate, {@code 0} to {@code 1}
     * @param top       the top texture coordinate
     * @param right     the right texture coordinate
     * @param bottom    the bottom texture coordinate
     * @param color     the packed colour multiplied with the result
     * @throws UnsupportedOperationException if the canvas draws no team colour masks
     */
    default void drawTexture(@NotNull Texture texture, @NotNull Texture mask, int teamColor,
                             float x, float y, float width, float height,
                             float left, float top, float right, float bottom,
                             int color) {
        throw Exceptions.newUnsupportedOperationException("The canvas {0} draws no team colour masks.", this.getClass().getSimpleName());
    }

    /**
     * Draws part of a one-byte signed distance field page ({@link TextureFormat#R8}) as a glyph filled with the colour, with an optional drop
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
