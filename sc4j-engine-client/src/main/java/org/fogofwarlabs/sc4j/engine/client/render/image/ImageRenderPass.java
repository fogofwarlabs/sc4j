package org.fogofwarlabs.sc4j.engine.client.render.image;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.image.BufferedImage;

/**
 * Clears and copies the pictures of a target of an {@link ImageGraphicsDevice}: the {@link RenderPass} of the software device. Its draws run
 * no shader; they check their vertices and program only. The device reuses one pass for every pass it begins.
 */
final class ImageRenderPass implements RenderPass {
    private static final int ARGB_ALPHA_SHIFT = 24;
    private static final int ARGB_RED_SHIFT = 16;
    private static final int ARGB_GREEN_SHIFT = 8;
    private static final float CHANNEL_MAXIMUM = 255.0f;

    private final @NotNull ImageGraphicsDevice device;

    private @Nullable ImageRenderTarget target;
    private @Nullable ShaderProgram program;

    private boolean scissored;
    private int scissorX;
    private int scissorY;
    private int scissorWidth;
    private int scissorHeight;

    /**
     * Creates an {@link ImageRenderPass} instance that has not begun.
     *
     * @param device the device whose passes it runs
     */
    ImageRenderPass(@NotNull ImageGraphicsDevice device) {
        this.device = device;

        this.target  = null;
        this.program = null;

        this.scissored     = false;
        this.scissorX      = 0;
        this.scissorY      = 0;
        this.scissorWidth  = 0;
        this.scissorHeight = 0;
    }

    /**
     * Begins a pass into a target, without a program or scissor.
     *
     * @param target the target of the device
     */
    void begin(@NotNull ImageRenderTarget target) {
        this.target    = target;
        this.program   = null;
        this.scissored = false;
    }

    /**
     * @return the target the pass draws into
     * @throws IllegalStateException if the pass has ended
     */
    @Override
    public @NotNull RenderTarget getTarget() {
        return this.requireTarget();
    }

    /**
     * Sets the rectangle of the target that the drawing coordinates ({@code -1} to {@code 1}) map onto: a software pass draws no vertices.
     *
     * @param x      the left pixel
     * @param y      the top pixel
     * @param width  the width in pixels
     * @param height the height in pixels
     * @throws IllegalStateException if the pass has ended
     */
    @Override
    public void setViewport(int x, int y, int width, int height) {
        this.requireTarget();
    }

    /**
     * Limits the following drawing and clears to a rectangle of the target.
     *
     * @param x      the left pixel
     * @param y      the top pixel
     * @param width  the width in pixels
     * @param height the height in pixels
     * @throws IllegalStateException if the pass has ended
     */
    @Override
    public void setScissor(int x, int y, int width, int height) {
        this.requireTarget();

        this.scissored     = true;
        this.scissorX      = x;
        this.scissorY      = y;
        this.scissorWidth  = width;
        this.scissorHeight = height;
    }

    /**
     * Lifts the limit of {@link #setScissor}.
     *
     * @throws IllegalStateException if the pass has ended
     */
    @Override
    public void clearScissor() {
        this.requireTarget();

        this.scissored = false;
    }

    /**
     * Sets how the following draws combine with the present colors: a software pass draws no vertices.
     *
     * @param mode the blend mode
     * @throws IllegalStateException if the pass has ended
     */
    @Override
    public void setBlendMode(@NotNull BlendMode mode) {
        this.requireTarget();
    }

    /**
     * Sets which channels of a color target the following draws and clears write: a software pass clears every channel.
     *
     * @param colorTarget the color target, {@code 0} for the window
     * @param mask        the written channels ({@link ColorMask})
     * @throws IndexOutOfBoundsException if the color target is outside {@link GraphicsDevice#MAXIMUM_COLOR_TARGETS}
     * @throws IllegalStateException     if the pass has ended
     */
    @Override
    public void setColorMask(int colorTarget, int mask) {
        this.requireTarget();
        ImageRenderTarget.requireColorTargetIndex(colorTarget);
    }

    /**
     * Sets the program of the following draws.
     *
     * @param program the program of this device
     * @throws IllegalArgumentException if the program belongs to another device
     * @throws IllegalStateException    if the pass has ended
     */
    @Override
    public void setProgram(@NotNull ShaderProgram program) {
        this.requireTarget();

        if (!(program instanceof ImageShaderProgram)) {
            throw Exceptions.newIllegalArgumentException("The program belongs to another device: {0}", program);
        }

        this.program = program;
    }

