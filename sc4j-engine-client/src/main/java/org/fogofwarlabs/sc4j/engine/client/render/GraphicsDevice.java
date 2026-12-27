package org.fogofwarlabs.sc4j.engine.client.render;

import org.fogofwarlabs.sc4j.engine.client.host.HostWindow;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Creates and draws the GPU resources of one window ({@link HostWindow#getGraphicsDevice}):
 * canvases, textures, texture arrays, texture buffers, render targets, shader programs, vertex buffers and GPU timestamps.
 * <p>
 * A device and its resources are used from the thread that owns the window, between the window's creation and its close; a loader thread
 * uploads through a {@link SharedGraphicsContext}. A device compiles shader sources of the languages in
 * {@link GraphicsCapabilities#getShaderLanguages}.
 * <p>
 * A write of a texture, texture array, texture buffer or vertex buffer takes its data before it returns. A direct buffer or native segment is
 * read in place; a heap buffer or segment is copied through staging memory that the device reuses.
 * <p>
 * Textures and texture arrays are created from a layout ({@link #createLayout}), which says how the device stores the texels of a spec: a
 * format the device does not store natively is stored converted, such as decoded blocks. Making a layout reads only the capabilities, so a
 * loader thread lays out and converts data before it uploads it. A device stores the levels its data gives and makes no mip levels.
 * <p>
 * One pass or one canvas drawing runs at a time ({@link #beginPass}, {@link Canvas#begin}) and owns the drawing state (target, viewport,
 * scissor, blend mode, colour masks, program and textures) from its begin to its end. Writes, new resources, colour target changes of the
 * pass's own target and reads of targets do not end an open pass.
 */
public interface GraphicsDevice {
    /**
     * The number of vertices of a quad drawn as two triangles.
     */
    int QUAD_VERTICES = 6;

    /**
     * The largest number of colour targets a render target holds and a pass writes.
     */
    int MAXIMUM_COLOR_TARGETS = 8;
    /**
     * The largest number of texture units a pass binds.
     */
    int MAXIMUM_TEXTURE_UNITS = 16;

    /**
     * @return the limits of the device
     */
    @NotNull GraphicsCapabilities getCapabilities();

    /**
     * @return the target of the window, sized like the window's framebuffer
     */
    @NotNull RenderTarget getWindowTarget();

    /**
     * Returns the bytes of the GPU data created through the device or its shared contexts ({@link #createSharedContext}) and not released; a
     * shared context's device reports the same bytes.
     *
     * @return the bytes by kind, read at the call
     */
    @NotNull GraphicsMemory getMemory();


    /**
     * Creates a {@link DeviceCanvas} instance that draws the device's textures into its targets.
     *
     * @return the created {@link DeviceCanvas} instance, closed by the caller
     * @throws IllegalStateException if the canvas's shaders cannot be created
     */
    @NotNull DeviceCanvas createCanvas();

    /**
     * Creates a {@link TextureLayout} instance: how the device stores a texture of a spec. It makes no GPU calls and may be called from any
     * thread.
     *
     * @param spec the spec
     * @return the created {@link TextureLayout} instance
     * @throws IllegalArgumentException if the size or the layer count is above the device's limits, or the device stores the format in no way
     * @implSpec Returns {@link StandardTextureLayout#of} with the device's capabilities.
     */
    default @NotNull TextureLayout createLayout(@NotNull TextureSpec spec) {
        return StandardTextureLayout.of(spec, this.getCapabilities());
    }

    /**
     * Creates a {@link Texture} instance of one level with undefined texels.
     *
     * @param width    the width in texels
     * @param height   the height in texels
     * @param format   the format of the texel data
     * @param sampling the sampling
     * @return the created {@link Texture} instance, closed by the caller
     * @throws IllegalArgumentException if a dimension is not positive or above the device's limit, or the device stores the format in no way
     * @throws IllegalStateException    if the device fails
     * @implSpec Creates the texture from the layout of {@link TextureSpec#of} ({@link #createLayout}).
     */
    default @NotNull Texture createTexture(int width, int height, @NotNull TexelFormat format, @NotNull TextureSampling sampling) {
        return this.createTexture(this.createLayout(TextureSpec.of(width, height, format)), sampling);
    }

    /**
     * Creates a {@link Texture} instance of a layout with undefined texels.
     *
     * @param layout   the layout of a spec of one layer
     * @param sampling the sampling
     * @return the created {@link Texture} instance, closed by the caller
     * @throws IllegalArgumentException if the spec has more layers than one or is above the device's limits, or its stored format is not native
     * @throws IllegalStateException    if the device fails
     */
    @NotNull Texture createTexture(@NotNull TextureLayout layout, @NotNull TextureSampling sampling);

    /**
     * Creates a {@link TextureArray} instance of one level with undefined texels.
     *
     * @param width      the width of a layer in texels
     * @param height     the height of a layer in texels
     * @param layerCount the number of layers
     * @param format     the format of the texel data
     * @param sampling   the sampling
     * @return the created {@link TextureArray} instance, closed by the caller
     * @throws IllegalArgumentException if a dimension or the layer count is not positive or above the limits, or the device stores the format in no way
     * @throws IllegalStateException    if the device fails
     * @implSpec Creates the array from the layout of {@link TextureSpec#of} with the layers ({@link #createLayout}).
     */
    default @NotNull TextureArray createTextureArray(int width, int height, int layerCount,
                                                     @NotNull TexelFormat format, @NotNull TextureSampling sampling) {
        return this.createTextureArray(this.createLayout(TextureSpec.of(width, height, format).withLayers(layerCount)), sampling);
    }

    /**
     * Creates a {@link TextureArray} instance of a layout with undefined texels.
     *
     * @param layout   the layout
     * @param sampling the sampling
     * @return the created {@link TextureArray} instance, closed by the caller
     * @throws IllegalArgumentException if the spec is above the device's limits or the device does not store the stored format natively
     * @throws IllegalStateException    if the device fails
     */
    @NotNull TextureArray createTextureArray(@NotNull TextureLayout layout, @NotNull TextureSampling sampling);

    /**
     * Creates an empty {@link TextureBuffer} instance.
     *
     * @param format the uncompressed texel format
     * @return the created {@link TextureBuffer} instance, closed by the caller
     * @throws IllegalArgumentException if the format is compressed
     * @throws IllegalStateException    if the device fails
     */
    @NotNull TextureBuffer createTextureBuffer(@NotNull TexelFormat format);

    /**
     * Creates a {@link RenderTarget} instance without colour targets.
     *
     * @return the created {@link RenderTarget} instance, closed by the caller
     * @throws IllegalStateException if the device fails
     */
    @NotNull RenderTarget createRenderTarget();

    /**
     * Creates a {@link ShaderProgram} instance: compiles a vertex and a fragment stage and links them. A failing step leaves no GPU object
     * behind.
     *
     * @param name   the program name that the failure messages start with
     * @param source the sources of the stages, in a language of {@link GraphicsCapabilities#getShaderLanguages}
     * @return the created {@link ShaderProgram} instance, closed by the caller
     * @throws IllegalArgumentException if the device does not compile the language of the sources
     * @throws IllegalStateException    if a stage does not compile or the program does not link
     */
    @NotNull ShaderProgram createShaderProgram(@NotNull String name, @NotNull ShaderSource source);

    /**
     * Creates a {@link VertexBuffer} instance without storage.
     *
     * @param layout the layout of the vertices
     * @param usage  how often the vertices change
     * @return the created {@link VertexBuffer} instance, closed by the caller
     * @throws IllegalStateException if the device fails
     */
    @NotNull VertexBuffer createVertexBuffer(@NotNull VertexLayout layout, @NotNull VertexBufferUsage usage);

    /**
     * Creates a {@link GpuTimestamps} instance.
     *
     * @param count the number of timestamp slots
     * @return the created {@link GpuTimestamps} instance, closed by the caller
     */
    @NotNull GpuTimestamps createTimestamps(int count);

    /**
     * Creates a {@link SharedGraphicsContext} instance for a loader thread.
     *
     * @return the created {@link SharedGraphicsContext} instance, closed by the caller, or {@code null} if the device has none to share
     */
    @Nullable SharedGraphicsContext createSharedContext();


    /**
     * Begins a pass of a renderer's own drawing into a target.
     *
     * @param target the target of this device
     * @return the pass, valid until its {@link RenderPass#end}
     * @throws IllegalArgumentException if the target belongs to another device
     * @throws IllegalStateException    if a pass or a canvas drawing runs
     */
    @NotNull RenderPass beginPass(@NotNull RenderTarget target);

    /**
     * Submits the commands issued so far to the GPU without waiting for them.
     */
    void flush();

    /**
     * Inserts a fence after the commands issued so far and submits them.
     *
     * @return the fence, signaled once the commands before it completed, closed by the caller
     * @throws IllegalStateException if the device fails
     */
    @NotNull GpuFence insertFence();
}
