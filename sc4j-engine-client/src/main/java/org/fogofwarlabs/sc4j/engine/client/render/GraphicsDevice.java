package org.fogofwarlabs.sc4j.engine.client.render;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Creates and draws the GPU resources of one window ({@link org.fogofwarlabs.sc4j.engine.client.host.HostWindow#getGraphicsDevice}): the 2D
 * {@link DeviceCanvas} of interface drawing, {@link Texture}s, {@link TextureArray}s and {@link TextureBuffer}s, {@link RenderTarget}s,
 * {@link ShaderProgram}s and {@link VertexBuffer}s of a renderer's own {@link RenderPass}es, and the {@link GpuTimestamps} of frame
 * diagnostics. The client platform chooses the implementation; a renderer draws everything through these objects.
 * <p>
 * A device and the resources it creates are used from the thread that owns the window, between the window's creation and its close; a loader
 * thread uploads through a {@link SharedGraphicsContext}. A device compiles shader sources of the languages its capabilities list
 * ({@link GraphicsCapabilities#getShaderLanguages}).
 * <p>
 * A write of a texture, texture array, texture buffer or vertex buffer takes its data before it returns, so the caller may reuse its buffer at
 * once. A direct buffer is read in place; a heap buffer is copied through staging memory that the device keeps and reuses, so a write
 * allocates no native memory of its own.
 * <p>
 * One pass or one canvas drawing runs at a time ({@link #beginPass}, {@link Canvas#begin}): the device has one current drawing state (the
 * bound target, viewport, scissor, blend mode, color masks, program and textures), and a pass or canvas owns it from its begin to its end.
 * Running both at once would mean saving and restoring that state at every switch, which is what an end and a new begin already do. A pass
 * may stay open across a renderer's flushes: writes of textures and vertex buffers, new resources, color target changes of its own target
 * and reads of targets all run while it is open, without ending it.
 */
public interface GraphicsDevice {
    /**
     * The vertices of a quad that a renderer draws as two triangles.
     */
    int QUAD_VERTICES = 6;

    /**
     * The color targets that a render target holds and a pass writes at most.
     */
    int MAXIMUM_COLOR_TARGETS = 8;
    /**
     * The texture units that a pass binds at most.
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
     * Creates a {@link DeviceCanvas} instance that draws the device's textures into its targets.
     *
     * @return the created {@link DeviceCanvas} instance, closed by the caller
     * @throws IllegalStateException if the canvas's shaders cannot be created
     */
    @NotNull DeviceCanvas createCanvas();

    /**
     * Creates a {@link Texture} instance with undefined texels.
     *
     * @param width    the width in texels
     * @param height   the height in texels
     * @param format   the texel format
     * @param sampling the sampling
     * @return the created {@link Texture} instance, closed by the caller
     * @throws IllegalArgumentException if a dimension is not positive or above the device's limit, or the device does not take the format
     * @throws IllegalStateException    if the device fails
     */
    @NotNull Texture createTexture(int width, int height, @NotNull TextureFormat format, @NotNull TextureSampling sampling);

    /**
     * Creates a {@link TextureArray} instance with undefined texels.
     *
     * @param width      the width of a layer in texels
     * @param height     the height of a layer in texels
     * @param layerCount the number of layers
     * @param format     the texel format
     * @param sampling   the sampling
     * @return the created {@link TextureArray} instance, closed by the caller
     * @throws IllegalArgumentException if a dimension or the layer count is not positive, or the device does not take the format
     * @throws IllegalStateException    if the device fails
     */
    @NotNull TextureArray createTextureArray(int width, int height, int layerCount, @NotNull TextureFormat format, @NotNull TextureSampling sampling);

    /**
     * Creates an empty {@link TextureBuffer} instance.
     *
     * @param format the uncompressed texel format
     * @return the created {@link TextureBuffer} instance, closed by the caller
     * @throws IllegalArgumentException if the format is compressed
     * @throws IllegalStateException    if the device fails
     */
    @NotNull TextureBuffer createTextureBuffer(@NotNull TextureFormat format);

    /**
     * Creates a {@link RenderTarget} instance without color targets.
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
}
