package org.fogofwarlabs.sc4j.engine.client.render.image;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.material.*;
import org.fogofwarlabs.sc4j.engine.client.render.sprite.PaletteTexture;
import org.fogofwarlabs.sc4j.engine.client.render.sprite.SpriteDraw;
import org.fogofwarlabs.sc4j.engine.client.render.sprite.SpritePlacement;
import org.fogofwarlabs.sc4j.engine.client.render.upload.SheetTextures;
import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerRole;
import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerRoles;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteLayout;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/**
 * Draws into pictures in memory with Java2D: the {@link Canvas} of an {@link ImageGraphicsDevice}. Drawing has no antialiasing and textures
 * are sampled nearest-neighbour. The device's window picture is the framebuffer; drawing begun on a render target draws into the picture of
 * its colour target {@code 0}.
 * <p>
 * A texture drawn with a colour other than opaque white is multiplied with it channel by channel, alpha included; the tinted copy is made
 * once per colour and kept with the texture. A sprite's passes are composed on the CPU at each draw ({@link #drawSprite}). A distance field
 * glyph draws the texels whose field reaches {@link Canvas#DISTANCE_FIELD_EDGE} in its colour, without a shadow.
 * <p>
 * The transform passes to Java2D. {@link BlendMode#ALPHA_COVERAGE} and {@link BlendMode#ALPHA} draw over and {@link BlendMode#REPLACE}
 * replaces, with the opacity as the extra alpha of Java2D; every other blend mode is composed on the CPU by its factors.
 */
public final class ImageCanvas implements DeviceCanvas {
    private static final int OPAQUE_BLACK = 0x000000FF;

    private static final int RGBA_RED_SHIFT = 24;
    private static final int RGBA_GREEN_SHIFT = 16;
    private static final int RGBA_BLUE_SHIFT = 8;
    private static final int CHANNEL_MASK = 0xFF;

    private static final int ARGB_ALPHA_SHIFT = 24;
    private static final int ARGB_RED_SHIFT = 16;
    private static final int ARGB_ALPHA_MASK = 0xFF000000;
    private static final int OPAQUE_WHITE_RGB = 0xFFFFFF;

    private static final int COORDINATES_PER_CORNER = 2;

    /**
     * Holds a drawing state saved by {@link #save}, reused by later saves once closed.
     */
    private final class SavedState implements CanvasState {
        private final int depth;
        private final @NotNull Affine2 transform;

        private boolean open;

        private float opacity;
        private @NotNull BlendMode blendMode;
        private @Nullable Rectangle2D clip;

        private SavedState(int depth) {
            this.depth     = depth;
            this.transform = new Affine2();

            this.open = false;

            this.opacity   = 1;
            this.blendMode = BlendMode.ALPHA_COVERAGE;
            this.clip      = null;
        }

        /**
         * Restores the transform, the opacity, the blend mode and the clip of the canvas to those at the save; the states saved after this one
         * are closed with it. Closing a closed state, or a state of a drawing that ended, does nothing until a later save returns the state
         * again; closing it then closes that save.
         */
        @Override
        public void close() {
            ImageCanvas.this.restore(this);
        }
    }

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

    private final float @NotNull [] corners;
    private final float @NotNull [] coordinates;

    private final @NotNull Affine2 transform;
    private float opacity;
    private @NotNull BlendMode blendMode;
    private @Nullable Rectangle2D clip;

    private final @NotNull List<@NotNull SavedState> savedStates;
    private int savedCount;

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

        this.corners     = new float[QuadrilateralUtils.CORNER_VALUES];
        this.coordinates = new float[SpritePlacement.COORDINATE_VALUES];

        this.transform = new Affine2();
        this.opacity   = 1;
        this.blendMode = BlendMode.ALPHA_COVERAGE;
        this.clip      = null;