    /**
     * Binds sampled data to a texture unit for the following draws: a software pass checks the unit only.
     *
     * @param unit    the texture unit, from {@code 0} below {@link GraphicsDevice#MAXIMUM_TEXTURE_UNITS}
     * @param texture the texture, texture array or texture buffer of this device, or {@code null} to unbind the unit
     * @throws IndexOutOfBoundsException if the unit is outside the texture units
     * @throws IllegalStateException     if the pass has ended
     */
    @Override
    public void setTexture(int unit, @Nullable SampledTexture texture) {
        this.requireTarget();

        if (unit < 0 || unit >= GraphicsDevice.MAXIMUM_TEXTURE_UNITS) {
            throw Exceptions.newIndexOutOfBoundsException("Texture unit {0} is outside {1}.", unit, GraphicsDevice.MAXIMUM_TEXTURE_UNITS);
        }
    }


    /**
     * Fills a color target with a color within the scissor.
     *
     * @param colorTarget the color target, {@code 0} for the window
     * @param red         the red component, {@code 0} to {@code 1}
     * @param green       the green component
     * @param blue        the blue component
     * @param alpha       the alpha component
     * @throws IndexOutOfBoundsException if the color target is outside {@link GraphicsDevice#MAXIMUM_COLOR_TARGETS} or not set
     * @throws IllegalStateException     if the pass has ended
     */
    @Override
    public void clear(int colorTarget, float red, float green, float blue, float alpha) {
        ImageRenderTarget current = this.requireTarget();
        BufferedImage image = current.getImage(colorTarget);
        int left = this.scissored ? Math.max(0, this.scissorX) : 0;
        int top = this.scissored ? Math.max(0, this.scissorY) : 0;
        int right = this.scissored ? Math.min(image.getWidth(), this.scissorX + this.scissorWidth) : image.getWidth();
        int bottom = this.scissored ? Math.min(image.getHeight(), this.scissorY + this.scissorHeight) : image.getHeight();
        int color = Math.round(alpha * CHANNEL_MAXIMUM) << ARGB_ALPHA_SHIFT | Math.round(red * CHANNEL_MAXIMUM) << ARGB_RED_SHIFT |
                    Math.round(green * CHANNEL_MAXIMUM) << ARGB_GREEN_SHIFT | Math.round(blue * CHANNEL_MAXIMUM);

        for (int row = top; row < bottom; row++) {
            for (int column = left; column < right; column++) {
                image.setRGB(column, row, color);
            }
        }

        current.invalidate(colorTarget);
    }

    /**
     * Draws vertices as triangles, three per triangle, with the program and textures set: a software pass checks the program and the
     * vertices, and draws nothing.
     *
     * @param vertices    the vertex buffer of this device
     * @param firstVertex the first vertex drawn
     * @param vertexCount the number of vertices, a multiple of {@code 3}
     * @throws IllegalStateException     if no program is set or the pass has ended
     * @throws IndexOutOfBoundsException if the vertices are outside the buffer's storage
     */
    @Override
    public void draw(@NotNull VertexBuffer vertices, int firstVertex, int vertexCount) {
        this.requireTarget();

        if (this.program == null) {
            throw Exceptions.newIllegalStateException("The pass draws without a program.");
        }

        if (firstVertex < 0 || firstVertex + vertexCount > vertices.getCapacity()) {
            throw Exceptions.newIndexOutOfBoundsException("Vertices {0} to {1} are outside {2}.", firstVertex, firstVertex + vertexCount,
                                                          vertices.getCapacity());
        }
    }

    /**
     * Copies a rectangle of a color target into a texture, for example to sample what was drawn so far in a later draw of the same pass. The
     * copy keeps the target's row order.
     *
     * @param colorTarget  the color target read, {@code 0} for the window
     * @param sourceX      the left pixel of the target
     * @param sourceY      the top pixel of the target
     * @param destination  the uncompressed texture of this device written
     * @param destinationX the left texel of the texture
     * @param destinationY the top texel of the texture
     * @param width        the width in pixels
     * @param height       the height in pixels
     * @throws IndexOutOfBoundsException if a rectangle is outside its target or texture
     * @throws IllegalArgumentException  if the texture belongs to another device
     * @throws IllegalStateException     if the pass has ended
     */
    @Override
    public void copyToTexture(int colorTarget, int sourceX, int sourceY,
                              @NotNull Texture destination, int destinationX, int destinationY,
                              int width, int height) {
        BufferedImage source = this.requireTarget().getImage(colorTarget);

        if (!(destination instanceof ImageTexture texture) || texture.getDevice() != this.device) {
            throw Exceptions.newIllegalArgumentException("The texture belongs to another device: {0}", destination);
        }

        int[] pixels = source.getRGB(sourceX, sourceY, width, height, null, 0, width);

        texture.getImage().setRGB(destinationX, destinationY, width, height, pixels, 0, width);
        texture.invalidate();
    }


    /**
     * Ends the pass; the device's state is left for the next pass or canvas drawing.
     *
     * @throws IllegalStateException if the pass has ended
     */
    @Override
    public void end() {
        this.requireTarget();

        this.target  = null;
        this.program = null;
        this.device.endPass();
    }

    private @NotNull ImageRenderTarget requireTarget() {
        ImageRenderTarget current = this.target;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The pass has ended.");
        }

        return current;
    }
}
