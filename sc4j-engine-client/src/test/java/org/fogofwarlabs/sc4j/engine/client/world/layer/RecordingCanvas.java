package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;

import java.lang.foreign.MemorySegment;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Records what is drawn on a canvas of a fixed size, without pixels: the kind, colour, blend mode and box of each texture drawing, fill, outline
 * and line, the textures uploaded and released, and the ints last written into each texture's rows. It keeps the blend mode in its saved state
 * and no transform, opacity or clip.
 */
public final class RecordingCanvas implements Canvas {
    private static final int MAXIMUM_TEXTURE_SIZE = 16384;

    private static final @NotNull GraphicsCapabilities CAPABILITIES = new GraphicsCapabilities("Recording canvas",
                                                                                               MAXIMUM_TEXTURE_SIZE, 1,
                                                                                               MAXIMUM_TEXTURE_SIZE, MAXIMUM_TEXTURE_SIZE, 1,
                                                                                               0,
                                                                                               Set.of(TexelFormat.RGBA8), Set.of(), false);

    /**
     * The kinds of recorded drawings.
     */
    public enum Kind {
        TEXTURE,
        FILL,
        OUTLINE,
        LINE
    }

    /**
     * Holds one recorded drawing: its kind, colour, blend mode, whether it is an axis-aligned rectangle and the box around it.
     */
    public static final class Drawing {
        private final @NotNull Kind kind;
        private final int color;
        private final @NotNull BlendMode blendMode;
        private final boolean rectangle;

        private final float left;
        private final float top;
        private final float right;
        private final float bottom;

        private Drawing(@NotNull Kind kind, int color, @NotNull BlendMode blendMode, boolean rectangle,
                        float left, float top, float right, float bottom) {
            this.kind      = kind;
            this.color     = color;
            this.blendMode = blendMode;
            this.rectangle = rectangle;

            this.left   = left;
            this.top    = top;
            this.right  = right;
            this.bottom = bottom;
        }

        /**
         * @return the kind of the drawing
         */
        public @NotNull Kind getKind() {
            return this.kind;
        }

        /**
         * @return the packed colour
         */
        public int getColor() {
            return this.color;
        }

        /**
         * @return the blend mode the drawing was drawn in
         */
        public @NotNull BlendMode getBlendMode() {
            return this.blendMode;
        }

        /**
         * @return {@code true} if the drawing is an axis-aligned rectangle, {@code false} otherwise
         */
        public boolean isRectangle() {
            return this.rectangle;
        }

        /**
         * @return the left edge of the box around the drawing
         */
        public float getLeft() {
            return this.left;
        }

        /**
         * @return the top edge of the box around the drawing
         */
        public float getTop() {
            return this.top;
        }

        /**
         * Checks whether the box around the drawing equals a box.
         *
         * @param left   the left edge
         * @param top    the top edge
         * @param right  the right edge
         * @param bottom the bottom edge
         * @return {@code true} if the boxes are equal, {@code false} otherwise
         */
        public boolean hasBox(float left, float top, float right, float bottom) {
            return this.left == left && this.top == top && this.right == right && this.bottom == bottom;
        }

        /**
         * Checks whether the box around the drawing lies inside a box.
         *
         * @param left   the left edge
         * @param top    the top edge
         * @param right  the right edge
         * @param bottom the bottom edge
         * @return {@code true} if the drawing lies inside the box, {@code false} otherwise
         */
        public boolean isInside(float left, float top, float right, float bottom) {
            return this.left >= left && this.top >= top && this.right <= right && this.bottom <= bottom;
        }
    }

    /**
     * Holds the size of an uploaded texture, the ints last written into its rows and whether it was released.
     */
    private final class RecordedTexture implements Texture {
        private final int width;
        private final int height;
        private final @NotNull TextureLayout layout;

        private @NotNull TextureSampling sampling;
        private final int @NotNull [] writtenRows;
        private boolean closed;

        private RecordedTexture(int width, int height, @NotNull TextureSampling sampling) {
            this.width  = width;
            this.height = height;
            this.layout = StandardTextureLayout.of(TextureSpec.of(width, height, TexelFormat.RGBA8), CAPABILITIES);

            this.sampling    = sampling;
            this.writtenRows = new int[width * height];
            this.closed      = false;
        }

        /**
         * @return the format the texel data comes in
         */
        @Override
        public @NotNull TexelFormat getFormat() {
            return TexelFormat.RGBA8;
        }

        /**
         * @return the width in texels
         */
        @Override
        public int getWidth() {
            return this.width;
        }

        /**
         * @return the height in texels
         */
        @Override
        public int getHeight() {
            return this.height;
        }

        /**
         * @return how the texels are stored
         */
        @Override
        public @NotNull TextureLayout getLayout() {
            return this.layout;
        }

        /**
         * @return the sampling of the texture
         */
        @Override
        public @NotNull TextureSampling getSampling() {
            return this.sampling;
        }