        this.savedStates = new ArrayList<>();
        this.savedCount  = 0;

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
     * The drawing coordinates are the window picture's pixels; the given size is ignored and drawing outside the picture is cut off.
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
     * Begins drawing over the whole window as {@link #begin(int, int)} does, limited to a clip rectangle for the whole drawing.
     * {@link #setClip} limits the drawing within that rectangle, and a lifted clip returns to it. No clip set before the drawing applies.
     *
     * @param width      the window framebuffer width in pixels
     * @param height     the window framebuffer height in pixels
     * @param clipX      the left coordinate of the drawing's clip
     * @param clipY      the top coordinate of the drawing's clip
     * @param clipWidth  the width of the drawing's clip, a negative width counting as none
     * @param clipHeight the height of the drawing's clip, a negative height counting as none
     */
    @Override
    public void begin(int width, int height, int clipX, int clipY, int clipWidth, int clipHeight) {
        this.begin(width, height);
        this.setDrawingClip(clipX, clipY, clipWidth, clipHeight);
    }

    /**
     * Begins drawing over the whole window in the logical units of an interface surface; {@link #getWidth} and {@link #getHeight} return its
     * logical size.
     * <p>
     * The surface's logical area maps onto the whole window picture.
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
     * Begins drawing into colour target {@code 0} of a render target; drawing coordinates of {@code coordinateWidth} by
     * {@code coordinateHeight} map onto the whole target.
     *
     * @param target           the target, of the canvas's device
     * @param coordinateWidth  the drawing coordinates' width
     * @param coordinateHeight the drawing coordinates' height
     * @throws IllegalArgumentException if the target belongs to another device or has no colour target {@code 0}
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

        if (!(target.findColorTarget(0) instanceof ImageTexture texture) || texture.getDevice() != this.device) {
            throw Exceptions.newIllegalArgumentException("The target has no color target 0 of this device: {0}", target);
        }

        BufferedImage image = texture.getImage();

        this.begin(image, texture, coordinateWidth, coordinateHeight,
                   image.getWidth() / (float) coordinateWidth, image.getHeight() / (float) coordinateHeight);
    }

    /**
     * Begins drawing into a render target as {@link #begin(RenderTarget, int, int)} does, limited to a clip rectangle for the whole drawing.
     * {@link #setClip} limits the drawing within that rectangle, and a lifted clip returns to it. No clip set before the drawing applies.
     *
     * @param target           the target, of the canvas's device
     * @param coordinateWidth  the drawing coordinates' width
     * @param coordinateHeight the drawing coordinates' height
     * @param clipX            the left coordinate of the drawing's clip
     * @param clipY            the top coordinate of the drawing's clip
     * @param clipWidth        the width of the drawing's clip, a negative width counting as none
     * @param clipHeight       the height of the drawing's clip, a negative height counting as none
     * @throws IllegalArgumentException if the target belongs to another device or has no colour target {@code 0}
     */
    @Override
    public void begin(@NotNull RenderTarget target, int coordinateWidth, int coordinateHeight, int clipX, int clipY, int clipWidth, int clipHeight) {
        this.begin(target, coordinateWidth, coordinateHeight);
        this.setDrawingClip(clipX, clipY, clipWidth, clipHeight);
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

        this.resetState();
    }

    /**
     * Sets the clip of the current drawing to a rectangle of drawing coordinates; every clip set in the drawing is limited to it.
     */
    private void setDrawingClip(int clipX, int clipY, int clipWidth, int clipHeight) {
        Rectangle2D clip = new Rectangle2D.Float(clipX * this.scaleX, clipY * this.scaleY,
                                                 Math.max(0, clipWidth) * this.scaleX, Math.max(0, clipHeight) * this.scaleY);

        this.drawingClip = clip;
        this.applyPixelClip(clip);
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
     * Returns the framebuffer pixels one drawing unit covers across in the current drawing, whatever the transform.
     *
     * @return the pixels per drawing unit across
     */
    @Override
    public float getPixelScaleX() {
        return this.scaleX;
    }

    /**
     * Returns the framebuffer pixels one drawing unit covers down in the current drawing, whatever the transform.
     *
     * @return the pixels per drawing unit down
     */
    @Override
    public float getPixelScaleY() {
        return this.scaleY;
    }

    /**
     * Returns whether the canvas draws a material's passes ({@link #drawSprite}); a canvas that does not draws the first material of the
     * material's fallbacks that it draws ({@link StandardMaterials#findDrawn}).
     *
     * @param material the material
     * @return {@code true} if every pass of the material is a standard pass, {@code false} otherwise
     */
    @Override
    public boolean supportsMaterial(@NotNull SpriteMaterial material) {
        for (MaterialPass pass : material.getPasses()) {
            if (!(pass instanceof StandardPass)) {
                return false;
            }
        }

        return true;
    }

    /**
     * @return the opacity of the following drawing, {@code 0} to {@code 1}
     */
    @Override
    public float getOpacity() {
        return this.opacity;
    }

    /**
     * @return how the following drawing combines with what is drawn below
     */
    @Override
    public @NotNull BlendMode getBlendMode() {
        return this.blendMode;
    }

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
    @Override
    public void setClip(int x, int y, int width, int height) {
        Rectangle2D bounds = this.drawingClip;

        this.requireGraphics();

        if (width < 0) {
            this.clip = null;
            this.applyPixelClip(bounds);

            return;
        }

        Rectangle2D clip = new Rectangle2D.Float(x * this.scaleX, y * this.scaleY, width * this.scaleX, height * this.scaleY);

        if (!this.transform.isIdentity()) {
            clip = this.createPixelTransform().createTransformedShape(clip).getBounds2D();
        }

        if (bounds != null) {
            clip = clip.createIntersection(bounds);
        }

        Rectangle2D applied = clip.isEmpty() ? new Rectangle2D.Float() : clip;

        this.clip = applied;
        this.applyPixelClip(applied);
    }

    /**
     * Sets the clip of the Java2D graphics to a rectangle of window or target pixels, or lifts it, whatever the transform.
     */
    private void applyPixelClip(@Nullable Rectangle2D clip) {
        Graphics2D current = this.requireGraphics();

        if (this.transform.isIdentity()) {
            current.setClip(clip);

            return;
        }

        AffineTransform drawn = current.getTransform();

        current.setTransform(new AffineTransform());
        current.setClip(clip);
        current.setTransform(drawn);
    }

    /**
     * Saves the transform, the opacity, the blend mode and the clip of the current drawing; closing the returned state restores them. Ending
     * the drawing drops the saved states. A later save may return a closed or dropped state again; closing it then closes that save.
     *
     * @return the saved state
     */
    @Override
    public @NotNull CanvasState save() {
        this.requireGraphics();

        if (this.savedCount == this.savedStates.size()) {
            this.savedStates.add(new SavedState(this.savedCount));
        }

        SavedState state = this.savedStates.get(this.savedCount);

        this.savedCount++;

        state.transform.set(this.transform);

        state.open      = true;
        state.opacity   = this.opacity;
        state.blendMode = this.blendMode;
        state.clip      = this.clip;

        return state;
    }

    private void restore(@NotNull SavedState state) {
        if (!state.open) {
            return;
        }

        for (int depth = state.depth; depth < this.savedCount; depth++) {
            this.savedStates.get(depth).open = false;
        }

        this.savedCount = state.depth;

        this.transform.set(state.transform);
        this.applyTransform();

        this.opacity   = state.opacity;
        this.blendMode = state.blendMode;
        this.clip      = state.clip;

        this.applyComposite();

        Rectangle2D restored = state.clip;

        this.applyPixelClip(restored != null ? restored : this.drawingClip);
    }

    /**
     * Marks the saved states closed and drops them, and sets the identity transform, full opacity, {@link BlendMode#ALPHA_COVERAGE} and no clip
     * of the drawing's own; the graphics are not changed.
     */
    private void resetState() {
        for (int depth = 0; depth < this.savedCount; depth++) {
            this.savedStates.get(depth).open = false;
        }

        this.savedCount = 0;

        this.transform.setToIdentity();

        this.opacity   = 1;
        this.blendMode = BlendMode.ALPHA_COVERAGE;
        this.clip      = null;
    }

    /**
     * Moves the coordinates of the following drawing by an offset before the present transform.
     *
     * @param x the offset across
     * @param y the offset down
     */
    @Override
    public void translate(float x, float y) {
        this.transform.translate(x, y);
        this.applyTransform();
    }

    /**
     * Scales the coordinates of the following drawing about the origin before the present transform.
     *
     * @param x the factor across
     * @param y the factor down
     */
    @Override
    public void scale(float x, float y) {
        this.transform.scale(x, y);
        this.applyTransform();
    }

    /**
     * Rotates the coordinates of the following drawing about the origin before the present transform; a positive angle turns clockwise.
     *
     * @param radians the angle in radians
     */
    @Override
    public void rotate(float radians) {
        this.transform.rotate(radians);
        this.applyTransform();
    }

    /**
     * Applies a transform to the coordinates of the following drawing before the present transform ({@link Affine2#concatenate}).
     *
     * @param transform the transform, read at the call
     */
    @Override
    public void transform(@NotNull Affine2 transform) {
        this.transform.concatenate(transform);
        this.applyTransform();
    }

    /**
     * Sets the transform of the Java2D graphics: the canvas transform in window or target pixels, which the drawing calls reach already scaled
     * from drawing units.
     */
    private void applyTransform() {
        this.requireGraphics().setTransform(this.createPixelTransform());
    }

    private @NotNull AffineTransform createPixelTransform() {
        Affine2 drawn = this.transform;

        return new AffineTransform(drawn.getScaleX(), drawn.getShearY() * this.scaleY / this.scaleX,
                                   drawn.getShearX() * this.scaleX / this.scaleY, drawn.getScaleY(),
                                   drawn.getTranslateX() * this.scaleX, drawn.getTranslateY() * this.scaleY);
    }

    /**
     * Sets the opacity of the following drawing, until the drawing ends: the drawn alpha is multiplied by it, and under a blend mode that takes
     * the drawn colour channels whole ({@link BlendFactor#ONE}, as {@link BlendMode#PREMULTIPLIED}) the colour channels too.
     *
     * @param opacity the opacity, {@code 0} to {@code 1}
     * @throws IllegalArgumentException if the opacity is outside {@code 0} to {@code 1}
     */
    @Override
    public void setOpacity(float opacity) {
        if (!(opacity >= 0 && opacity <= 1)) {
            throw Exceptions.newIllegalArgumentException("Invalid opacity: {0}", opacity);
        }

        this.requireGraphics();

        this.opacity = opacity;
        this.applyComposite();
    }

    /**
     * Sets how the following drawing combines with what is drawn below, until the drawing ends; every drawing starts with
     * {@link BlendMode#ALPHA_COVERAGE}.
     * <p>
     * The canvas draws in every blend mode.
     *
     * @param mode the blend mode
     */
    @Override
    public void setBlendMode(@NotNull BlendMode mode) {
        this.requireGraphics();

        this.blendMode = mode;
        this.applyComposite();
    }

    /**
     * Sets the composite of the Java2D graphics for the blend mode and the opacity.
     */
    private void applyComposite() {
        BlendMode mode = this.blendMode;
        float drawnOpacity = this.opacity;
        Composite composite;

        if (mode.equals(BlendMode.ALPHA_COVERAGE) || mode.equals(BlendMode.ALPHA)) {
            composite = drawnOpacity == 1 ? AlphaComposite.SrcOver : AlphaComposite.SrcOver.derive(drawnOpacity);
        } else if (mode.equals(BlendMode.REPLACE)) {
            composite = drawnOpacity == 1 ? AlphaComposite.Src : AlphaComposite.Src.derive(drawnOpacity);
        } else {
            composite = new BlendComposite(mode, drawnOpacity);
        }

        this.requireGraphics().setComposite(composite);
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
    @Override
    public @NotNull Texture uploadTexture(int width, int height, int @NotNull [] colors, @NotNull TextureSampling sampling) {
        if (width <= 0 || height <= 0 || colors.length != width * height) {
            throw Exceptions.newIllegalArgumentException("Invalid texture {0}x{1} of {2} pixels", width, height, colors.length);
        }

        ImageTexture texture = this.device.createTexture(width, height, TexelFormat.RGBA8, sampling);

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
     * Draws part of a layer of a texture array into a rectangle, as {@link #drawTexture} draws part of a texture.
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
     * @throws IllegalArgumentException  if the array belongs to another device
     * @throws IndexOutOfBoundsException if the layer is outside the array
     */
    @Override
    public void drawTextureLayer(@NotNull TextureArray array, int layer, float x, float y, float width, float height,
                                 float left, float top, float right, float bottom,
                                 int color) {
        if (!(array instanceof ImageTextureArray imageArray) || imageArray.getDevice() != this.device) {
            throw Exceptions.newIllegalArgumentException("The texture array belongs to another device: {0}", array);
        }

        this.drawPicture(imageArray.getLayerTexture(layer).getImage(color), x, y, width, height, left, top, right, bottom);
    }

    /**
     * Draws a frame of a sprite sheet's textures with the draw's material ({@link SpriteDraw}): the passes of the draw's stage, or every pass in
     * order without a stage, each with its blend mode, after which the canvas blends as before. A pass whose layer the textures lack samples the
     * default colour of the material's optional slot of the layer's role ({@link MaterialSlot}) and is left out for a required slot. Draws of
     * the same pass, textures and blend mode are batched; the order of the draws is kept.
     * <p>
     * Each pass is composed on the CPU over the drawn texels at the colour layer's resolution, sampling the other layers at the nearest texel,
     * and drawn over the quad with straight alpha and the opacity; a {@link TeamColorRule#ADD} pass is composed as
     * {@link TeamColorRule#composeArgb} does.
     *
     * @param draw the draw, its textures of the canvas's device
     * @throws IllegalStateException    if the draw has no textures
     * @throws IllegalArgumentException if a texture belongs to another device
     */
    @Override
    public void drawSprite(@NotNull SpriteDraw draw) {
        SheetTextures textures = draw.getTextures();
        SpriteLayout layout = textures.getLayout();
        DrawStage stage = draw.findStage();

        if (!(textures.findTexture(LayerRoles.COLOR) instanceof Texture color)) {
            return;
        }

        SpritePlacement.place(layout, draw.getFrame(), draw, this.corners);
        SpritePlacement.placeTexture(layout, draw.getFrame(), draw, this.coordinates);

        ImageTexture colorTexture = this.requireTexture(color);
        int textureWidth = colorTexture.getWidth();
        int textureHeight = colorTexture.getHeight();
        int left = Math.round(this.coordinates[0] * textureWidth);
        int top = Math.round(this.coordinates[1] * textureHeight);
        int width = Math.round(this.coordinates[2] * textureWidth) - left;
        int height = Math.round(this.coordinates[3] * textureHeight) - top;

        if (width <= 0 || height <= 0) {
            return;
        }

        Graphics2D current = this.requireGraphics();
        Composite composite = current.getComposite();

        current.setComposite(this.opacity == 1 ? AlphaComposite.SrcOver : AlphaComposite.SrcOver.derive(this.opacity));

        for (MaterialPass pass : draw.getMaterial().getPasses()) {
            if (stage != null && pass.getStage() != stage || !(pass instanceof StandardPass standard)) {
                continue;
            }

            BufferedImage picture = this.composeSprite(standard, draw, textures, colorTexture, left, top, width, height);
            boolean shadow = standard.getKind() == StandardPass.Kind.SHADOW || standard.getKind() == StandardPass.Kind.SILHOUETTE;

            if (picture != null) {
                this.drawQuad(picture, shadow ? draw.getShadowOffsetX() : 0, shadow ? draw.getShadowOffsetY() : 0);
            }
        }

        current.setComposite(composite);
    }

    /**
     * Composes the texels of one pass over a rectangle of the colour layer; a layer the pass samples without texture reads the default colour of
     * the material's optional slot of its role, and without such a slot the method returns {@code null}.
     */
    private @Nullable BufferedImage composeSprite(@NotNull StandardPass pass, @NotNull SpriteDraw draw, @NotNull SheetTextures textures,
                                                  @NotNull ImageTexture color, int left, int top, int width, int height) {
        BufferedImage colorImage = color.getImage(SpriteDraw.OPAQUE_WHITE);
        BufferedImage sampled = null;
        int defaultValue = 0;
        BufferedImage paletteImage = null;
        PaletteTexture palette = draw.findPalette();
        TeamColorRule rule = pass.findTeamColorRule();
        StandardPass.Kind kind = pass.getKind();

        if (kind == StandardPass.Kind.TEAM_COLOR || kind == StandardPass.Kind.SHADOW) {
            LayerRole role = kind == StandardPass.Kind.SHADOW ? LayerRoles.SHADOW : LayerRoles.TEAM_MASK;
            MaterialSlot slot = draw.getMaterial().findSlot(role);

            if (textures.findTexture(role) instanceof Texture scalar) {
                sampled = this.requireTexture(scalar).getImage(SpriteDraw.OPAQUE_WHITE);
            } else if (slot != null && !slot.isRequired()) {
                defaultValue = slot.getDefaultArgb() >>> ARGB_RED_SHIFT & CHANNEL_MASK;
            } else {
                return null;
            }
        }

        if (palette != null && color.getFormat() == TexelFormat.R8) {
            paletteImage = this.requireTexture(palette.getTexture()).getImage(SpriteDraw.OPAQUE_WHITE);
        }

        int[] pixels = new int[width * height];
        int tint = kind == StandardPass.Kind.SHADOW || kind == StandardPass.Kind.SILHOUETTE ? draw.getShadowColor() : draw.getTint();
        int teamColor = draw.getTeamColor() >>> RGBA_BLUE_SHIFT;

        for (int row = 0; row < height; row++) {
            for (int column = 0; column < width; column++) {
                int texelX = left + column;
                int texelY = top + row;
                int pixel = colorImage.getRGB(texelX, texelY);

                if (paletteImage != null) {
                    pixel = paletteImage.getRGB(pixel >>> ARGB_RED_SHIFT & CHANNEL_MASK, 0);
                }

                int value = defaultValue;

                if (sampled != null) {
                    value = sampled.getRGB(texelX * sampled.getWidth() / color.getWidth(), texelY * sampled.getHeight() / color.getHeight())
                            >>> ARGB_RED_SHIFT & CHANNEL_MASK;
                }

                pixels[row * width + column] = switch (kind) {
                    case COLOR -> pixel;
                    case TEAM_COLOR -> rule != null ? rule.composeArgb(pixel, value, teamColor) : pixel;
                    case SHADOW -> value << ARGB_ALPHA_SHIFT | OPAQUE_WHITE_RGB;
                    case SILHOUETTE -> pixel & ARGB_ALPHA_MASK | OPAQUE_WHITE_RGB;
                };
            }
        }

        BufferedImage picture = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);

        picture.setRGB(0, 0, width, height, pixels, 0, width);

        return tint == SpriteDraw.OPAQUE_WHITE ? picture : ImageTexture.tint(picture, tint);
    }

    /**
     * Draws a composed picture over the placed quad, moved by an offset: as a rectangle, mirrored if its corners are, or through a transform
     * for a rotated quad.
     */
    private void drawQuad(@NotNull BufferedImage picture, float offsetX, float offsetY) {
        float[] quad = this.corners;
        Graphics2D current = this.requireGraphics();

        if (QuadrilateralUtils.isRectangle(quad)) {
            current.drawImage(picture, Math.round((quad[0] + offsetX) * this.scaleX), Math.round((quad[1] + offsetY) * this.scaleY),
                              Math.round((quad[4] + offsetX) * this.scaleX), Math.round((quad[5] + offsetY) * this.scaleY),
                              0, 0, picture.getWidth(), picture.getHeight(), null);

            return;
        }

        float originX = (quad[0] + offsetX) * this.scaleX;
        float originY = (quad[1] + offsetY) * this.scaleY;
        AffineTransform transform = new AffineTransform((quad[2] - quad[0]) * this.scaleX / picture.getWidth(),
                                                        (quad[3] - quad[1]) * this.scaleY / picture.getWidth(),
                                                        (quad[6] - quad[0]) * this.scaleX / picture.getHeight(),
                                                        (quad[7] - quad[1]) * this.scaleY / picture.getHeight(),
                                                        originX, originY);

        current.drawImage(picture, transform, null);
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
     * Fills a convex quadrilateral.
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

        this.resetState();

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
