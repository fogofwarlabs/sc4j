package org.fogofwarlabs.sc4j.engine.client.lwjgl.gl;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import static org.lwjgl.opengl.ATIMeminfo.GL_TEXTURE_FREE_MEMORY_ATI;
import static org.lwjgl.opengl.GL33C.*;
import static org.lwjgl.opengl.NVXGPUMemoryInfo.GL_GPU_MEMORY_INFO_DEDICATED_VIDMEM_NVX;

/**
 * Creates and draws the GPU resources of one OpenGL core profile context of version 3.3 or later: the {@link GraphicsDevice} of the LWJGL
 * platform. Every operation works on the context current on the calling thread, which the window made current for its device. It compiles the
 * GLSL core versions from {@code 330} up to the context's version.
 * <p>
 * One canvas drawing or one pass runs at a time. While a canvas draws, a change of a texture first submits the canvas's pending quads.
 */
public final class GlGraphicsDevice implements GraphicsDevice {
    /**
     * The components of the largest viewport size query: width and height.
     */
    private static final int VIEWPORT_DIMENSIONS = 2;

    /**
     * The bytes of the staging memory before its first growth.
     */
    private static final int INITIAL_STAGING_BYTES = 1 << 16;

    /**
     * The GLSL core versions from the first one of OpenGL 3.3, each compiled by contexts of its OpenGL version and later.
     */
    private static final int @NotNull [] GLSL_VERSIONS = {330, 400, 410, 420, 430, 440, 450, 460};
    /**
     * The GLSL version of an OpenGL version: {@code major * 100 + minor * 10}.
     */
    private static final int GLSL_MAJOR_FACTOR = 100;
    private static final int GLSL_MINOR_FACTOR = 10;

    /**
     * The bytes of the unit the memory queries of {@code GL_NVX_gpu_memory_info} and {@code GL_ATI_meminfo} report in: kibibytes.
     */
    private static final long MEMORY_UNIT_BYTES = 1024;
    /**
     * The values of the {@code GL_ATI_meminfo} query: the free memory, its largest block, the free auxiliary memory and its largest block.
     */
    private static final int ATI_MEMORY_VALUES = 4;

    private static @NotNull Set<@NotNull ShaderLanguage> findShaderLanguages(int majorVersion, int minorVersion) {
        int contextVersion = majorVersion * GLSL_MAJOR_FACTOR + minorVersion * GLSL_MINOR_FACTOR;
        Set<ShaderLanguage> languages = new LinkedHashSet<>();

        for (int version : GLSL_VERSIONS) {
            if (version <= contextVersion) {
                languages.add(ShaderLanguage.of(ShaderLanguage.GLSL, version));
            }
        }

        return languages;
    }

    /**
     * Reads the video memory the driver reports for the current context's device: the dedicated memory of {@code GL_NVX_gpu_memory_info}, else
     * the free texture memory of {@code GL_ATI_meminfo}.
     *
     * @return the video memory in bytes, {@code 0} if neither extension reports it
     */
    private static long readVideoMemory() {
        GLCapabilities extensions = GL.getCapabilities();

        if (extensions.GL_NVX_gpu_memory_info) {
            return glGetInteger(GL_GPU_MEMORY_INFO_DEDICATED_VIDMEM_NVX) * MEMORY_UNIT_BYTES;
        }

        if (extensions.GL_ATI_meminfo) {
            int[] memory = new int[ATI_MEMORY_VALUES];

            glGetIntegerv(GL_TEXTURE_FREE_MEMORY_ATI, memory);

            return memory[0] * MEMORY_UNIT_BYTES;
        }

        return 0;
    }


    private final @NotNull IntSupplier windowWidth;
    private final @NotNull IntSupplier windowHeight;
    private final @NotNull Supplier<@Nullable SharedGraphicsContext> sharedContexts;

    private final @NotNull GlRenderTarget windowTarget;
    private final @NotNull GlRenderPass pass;

    private @Nullable GraphicsCapabilities capabilities;

    private @Nullable GlCanvas drawingCanvas;

    private @NotNull ByteBuffer staging;
    private @NotNull IntBuffer stagingInts;
    private @NotNull FloatBuffer stagingFloats;

