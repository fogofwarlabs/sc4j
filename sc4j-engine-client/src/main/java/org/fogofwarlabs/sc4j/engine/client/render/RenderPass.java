package org.fogofwarlabs.sc4j.engine.client.render;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Draws a renderer's own geometry with its own shaders into a {@link RenderTarget}, from {@link GraphicsDevice#beginPass} to {@link #end}: the
 * render primitive below the {@link Canvas} for world renderers, lighting and effects.
 * <p>
 * A pass starts with the viewport over the whole target, no scissor, {@link BlendMode#REPLACE}, every channel of every color target written,
 * no program and no texture. State set on a pass stays until it is set again or the pass ends; the program, its uniforms and the textures apply
 * at each {@link #draw}. One pass or one canvas drawing runs at a time on a device (the class description of {@link GraphicsDevice} says why);
 * the device may hand out the same pass object every time.
 * <p>
 * A pass may stay open across a renderer's flushes: writing vertex buffers and textures, creating resources, changing the color targets of the
 * pass's own target ({@link RenderTarget#setColorTarget}) and reading targets do not end it, so a renderer sets its state once and only
 * draws per flush.
 */
public interface RenderPass {
    /**
     * @return the target the pass draws into
     */
    @NotNull RenderTarget getTarget();

    /**
     * Sets the rectangle of the target that the drawing coordinates ({@code -1} to {@code 1}) map onto.
     *
     * @param x      the left pixel
     * @param y      the top pixel
     * @param width  the width in pixels
     * @param height the height in pixels
     */
    void setViewport(int x, int y, int width, int height);

    /**
     * Limits the following drawing and clears to a rectangle of the target.
     *
     * @param x      the left pixel
     * @param y      the top pixel
     * @param width  the width in pixels
     * @param height the height in pixels
     */
    void setScissor(int x, int y, int width, int height);

    /**
     * Lifts the limit of {@link #setScissor}.
     */
    void clearScissor();

    /**
     * Sets how the following draws combine with the present colors.
     *
     * @param mode the blend mode
     */
    void setBlendMode(@NotNull BlendMode mode);

    /**
     * Sets which channels of a color target the following draws and clears write.
     *
     * @param colorTarget the color target, {@code 0} for the window
     * @param mask        the written channels ({@link ColorMask})
     * @throws IndexOutOfBoundsException if the color target is outside {@link GraphicsDevice#MAXIMUM_COLOR_TARGETS}
     */
    void setColorMask(int colorTarget, int mask);

    /**
     * Sets the program of the following draws.
     *
     * @param program the program of this device
     * @throws IllegalArgumentException if the program belongs to another device
     */
    void setProgram(@NotNull ShaderProgram program);

    /**
     * Binds sampled data to a texture unit for the following draws; the program reads it through a sampler uniform holding the unit.
     *
     * @param unit    the texture unit, from {@code 0} below {@link GraphicsDevice#MAXIMUM_TEXTURE_UNITS}
     * @param texture the texture, texture array or texture buffer of this device, or {@code null} to unbind the unit
     * @throws IndexOutOfBoundsException if the unit is outside the texture units
     * @throws IllegalArgumentException  if the texture belongs to another device
     */
    void setTexture(int unit, @Nullable SampledTexture texture);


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
    void clear(int colorTarget, float red, float green, float blue, float alpha);

    /**
     * Draws vertices as triangles, three per triangle, with the program and textures set.
     *
     * @param vertices    the vertex buffer of this device
     * @param firstVertex the first vertex drawn
     * @param vertexCount the number of vertices, a multiple of {@code 3}
     * @throws IllegalStateException     if no program is set
     * @throws IndexOutOfBoundsException if the vertices are outside the buffer's storage
     * @throws IllegalArgumentException  if the buffer belongs to another device
     */
    void draw(@NotNull VertexBuffer vertices, int firstVertex, int vertexCount);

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
     * @throws IllegalArgumentException  if the texture is compressed or belongs to another device
     */
    void copyToTexture(int colorTarget, int sourceX, int sourceY,
                       @NotNull Texture destination, int destinationX, int destinationY,
                       int width, int height);


    /**
     * Ends the pass; the device's state is left for the next pass or canvas drawing.
     */
    void end();
}
