package org.fogofwarlabs.sc4j.engine.client.lwjgl.gl;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Draws a renderer's own geometry on the OpenGL device: the {@link RenderPass} of the OpenGL device, one object reused for every pass. State
 * calls go to OpenGL at once; the program with its changed uniforms and the textures are bound at each draw, so uploads between draws (which
 * bind on unit {@code 0}) do not disturb them. Rectangles are flipped from top-down rows to the framebuffer's bottom-up rows.
 */
final class GlRenderPass implements RenderPass {
    private static final int RGBA_COMPONENTS = 4;

    private final @Nullable SampledTexture @NotNull [] textures;
    private final float @NotNull [] clearColor;

    private @Nullable GlRenderTarget target;
    private @Nullable GlShaderProgram program;

    /**
     * Creates a {@link GlRenderPass} instance that draws nothing until it begins.
     */
    GlRenderPass() {
        this.textures   = new SampledTexture[GraphicsDevice.MAXIMUM_TEXTURE_UNITS];
        this.clearColor = new float[RGBA_COMPONENTS];

        this.target  = null;
        this.program = null;
    }

    /**
     * @return the target the pass draws into
     */
    @Override
    public @NotNull GlRenderTarget getTarget() {
        return this.requireTarget();
    }

    /**
     * @return {@code true} if the pass draws into a target, {@code false} otherwise
     */
    boolean isActive() {
        return this.target != null;
    }

    /**
     * Sets the rectangle of the target that the drawing coordinates ({@code -1} to {@code 1}) map onto.
     *
     * @param x      the left pixel
     * @param y      the top pixel
     * @param width  the width in pixels
     * @param height the height in pixels
     */
    @Override
    public void setViewport(int x, int y, int width, int height) {
        glViewport(x, this.requireTarget().getHeight() - y - height, width, height);
    }

    /**
     * Limits the following drawing and clears to a rectangle of the target.
     *
     * @param x      the left pixel
     * @param y      the top pixel
     * @param width  the width in pixels
     * @param height the height in pixels
     */
    @Override
    public void setScissor(int x, int y, int width, int height) {
        int targetHeight = this.requireTarget().getHeight();

        glEnable(GL_SCISSOR_TEST);
        glScissor(x, targetHeight - y - height, width, height);
    }

    /**
     * Lifts the limit of {@link #setScissor}.
     */
    @Override
    public void clearScissor() {
        this.requireTarget();

        glDisable(GL_SCISSOR_TEST);
    }

    /**
     * Sets how the following draws combine with the present colors.
     *
     * @param mode the blend mode
     */
    @Override
    public void setBlendMode(@NotNull BlendMode mode) {
        this.requireTarget();

        applyBlendMode(mode);
    }

    /**
     * Applies a blend mode to the context.
     *
     * @param mode the blend mode
     */
    static void applyBlendMode(@NotNull BlendMode mode) {
        if (!mode.isEnabled()) {
            glDisable(GL_BLEND);

            return;
        }

        glEnable(GL_BLEND);
        glBlendFuncSeparate(GlFormatUtils.toBlendFactor(mode.getSourceColor()), GlFormatUtils.toBlendFactor(mode.getDestinationColor()),
                            GlFormatUtils.toBlendFactor(mode.getSourceAlpha()), GlFormatUtils.toBlendFactor(mode.getDestinationAlpha()));
    }

    /**
     * Sets which channels of a color target the following draws and clears write.
     *
     * @param colorTarget the color target, {@code 0} for the window
     * @param mask        the written channels ({@link ColorMask})
     * @throws IndexOutOfBoundsException if the color target is outside {@link GraphicsDevice#MAXIMUM_COLOR_TARGETS}
     */
    @Override
    public void setColorMask(int colorTarget, int mask) {
        this.requireTarget();
        requireColorTarget(colorTarget);

        glColorMaski(colorTarget,
                     (mask & ColorMask.RED) != 0, (mask & ColorMask.GREEN) != 0, (mask & ColorMask.BLUE) != 0, (mask & ColorMask.ALPHA) != 0);
    }

    /**
     * Sets the program of the following draws.
     *
     * @param program the program of this device or of a context sharing its objects
     * @throws IllegalArgumentException if the program is not an OpenGL program
     */
    @Override
    public void setProgram(@NotNull ShaderProgram program) {
        this.requireTarget();

        if (!(program instanceof GlShaderProgram glProgram)) {
            throw Exceptions.newIllegalArgumentException("The program belongs to another device: {0}", program);
        }

        this.program = glProgram;
    }

    /**
     * Binds sampled data to a texture unit for the following draws; the program reads it through a sampler uniform holding the unit.
     *
     * @param unit    the texture unit, from {@code 0} below {@link GraphicsDevice#MAXIMUM_TEXTURE_UNITS}
     * @param texture the texture, texture array or texture buffer of this device, or {@code null} to unbind the unit
     * @throws IndexOutOfBoundsException if the unit is outside the texture units
     * @throws IllegalArgumentException  if the texture is not of the OpenGL device
     */
    @Override
    public void setTexture(int unit, @Nullable SampledTexture texture) {
        this.requireTarget();

        if (unit < 0 || unit >= this.textures.length) {
            throw Exceptions.newIndexOutOfBoundsException("Texture unit {0} is outside {1}.", unit, this.textures.length);
        }

        if (texture != null && !(texture instanceof GlTexture) && !(texture instanceof GlTextureArray) && !(texture instanceof GlTextureBuffer)) {
            throw Exceptions.newIllegalArgumentException("The texture belongs to another device: {0}", texture);
        }

        this.textures[unit] = texture;
    }