        /**
         * Sets how the texture is sampled.
         *
         * @param sampling the sampling
         * @throws IllegalStateException if the texture is closed
         */
        @Override
        public void setSampling(@NotNull TextureSampling sampling) {
            if (this.closed) {
                throw Exceptions.newIllegalStateException("The texture is closed.");
            }

            this.sampling = sampling;
        }

        /**
         * Ignores the texels: the recorded texture keeps none.
         *
         * @param level  the level
         * @param x      the left texel
         * @param y      the top texel
         * @param width  the width in texels
         * @param height the height in texels
         * @param texels the texels in the stored format, from the segment's start
         */
        @Override
        public void writeLevel(int level, int x, int y, int width, int height, @NotNull MemorySegment texels) {
        }

        /**
         * Keeps the ints of the rows as they are given.
         *
         * @param top    the first row to replace
         * @param bottom the last row to replace
         * @param argb   the whole texture's row-major pixels, top row first
         */
        @Override
        public void writeArgbRows(int top, int bottom, int @NotNull [] argb) {
            System.arraycopy(argb, top * this.width, this.writtenRows, top * this.width, (bottom - top + 1) * this.width);
        }

        /**
         * Disposes resources: records the texture as released. Closing again does nothing.
         */
        @Override
        public void close() {
            if (!this.closed) {
                this.closed = true;

                RecordingCanvas.this.releasedTextures.add(this);
            }
        }
    }

    private final int width;
    private final int height;

    private final @NotNull List<@NotNull Drawing> drawings;
    private final @NotNull List<@NotNull Texture> uploadedTextures;
    private final @NotNull List<@NotNull Texture> releasedTextures;
    private @NotNull BlendMode blendMode;

    /**
     * Creates a {@link RecordingCanvas} instance.
     *
     * @param width  the width of the drawing coordinates
     * @param height the height of the drawing coordinates
     */
    public RecordingCanvas(int width, int height) {
        this.width  = width;
        this.height = height;

        this.drawings         = new ArrayList<>();
        this.uploadedTextures = new ArrayList<>();
        this.releasedTextures = new ArrayList<>();
        this.blendMode        = BlendMode.ALPHA_COVERAGE;
    }

    /**
     * @return the recorded drawings in drawing order
     */
    public @NotNull List<@NotNull Drawing> getDrawings() {
        return this.drawings;
    }

    /**
     * Finds the recorded drawings of a kind.
     *
     * @param kind the kind
     * @return the drawings in drawing order
     */
    public @NotNull List<@NotNull Drawing> findDrawings(@NotNull Kind kind) {
        List<Drawing> found = new ArrayList<>();

        for (Drawing drawing : this.drawings) {
            if (drawing.kind == kind) {
                found.add(drawing);
            }
        }

        return found;
    }

    /**
     * Finds the recorded drawings of a kind and a colour.
     *
     * @param kind  the kind
     * @param color the packed colour
     * @return the drawings in drawing order
     */
    public @NotNull List<@NotNull Drawing> findDrawings(@NotNull Kind kind, int color) {
        List<Drawing> found = new ArrayList<>();

        for (Drawing drawing : this.drawings) {
            if (drawing.kind == kind && drawing.color == color) {
                found.add(drawing);
            }
        }

        return found;
    }

    /**
     * @return the uploaded textures in upload order
     */
    public @NotNull List<@NotNull Texture> getUploadedTextures() {
        return this.uploadedTextures;
    }

    /**
     * Gives the ints last written into the rows of an uploaded texture ({@link Texture#writeArgbRows}), {@code 0} for a texel never written.
     *
     * @param texture the uploaded texture
     * @return a copy of the texture's row-major ints, top row first
     */
    public int @NotNull [] getWrittenRows(@NotNull Texture texture) {
        return ((RecordedTexture) texture).writtenRows.clone();
    }

    /**
     * @return the uploaded textures that were released, in release order
     */
    public @NotNull List<@NotNull Texture> getReleasedTextures() {
        return this.releasedTextures;
    }

    /**
     * Forgets the recorded drawings.
     */
    public void clear() {
        this.drawings.clear();
    }

