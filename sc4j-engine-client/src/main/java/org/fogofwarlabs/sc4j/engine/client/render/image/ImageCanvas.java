package org.fogofwarlabs.sc4j.engine.client.render.image;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.*;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;

/**
 * Draws into a picture in memory: the canvas of an {@link ImageGraphicsDevice}, the engine's software {@link Canvas} on Java2D, for offscreen
 * frames of a client (screenshots, checks of screens) without a window. Drawing has no antialiasing and textures are sampled
 * nearest-neighbour, so a frame is the same on every machine. The device's window picture is the framebuffer: drawing begun on an interface
 * surface ({@link #begin(UiSurface)}) is in its logical units, scaled onto the picture; drawing begun on a render target draws into the picture
 * of its color target {@code 0}.
 * <p>
 * A texture drawn with a colour other than opaque white is multiplied with it channel by channel, alpha included; each colour's tinted copy
 * of a texture is made once and kept with the texture. A texture drawn with a team colour mask is composed on the CPU, once per mask, team
 * colour and colour, and kept the same way. A distance field glyph draws the texels whose field reaches {@link Canvas#DISTANCE_FIELD_EDGE} in
 * its colour, without a shadow.
 */
public final class ImageCanvas implements DeviceCanvas {
    private static final int OPAQUE_BLACK = 0x000000FF;
    private static final int RGBA_RED_SHIFT = 24;
    private static final int RGBA_GREEN_SHIFT = 16;
    private static final int RGBA_BLUE_SHIFT = 8;
    private static final int CHANNEL_MASK = 0xFF;

    private static final int COORDINATES_PER_CORNER = 2;

    private static @NotNull Color toColor(int color) {
        return new Color(color >>> RGBA_RED_SHIFT, color >>> RGBA_GREEN_SHIFT & CHANNEL_MASK, color >>> RGBA_BLUE_SHIFT & CHANNEL_MASK,
                         color & CHANNEL_MASK);
    }


    private final @NotNull ImageGraphicsDevice device;

    private @Nullable Graphics2D graphics;
    private @Nullable ImageTexture targetTexture;

    private int width;
    private int height;
    private float scaleX;
    private float scaleY;

    private @Nullable Rectangle2D drawingClip;

    /**
     * Creates an {@link ImageCanvas} instance on a device of its own whose window picture has the given size, opaque black.
     *
     * @param width  the width in pixels
     * @param height the height in pixels
     * @throws IllegalArgumentException if a dimension is not positive
     */
    public ImageCanvas(int width, int height) {
        this(new ImageGraphicsDevice(width, height));
    }

    /**
     * Creates an {@link ImageCanvas} instance on a device and paints its window picture opaque black.
     *
     * @param device the device
     */
    ImageCanvas(@NotNull ImageGraphicsDevice device) {
        this.device = device;

        this.graphics      = null;
        this.targetTexture = null;

        this.width  = device.getWindowImage().getWidth();
        this.height = device.getWindowImage().getHeight();
        this.scaleX = 1;
        this.scaleY = 1;

        this.drawingClip = null;

        this.begin(this.width, this.height);
        this.fillRectangle(0, 0, this.width, this.height, OPAQUE_BLACK);
        this.end();
    }

    /**
     * @return the device whose textures the canvas draws
     */
    public @NotNull ImageGraphicsDevice getDevice() {
        return this.device;
    }

    /**
     * @return the window picture drawn so far, packed {@code 0xAARRGGBB}
     */
    public @NotNull BufferedImage getImage() {
        return this.device.getWindowImage();
    }

    /**
     * Begins drawing over the whole window, in window pixel coordinates.
     * <p>
     * The picture keeps its size; drawing outside it is cut off.
     *
     * @param width  the window framebuffer width in pixels
     * @param height the window framebuffer height in pixels
     */
    @Override
    public void begin(int width, int height) {
        BufferedImage image = this.device.getWindowImage();

        this.begin(image, null, image.getWidth(), image.getHeight(), 1, 1);
    }

    /**
     * Begins drawing over the whole window in the logical units of an interface surface: the surface's logical area maps onto the whole
     * framebuffer, and {@link #getWidth} and {@link #getHeight} are its logical size.
     * <p>
     * The picture is the framebuffer; the surface's logical area maps onto the whole picture.
     *
     * @param surface the interface surface of the frame
     */
    @Override
    public void begin(@NotNull UiSurface surface) {
        BufferedImage image = this.device.getWindowImage();

        this.begin(image, null, surface.getWidth(), surface.getHeight(),
                   image.getWidth() / (float) surface.getWidth(), image.getHeight() / (float) surface.getHeight());
    }