    /**
     * Creates a {@link GlGraphicsDevice} instance for a context; it reads the context's limits on first use.
     *
     * @param windowWidth    the width of the window's framebuffer in pixels
     * @param windowHeight   the height of the window's framebuffer in pixels
     * @param sharedContexts the factory of the window's shared contexts, giving {@code null} when it has none
     */
    public GlGraphicsDevice(@NotNull IntSupplier windowWidth, @NotNull IntSupplier windowHeight,
                            @NotNull Supplier<@Nullable SharedGraphicsContext> sharedContexts) {
        this.windowWidth    = windowWidth;
        this.windowHeight   = windowHeight;
        this.sharedContexts = sharedContexts;

        this.windowTarget = new GlRenderTarget(this, true);
        this.pass         = new GlRenderPass();

        this.capabilities = null;

        this.drawingCanvas = null;

        this.staging       = ByteBuffer.allocateDirect(INITIAL_STAGING_BYTES).order(ByteOrder.nativeOrder());
        this.stagingInts   = this.staging.asIntBuffer();
        this.stagingFloats = this.staging.asFloatBuffer();
    }

    /**
     * Returns the limits of the device, read from the context on the first call.
     *
     * @return the limits of the device
     */
    @Override
    public @NotNull GraphicsCapabilities getCapabilities() {
        GraphicsCapabilities current = this.capabilities;

        if (current == null) {
            int[] viewport = new int[VIEWPORT_DIMENSIONS];
            Set<TextureFormat> formats = EnumSet.of(TextureFormat.RGBA8, TextureFormat.R8, TextureFormat.RG8, TextureFormat.RGBA32F);
            Set<ShaderLanguage> languages = findShaderLanguages(glGetInteger(GL_MAJOR_VERSION), glGetInteger(GL_MINOR_VERSION));

            glGetIntegerv(GL_MAX_VIEWPORT_DIMS, viewport);

            if (GL.getCapabilities().GL_EXT_texture_compression_s3tc) {
                formats.add(TextureFormat.BC1);
                formats.add(TextureFormat.BC2);
                formats.add(TextureFormat.BC3);
            }

            current           = new GraphicsCapabilities(glGetString(GL_RENDERER) + " / OpenGL " + glGetString(GL_VERSION),
                                                         glGetInteger(GL_MAX_TEXTURE_SIZE), viewport[0], viewport[1],
                                                         Math.min(MAXIMUM_COLOR_TARGETS, glGetInteger(GL_MAX_DRAW_BUFFERS)),
                                                         readVideoMemory(),
                                                         formats, languages);
            this.capabilities = current;
        }

        return current;
    }

    /**
     * @return the target of the window's default framebuffer, sized like the window's framebuffer
     */
    @Override
    public @NotNull GlRenderTarget getWindowTarget() {
        return this.windowTarget;
    }

    /**
     * @return the width of the window's framebuffer in pixels
     */
    int getWindowWidth() {
        return this.windowWidth.getAsInt();
    }

    /**
     * @return the height of the window's framebuffer in pixels
     */
    int getWindowHeight() {
        return this.windowHeight.getAsInt();
    }


    /**
     * Creates a {@link DeviceCanvas} instance that draws the device's textures into its targets.
     *
     * @return the created {@link DeviceCanvas} instance, closed by the caller
     * @throws IllegalStateException if the canvas's shaders cannot be created
     */
    @Override
    public @NotNull DeviceCanvas createCanvas() {
        return new GlCanvas(this);
    }

    /**
     * Creates a {@link Texture} instance with undefined texels.
     *
     * @param width    the width in texels
     * @param height   the height in texels
     * @param format   the texel format
     * @param sampling the sampling
     * @return the created {@link Texture} instance, closed by the caller
     * @throws IllegalArgumentException if a dimension is not positive or above the device's limit, or the device does not take the format
     */
    @Override
    public @NotNull GlTexture createTexture(int width, int height, @NotNull TextureFormat format, @NotNull TextureSampling sampling) {
        this.requireTexture(width, height, format);

        return new GlTexture(this, width, height, format, sampling);
    }

    /**
     * Creates a {@link TextureArray} instance with undefined texels.
     *
     * @param width      the width of a layer in texels
     * @param height     the height of a layer in texels
     * @param layerCount the number of layers
     * @param format     the texel format
     * @param sampling   the sampling
     * @return the created {@link TextureArray} instance, closed by the caller
     * @throws IllegalArgumentException if a dimension or the layer count is not positive, a dimension is above the device's limit, or the device does not take the format
     */
    @Override
    public @NotNull TextureArray createTextureArray(int width, int height, int layerCount,
                                                    @NotNull TextureFormat format, @NotNull TextureSampling sampling) {
        this.requireTexture(width, height, format);

        if (layerCount <= 0) {
            throw Exceptions.newIllegalArgumentException("A texture array has at least one layer, not {0}.", layerCount);
        }

        return new GlTextureArray(this, width, height, layerCount, format, sampling);
    }