    /**
     * Begins drawing over the whole window, in window pixel coordinates.
     *
     * @param width  the window framebuffer width in pixels
     * @param height the window framebuffer height in pixels
     */
    @Override
    public void begin(int width, int height) {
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
     * Sets the rectangle the following drawing is limited to, or lifts the limit.
     *
     * @param x      the left coordinate
     * @param y      the top coordinate
     * @param width  the width, or a negative value to lift the limit
     * @param height the height
     */
    @Override
    public void setClip(int x, int y, int width, int height) {
    }

    /**
     * Saves the blend mode, the only drawing state the recording canvas keeps.
     *
     * @return the state whose closing restores the blend mode
     */
    @Override
    public @NotNull CanvasState save() {
        BlendMode saved = this.blendMode;

        return () -> this.blendMode = saved;
    }

    /**
     * Ignores the offset: the recording canvas keeps no transform.
     *
     * @param x the offset across
     * @param y the offset down
     */
    @Override
    public void translate(float x, float y) {
    }

    /**
     * Ignores the factors: the recording canvas keeps no transform.
     *
     * @param x the factor across
     * @param y the factor down
     */
    @Override
    public void scale(float x, float y) {
    }

    /**
     * Ignores the angle: the recording canvas keeps no transform.
     *
     * @param radians the angle in radians
     */
    @Override
    public void rotate(float radians) {
    }

    /**
     * Ignores the transform: the recording canvas keeps no transform.
     *
     * @param transform the transform
     */
    @Override
    public void transform(@NotNull Affine2 transform) {
    }

    /**
     * @return {@code 1}; the recording canvas keeps no opacity
     */
    @Override
    public float getOpacity() {
        return 1;
    }

    /**
     * Ignores the opacity: the recording canvas keeps no opacity.
     *
     * @param opacity the opacity
     */
    @Override
    public void setOpacity(float opacity) {
    }

    /**
     * @return how the following drawing combines with what is drawn below
     */
    @Override
    public @NotNull BlendMode getBlendMode() {
        return this.blendMode;
    }

    /**
     * Sets how the following drawing combines with what is drawn below.
     *
     * @param mode the blend mode
     */
    @Override
    public void setBlendMode(@NotNull BlendMode mode) {
        this.blendMode = mode;
    }

    /**
     * Records an uploaded texture of the image's size, without its pixels.
     *
     * @param width    the image width in pixels
     * @param height   the image height in pixels
     * @param colors   the row-major pixels, top row first, packed {@code 0xAARRGGBB} with straight alpha
     * @param sampling how the texture is sampled
     * @return the created {@link Texture} instance, recorded as released once it is closed
     */
    @Override
    public @NotNull Texture uploadTexture(int width, int height, int @NotNull [] colors, @NotNull TextureSampling sampling) {
        Texture texture = new RecordedTexture(width, height, sampling);

        this.uploadedTextures.add(texture);

        return texture;
    }

    /**
     * Draws a whole texture into a rectangle.
     *
     * @param texture the texture of this canvas
     * @param x       the left coordinate
     * @param y       the top coordinate
     * @param width   the drawn width
     * @param height  the drawn height
     * @param color   the packed colour multiplied with the texture
     */
    @Override
    public void drawTexture(@NotNull Texture texture, float x, float y, float width, float height, int color) {
        this.record(Kind.TEXTURE, color, true, x, y, x + width, y + height);
    }

    /**
     * Draws part of a texture into a rectangle.
     *
     * @param texture the texture of this canvas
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
        this.record(Kind.TEXTURE, color, true, x, y, x + width, y + height);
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
        this.record(Kind.FILL, color, true, x, y, x + width, y + height);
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
        this.record(Kind.OUTLINE, color, true, x, y, x + width, y + height);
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
        this.record(Kind.LINE, color, false, Math.min(sourceX, destinationX), Math.min(sourceY, destinationY), Math.max(sourceX, destinationX),
                    Math.max(sourceY, destinationY));
    }

    /**
     * Fills a convex quadrilateral, recorded as one fill.
     *
     * @param corners the x and y of the four corners in order around the outline, {@value QuadrilateralUtils#CORNER_VALUES} values
     * @param color   the packed colour
     */
    @Override
    public void fillQuadrilateral(float @NotNull [] corners, int color) {
        this.record(Kind.FILL, color, QuadrilateralUtils.isRectangle(corners), QuadrilateralUtils.getLeft(corners),
                    QuadrilateralUtils.getTop(corners), QuadrilateralUtils.getRight(corners), QuadrilateralUtils.getBottom(corners));
    }

    /**
     * Draws the outline of a quadrilateral, recorded as one outline.
     *
     * @param corners   the x and y of the four corners in order around the outline, {@value QuadrilateralUtils#CORNER_VALUES} values
     * @param thickness the line thickness
     * @param color     the packed colour
     */
    @Override
    public void drawQuadrilateral(float @NotNull [] corners, float thickness, int color) {
        this.record(Kind.OUTLINE, color, QuadrilateralUtils.isRectangle(corners), QuadrilateralUtils.getLeft(corners),
                    QuadrilateralUtils.getTop(corners), QuadrilateralUtils.getRight(corners), QuadrilateralUtils.getBottom(corners));
    }

    /**
     * Submits the pending drawing.
     */
    @Override
    public void end() {
    }

    /**
     * Records a drawing in the present blend mode.
     */
    private void record(@NotNull Kind kind, int color, boolean rectangle, float left, float top, float right, float bottom) {
        this.drawings.add(new Drawing(kind, color, this.blendMode, rectangle, left, top, right, bottom));
    }
}