    /**
     * Begins drawing into a render target whose pixel grid may differ from the drawing coordinates: the coordinates of
     * {@code coordinateWidth} by {@code coordinateHeight} map onto the whole target (for example a low resolution target that is scaled up to
     * the window afterwards). Only color target {@code 0} is drawn.
     *
     * @param target           the target, of the canvas's device
     * @param coordinateWidth  the drawing coordinates' width
     * @param coordinateHeight the drawing coordinates' height
     * @throws IllegalArgumentException if the target belongs to another device or has no color target {@code 0}
     */
    @Override
    public void begin(@NotNull RenderTarget target, int coordinateWidth, int coordinateHeight) {
        if (target.isWindow()) {
            if (target != this.device.getWindowTarget()) {
                throw Exceptions.newIllegalArgumentException("The target belongs to another device: {0}", target);
            }

            BufferedImage image = this.device.getWindowImage();

            this.begin(image, null, coordinateWidth, coordinateHeight,
                       image.getWidth() / (float) coordinateWidth, image.getHeight() / (float) coordinateHeight);

            return;
        }

        if (!(target.getColorTarget(0) instanceof ImageTexture texture) || texture.getDevice() != this.device) {
            throw Exceptions.newIllegalArgumentException("The target has no color target 0 of this device: {0}", target);
        }

        BufferedImage image = texture.getImage();

        this.begin(image, texture, coordinateWidth, coordinateHeight,
                   image.getWidth() / (float) coordinateWidth, image.getHeight() / (float) coordinateHeight);
    }

    /**
     * Begins drawing into a render target as {@link #begin(RenderTarget, int, int)} does, limited to a clip rectangle for the whole drawing:
     * nothing is drawn outside it, {@link #setClip} limits the drawing within it, and a lifted clip returns to it. A renderer that lets other
     * code draw into a part of its target (for example drawing over a world view) keeps that drawing inside the part this way, whatever clips
     * the other code sets and lifts.
     * <p>
     * A canvas owns the clip of its drawing: a pass or another canvas drawing cannot run at the same time on a device, so no clip of a caller
     * is in effect when the drawing begins; the clip rectangle of this method takes its place.
     *
     * @param target           the target, of the canvas's device
     * @param coordinateWidth  the drawing coordinates' width
     * @param coordinateHeight the drawing coordinates' height
     * @param clipX            the left coordinate of the drawing's clip
     * @param clipY            the top coordinate of the drawing's clip
     * @param clipWidth        the width of the drawing's clip, a negative width counting as none
     * @param clipHeight       the height of the drawing's clip, a negative height counting as none
     * @throws IllegalArgumentException if the target belongs to another device or has no color target {@code 0}
     */
    @Override
    public void begin(@NotNull RenderTarget target, int coordinateWidth, int coordinateHeight,
                      int clipX, int clipY, int clipWidth, int clipHeight) {
        this.begin(target, coordinateWidth, coordinateHeight);

        Rectangle2D clip = new Rectangle2D.Float(clipX * this.scaleX, clipY * this.scaleY,
                                                 Math.max(0, clipWidth) * this.scaleX, Math.max(0, clipHeight) * this.scaleY);

        this.drawingClip = clip;
        this.requireGraphics().setClip(clip);
    }

    private void begin(@NotNull BufferedImage image, @Nullable ImageTexture texture, int width, int height, float scaleX, float scaleY) {
        Graphics2D started = image.createGraphics();

        this.targetTexture = texture;
        this.width         = width;
        this.height        = height;
        this.scaleX        = scaleX;
        this.scaleY        = scaleY;
        this.drawingClip   = null;

        started.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        started.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        started.setComposite(AlphaComposite.SrcOver);
        this.graphics = started;
    }

    /**
     * @return the width of the drawing coordinates of the current drawing
     */
    @Override
    public int getWidth() {
        return this.width;
    }

    /**
     * @return the height of the drawing coordinates of the current drawing
     */
    @Override
    public int getHeight() {
        return this.height;
    }

    /**
     * Returns the framebuffer pixels one drawing unit covers in the current drawing, so that a drawer can pick pictures of a matching
     * resolution.
     *
     * @return the pixels per drawing unit across
     */
    @Override
    public float getPixelScale() {
        return this.scaleX;
    }