    /**
     * Fills a color target with a color within the scissor and the color mask.
     *
     * @param colorTarget the color target, {@code 0} for the window
     * @param red         the red component, {@code 0} to {@code 1}
     * @param green       the green component
     * @param blue        the blue component
     * @param alpha       the alpha component
     * @throws IndexOutOfBoundsException if the color target is outside {@link GraphicsDevice#MAXIMUM_COLOR_TARGETS}
     */
    @Override
    public void clear(int colorTarget, float red, float green, float blue, float alpha) {
        this.requireTarget();
        requireColorTarget(colorTarget);

        this.clearColor[0] = red;
        this.clearColor[1] = green;
        this.clearColor[2] = blue;
        this.clearColor[3] = alpha;

        glClearBufferfv(GL_COLOR, colorTarget, this.clearColor);
    }

    /**
     * Draws vertices as triangles, three per triangle, with the program and textures set.
     *
     * @param vertices    the vertex buffer of this device
     * @param firstVertex the first vertex drawn
     * @param vertexCount the number of vertices, a multiple of {@code 3}
     * @throws IllegalStateException     if no program is set
     * @throws IndexOutOfBoundsException if the vertices are outside the buffer's storage
     * @throws IllegalArgumentException  if the buffer is not of the OpenGL device
     */
    @Override
    public void draw(@NotNull VertexBuffer vertices, int firstVertex, int vertexCount) {
        this.requireTarget();

        GlShaderProgram current = this.program;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The pass draws without a program.");
        }

        if (!(vertices instanceof GlVertexBuffer buffer)) {
            throw Exceptions.newIllegalArgumentException("The vertex buffer belongs to another device: {0}", vertices);
        }

        if (firstVertex < 0 || vertexCount < 0 || firstVertex + vertexCount > buffer.getCapacity()) {
            throw Exceptions.newIndexOutOfBoundsException("Vertices {0} to {1} are outside {2}.", firstVertex, firstVertex + vertexCount,
                                                          buffer.getCapacity());
        }

        current.use();

        for (int unit = 0; unit < this.textures.length; unit++) {
            SampledTexture texture = this.textures[unit];

            if (texture != null) {
                glActiveTexture(GL_TEXTURE0 + unit);
                bindTexture(texture);
            }
        }

        buffer.bindArray();
        glDrawArrays(GL_TRIANGLES, firstVertex, vertexCount);
    }

    private static void bindTexture(@NotNull SampledTexture texture) {
        if (texture instanceof GlTexture glTexture) {
            glBindTexture(GL_TEXTURE_2D, glTexture.getName());
        } else if (texture instanceof GlTextureArray array) {
            glBindTexture(GL_TEXTURE_2D_ARRAY, array.getName());
        } else if (texture instanceof GlTextureBuffer buffer) {
            glBindTexture(GL_TEXTURE_BUFFER, buffer.getName());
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
     * @throws IllegalArgumentException  if the texture is compressed or not of the OpenGL device
     */
    @Override
    public void copyToTexture(int colorTarget, int sourceX, int sourceY,
                              @NotNull Texture destination, int destinationX, int destinationY,
                              int width, int height) {
        GlRenderTarget current = this.requireTarget();

        if (!(destination instanceof GlTexture texture) || destination.getFormat().isCompressed()) {
            throw Exceptions.newIllegalArgumentException("The texture is no copy destination of the OpenGL device: {0}", destination);
        }

        if (sourceX < 0 || sourceY < 0 || sourceX + width > current.getWidth() || sourceY + height > current.getHeight() ||
            destinationX < 0 || destinationY < 0 || destinationX + width > texture.getWidth() || destinationY + height > texture.getHeight()) {
            throw Exceptions.newIndexOutOfBoundsException("The copy of {0} by {1} is outside its target or texture.", width, height);
        }

        current.selectReadBuffer(colorTarget);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, texture.getName());
        glCopyTexSubImage2D(GL_TEXTURE_2D, 0, destinationX, texture.getHeight() - destinationY - height,
                            sourceX, current.getHeight() - sourceY - height, width, height);
    }


    /**
     * Begins drawing into a target with the starting state of a pass.
     *
     * @param target the target
     */
    void begin(@NotNull GlRenderTarget target) {
        this.target  = target;
        this.program = null;

        for (int unit = 0; unit < this.textures.length; unit++) {
            this.textures[unit] = null;
        }

        target.bind();
        glViewport(0, 0, target.getWidth(), target.getHeight());
        glDisable(GL_SCISSOR_TEST);
        glDisable(GL_DEPTH_TEST);
        glDisable(GL_CULL_FACE);
        glDisable(GL_BLEND);
        glColorMask(true, true, true, true);
    }

    /**
     * Ends the pass: unbinds its program and vertex array, lifts the scissor and writes every channel again; the device's state is left for the
     * next pass or canvas drawing.
     */
    @Override
    public void end() {
        this.requireTarget();

        glBindVertexArray(0);
        glUseProgram(0);
        glDisable(GL_SCISSOR_TEST);
        glColorMask(true, true, true, true);

        this.target  = null;
        this.program = null;

        for (int unit = 0; unit < this.textures.length; unit++) {
            this.textures[unit] = null;
        }
    }

    private @NotNull GlRenderTarget requireTarget() {
        GlRenderTarget current = this.target;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The pass has ended.");
        }

        return current;
    }

    private static void requireColorTarget(int colorTarget) {
        if (colorTarget < 0 || colorTarget >= GraphicsDevice.MAXIMUM_COLOR_TARGETS) {
            throw Exceptions.newIndexOutOfBoundsException("Color target {0} is outside {1}.", colorTarget, GraphicsDevice.MAXIMUM_COLOR_TARGETS);
        }
    }
}