    private void requireTexture(int width, int height, @NotNull TextureFormat format) {
        GraphicsCapabilities limits = this.getCapabilities();

        if (width <= 0 || height <= 0 || width > limits.getMaximumTextureSize() || height > limits.getMaximumTextureSize()) {
            throw Exceptions.newIllegalArgumentException("A texture of {0} by {1} is outside 1 to {2}.", width, height,
                                                         limits.getMaximumTextureSize());
        }

        if (!limits.isSupported(format)) {
            throw Exceptions.newIllegalArgumentException("The device does not take {0} textures.", format);
        }
    }

    /**
     * Creates an empty {@link TextureBuffer} instance.
     *
     * @param format the uncompressed texel format
     * @return the created {@link TextureBuffer} instance, closed by the caller
     * @throws IllegalArgumentException if the format is compressed
     */
    @Override
    public @NotNull TextureBuffer createTextureBuffer(@NotNull TextureFormat format) {
        if (format.isCompressed()) {
            throw Exceptions.newIllegalArgumentException("A texture buffer holds no {0} texels.", format);
        }

        this.flushCanvas();

        return new GlTextureBuffer(this, format);
    }

    /**
     * Creates a {@link RenderTarget} instance without colour targets: a framebuffer object.
     *
     * @return the created {@link RenderTarget} instance, closed by the caller
     */
    @Override
    public @NotNull RenderTarget createRenderTarget() {
        return new GlRenderTarget(this, false);
    }

    /**
     * Creates a {@link ShaderProgram} instance: compiles a vertex and a fragment stage and links them. A failing step leaves no GPU object
     * behind.
     *
     * @param name   the program name that the failure messages start with
     * @param source the sources of the stages, in a language of {@link GraphicsCapabilities#getShaderLanguages}
     * @return the created {@link ShaderProgram} instance, closed by the caller
     * @throws IllegalArgumentException if the context does not compile the language of the sources
     * @throws IllegalStateException    if a stage does not compile or the program does not link
     */
    @Override
    public @NotNull ShaderProgram createShaderProgram(@NotNull String name, @NotNull ShaderSource source) {
        if (!this.getCapabilities().getShaderLanguages().contains(source.getLanguage())) {
            throw Exceptions.newIllegalArgumentException("The OpenGL context compiles no {0} sources.", source.getLanguage());
        }

        return new GlShaderProgram(name, GlShaderProgramUtils.linkProgram(name, source.getVertexSource(), source.getFragmentSource()));
    }

    /**
     * Creates a {@link VertexBuffer} instance without storage.
     *
     * @param layout the layout of the vertices
     * @param usage  how often the vertices change
     * @return the created {@link VertexBuffer} instance, closed by the caller
     */
    @Override
    public @NotNull VertexBuffer createVertexBuffer(@NotNull VertexLayout layout, @NotNull VertexBufferUsage usage) {
        this.flushCanvas();

        return new GlVertexBuffer(this, layout, usage);
    }

    /**
     * Creates a {@link GpuTimestamps} instance on the context.
     *
     * @param count the number of timestamp slots
     * @return the created {@link GpuTimestamps} instance, closed by the caller
     */
    @Override
    public @NotNull GpuTimestamps createTimestamps(int count) {
        return new GlGpuTimestamps(count);
    }

    /**
     * Creates a {@link SharedGraphicsContext} instance for a loader thread: a context on a hidden window of its own that shares this context's
     * objects.
     *
     * @return the created {@link SharedGraphicsContext} instance, closed by the caller, or {@code null} if none can be created
     */
    @Override
    public @Nullable SharedGraphicsContext createSharedContext() {
        return this.sharedContexts.get();
    }


    /**
     * Begins a pass of a renderer's own drawing into a target.
     *
     * @param target the target of this device
     * @return the pass, the same object for every pass, valid until its {@link RenderPass#end}
     * @throws IllegalArgumentException if the target is not an OpenGL target
     * @throws IllegalStateException    if a pass or a canvas drawing runs
     */
    @Override
    public @NotNull RenderPass beginPass(@NotNull RenderTarget target) {
        if (!(target instanceof GlRenderTarget glTarget)) {
            throw Exceptions.newIllegalArgumentException("The target belongs to another device: {0}", target);
        }

        if (this.pass.isActive() || this.drawingCanvas != null) {
            throw Exceptions.newIllegalStateException("A pass or a canvas drawing runs on the device.");
        }

        this.pass.begin(glTarget);

        return this.pass;
    }