    /**
     * Returns whether the canvas draws a texture with a team colour mask
     * ({@link #drawTexture(Texture, Texture, int, float, float, float, float, float, float, float, float, int)}).
     *
     * @return {@code true}: the canvas composes masked textures on the CPU
     */
    @Override
    public boolean supportsTeamColorMask() {
        return true;
    }

    /**
     * Sets the rectangle the following drawing is limited to, or lifts the limit. Within a drawing begun with a clip of its own
     * ({@link #begin(RenderTarget, int, int, int, int, int, int)}) the rectangle is limited to that clip, and lifting the limit returns to it.
     *
     * @param x      the left coordinate
     * @param y      the top coordinate
     * @param width  the width, or a negative value to draw over the whole target, or the drawing's own clip, again
     * @param height the height
     */
    @Override
    public void setClip(int x, int y, int width, int height) {
        Graphics2D current = this.requireGraphics();
        Rectangle2D bounds = this.drawingClip;

        if (width < 0) {
            current.setClip(bounds);

            return;
        }

        Rectangle2D clip = new Rectangle2D.Float(x * this.scaleX, y * this.scaleY, width * this.scaleX, height * this.scaleY);

        if (bounds != null) {
            clip = clip.createIntersection(bounds);
        }

        current.setClip(clip.isEmpty() ? new Rectangle2D.Float() : clip);
    }

    /**
     * Sets how the following drawing combines with what is drawn below, until the drawing ends; every drawing starts with
     * {@link BlendMode#ALPHA_COVERAGE}.
     * <p>
     * {@link BlendMode#ALPHA_COVERAGE} and {@link BlendMode#ALPHA} draw over, {@link BlendMode#REPLACE} replaces.
     *
     * @param mode the blend mode
     * @throws UnsupportedOperationException if the canvas does not blend in that mode
     */
    @Override
    public void setBlendMode(@NotNull BlendMode mode) {
        Graphics2D current = this.requireGraphics();

        if (mode.equals(BlendMode.ALPHA_COVERAGE) || mode.equals(BlendMode.ALPHA)) {
            current.setComposite(AlphaComposite.SrcOver);
        } else if (mode.equals(BlendMode.REPLACE)) {
            current.setComposite(AlphaComposite.Src);
        } else {
            throw Exceptions.newUnsupportedOperationException("The image canvas does not blend in {0}.", mode);
        }
    }

    /**
     * Uploads an image as an {@link TextureFormat#RGBA8} texture of the canvas's device, sampled as {@link TextureSampling#PICTURE}.
     *
     * @param width  the image width in pixels
     * @param height the image height in pixels
     * @param colors the row-major pixels, top row first, packed {@code 0xAARRGGBB} with straight alpha as the resource model stores them
     * @return the created {@link Texture} instance, closed by the caller
     * @throws IllegalArgumentException if a dimension is not positive or the pixels do not match the dimensions
     */
    @Override
    public @NotNull Texture uploadTexture(int width, int height, int @NotNull [] colors) {
        if (width <= 0 || height <= 0 || colors.length != width * height) {
            throw Exceptions.newIllegalArgumentException("Invalid texture {0}x{1} of {2} pixels", width, height, colors.length);
        }

        ImageTexture texture = this.device.createTexture(width, height, TextureFormat.RGBA8, TextureSampling.PICTURE);

        texture.writeArgb(colors);

        return texture;
    }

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
    @Override
    public void drawTexture(@NotNull Texture texture, float x, float y, float width, float height, int color) {
        this.drawTexture(texture, x, y, width, height, 0, 0, 1, 1, color);
    }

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
    @Override
    public void drawTexture(@NotNull Texture texture, float x, float y, float width, float height,
                            float left, float top, float right, float bottom,
                            int color) {
        this.drawPicture(this.requireTexture(texture).getImage(color), x, y, width, height, left, top, right, bottom);
    }

    /**
     * Draws part of a texture with a team colour added through a mask, for example a unit sprite in its player's colour. The mask is
     * sampled at the texture coordinates of the texture; its red channel ({@code 0} to {@code 1}) weights the team colour. The drawn colour
     * channels are {@code min(texture.rgb + mask.r * team.rgb, 1)}, the drawn alpha is the texture's, and the result is multiplied with the
     * colour. The texture holds the picture with its team coloured parts black, so that one texture and one mask draw the picture in every team
     * colour without a texture per colour.
     * <p>
     * The masked picture is composed on the CPU and kept with the texture per mask, team colour and colour.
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
     */
    @Override
    public void drawTexture(@NotNull Texture texture, @NotNull Texture mask, int teamColor,
                            float x, float y, float width, float height,
                            float left, float top, float right, float bottom,
                            int color) {
        BufferedImage picture = this.requireTexture(texture).getMaskedImage(this.requireTexture(mask), teamColor, color);

        this.drawPicture(picture, x, y, width, height, left, top, right, bottom);
    }

    /**
     * Draws part of a one-byte signed distance field page as a glyph: the texels whose field reaches {@link Canvas#DISTANCE_FIELD_EDGE} in the
     * colour, without a shadow.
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
    @Override
    public void drawDistanceField(@NotNull Texture page,
                                  float x, float y, float width, float height,
                                  float left, float top, float right, float bottom,
                                  int color,
                                  float shadowOffset, float shadowPower) {
        this.drawPicture(this.requireTexture(page).getCoverage(color), x, y, width, height, left, top, right, bottom);
    }

    private void drawPicture(@NotNull BufferedImage picture, float x, float y, float width, float height,
                             float left, float top, float right, float bottom) {
        this.requireGraphics().drawImage(picture, Math.round(x * this.scaleX), Math.round(y * this.scaleY),
                                         Math.round((x + width) * this.scaleX), Math.round((y + height) * this.scaleY),
                                         Math.round(left * picture.getWidth()), Math.round(top * picture.getHeight()),
                                         Math.round(right * picture.getWidth()), Math.round(bottom * picture.getHeight()), null);
    }

    private @NotNull ImageTexture requireTexture(@NotNull Texture texture) {
        if (!(texture instanceof ImageTexture imageTexture) || imageTexture.getDevice() != this.device) {
            throw Exceptions.newIllegalArgumentException("The texture belongs to another device: {0}", texture);
        }

        return imageTexture;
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
    @Override
    public void fillRectangle(float x, float y, float width, float height, int color) {
        Graphics2D current = this.requireGraphics();

        current.setColor(toColor(color));
        current.fill(new Rectangle2D.Float(x * this.scaleX, y * this.scaleY, width * this.scaleX, height * this.scaleY));
    }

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
    @Override
    public void drawRectangle(float x, float y, float width, float height, float thickness, int color) {
        this.fillRectangle(x, y, width, thickness, color);
        this.fillRectangle(x, y + height - thickness, width, thickness, color);
        this.fillRectangle(x, y, thickness, height, color);
        this.fillRectangle(x + width - thickness, y, thickness, height, color);
    }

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
    @Override
    public void drawLine(float sourceX, float sourceY, float destinationX, float destinationY, float thickness, int color) {
        Graphics2D current = this.requireGraphics();

        current.setColor(toColor(color));
        current.setStroke(new BasicStroke(thickness * this.scaleX));
        current.draw(new Line2D.Float(sourceX * this.scaleX, sourceY * this.scaleY, destinationX * this.scaleX, destinationY * this.scaleY));
    }

    /**
     * Fills a convex quadrilateral, for example the screen outline of a diamond cell or of a footprint.
     * <p>
     * The canvas fills every outline as one polygon.
     *
     * @param corners the x and y of the four corners in order around the outline, {@value QuadrilateralUtils#CORNER_VALUES} values
     * @param color   the packed colour
     * @throws IndexOutOfBoundsException if the array is shorter than {@value QuadrilateralUtils#CORNER_VALUES}
     */
    @Override
    public void fillQuadrilateral(float @NotNull [] corners, int color) {
        Graphics2D current = this.requireGraphics();
        Path2D.Float outline = new Path2D.Float();

        outline.moveTo(corners[0] * this.scaleX, corners[1] * this.scaleY);

        for (int index = COORDINATES_PER_CORNER; index < QuadrilateralUtils.CORNER_VALUES; index += COORDINATES_PER_CORNER) {
            outline.lineTo(corners[index] * this.scaleX, corners[index + 1] * this.scaleY);
        }

        outline.closePath();
        current.setColor(toColor(color));
        current.fill(outline);
    }

    /**
     * Submits the pending drawing.
     */
    @Override
    public void end() {
        Graphics2D current = this.requireGraphics();
        ImageTexture texture = this.targetTexture;

        this.graphics      = null;
        this.targetTexture = null;
        current.dispose();

        if (texture != null) {
            texture.invalidate();
        }
    }

    private @NotNull Graphics2D requireGraphics() {
        Graphics2D current = this.graphics;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The image canvas has not begun.");
        }

        return current;
    }


    /**
     * Disposes resources: a Java2D canvas holds none. Closing again does nothing.
     */
    @Override
    public void close() {
        this.graphics = null;
    }
}