    /**
     * Submits the commands issued so far to the GPU without waiting for them.
     */
    @Override
    public void flush() {
        this.flushCanvas();
        glFlush();
    }


    /**
     * Marks a canvas as drawing.
     *
     * @param canvas the canvas
     * @throws IllegalStateException if a pass or another canvas drawing runs
     */
    void beginCanvas(@NotNull GlCanvas canvas) {
        if (this.pass.isActive() || this.drawingCanvas != null && this.drawingCanvas != canvas) {
            throw Exceptions.newIllegalStateException("A pass or a canvas drawing runs on the device.");
        }

        this.drawingCanvas = canvas;
    }

    /**
     * Marks a canvas as done drawing.
     *
     * @param canvas the canvas
     */
    void endCanvas(@NotNull GlCanvas canvas) {
        if (this.drawingCanvas == canvas) {
            this.drawingCanvas = null;
        }
    }

    /**
     * Submits the pending quads of the drawing canvas.
     */
    void flushCanvas() {
        GlCanvas canvas = this.drawingCanvas;

        if (canvas != null) {
            canvas.flush();
        }
    }

    /**
     * Binds the framebuffer of the running pass (with all its colour targets) or canvas drawing (with colour target {@code 0}) again, after a
     * change of a framebuffer object or a read bound another one.
     */
    void restoreTargetBinding() {
        if (this.pass.isActive()) {
            this.pass.getTarget().bind();

            return;
        }

        GlCanvas canvas = this.drawingCanvas;
        GlRenderTarget target = canvas != null ? canvas.getDrawingTarget() : null;

        if (target != null) {
            target.bindFirst();
        }
    }

    /**
     * Returns bytes in native memory for an upload: the buffer's own bytes when it is direct, else a copy in the device's staging memory,
     * which every upload and read reuses.
     *
     * @param buffer the bytes from the buffer's position
     * @param length the bytes the upload reads
     * @return a direct buffer whose position starts the bytes and whose limit ends them
     */
    @NotNull ByteBuffer stageBytes(@NotNull ByteBuffer buffer, int length) {
        if (buffer.isDirect()) {
            return buffer.slice(buffer.position(), length);
        }

        ByteBuffer copy = this.requireStaging(length);

        copy.put(0, buffer, buffer.position(), length);

        return copy.limit(length);
    }

    /**
     * Returns floats in native memory for an upload: the buffer's own floats when it is direct, else a copy in the device's staging memory.
     *
     * @param buffer the floats from the buffer's position to its limit
     * @return a direct buffer of the floats
     */
    @NotNull FloatBuffer stageFloats(@NotNull FloatBuffer buffer) {
        if (buffer.isDirect()) {
            return buffer.slice();
        }

        int count = buffer.remaining();

        this.requireStaging(count * Float.BYTES);

        FloatBuffer copy = this.stagingFloats.clear();

        copy.put(0, buffer, buffer.position(), count);

        return copy.limit(count);
    }

    /**
     * Returns the staging memory as packed pixels, for an upload of packed {@code RGBA8} texels.
     *
     * @param count the pixels needed
     * @return the staging memory, of at least the count, from its start
     */
    @NotNull IntBuffer getStagingPixels(int count) {
        this.requireStaging(count * Integer.BYTES);

        return this.stagingInts.clear();
    }

    /**
     * Returns the staging memory as bytes, for a read.
     *
     * @param length the bytes needed
     * @return the staging memory from its start, limited to the length
     */
    @NotNull ByteBuffer getStagingBytes(int length) {
        return this.requireStaging(length).limit(length);
    }

    /**
     * Grows the staging memory to at least a length, at least doubling it.
     */
    private @NotNull ByteBuffer requireStaging(int length) {
        if (this.staging.capacity() < length) {
            this.staging       = ByteBuffer.allocateDirect(Math.max(length, this.staging.capacity() * 2)).order(ByteOrder.nativeOrder());
            this.stagingInts   = this.staging.asIntBuffer();
            this.stagingFloats = this.staging.asFloatBuffer();
        }

        return this.staging.clear();
    }
}
