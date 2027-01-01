package org.fogofwarlabs.sc4j.engine.client.lwjgl.gl;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;

import java.lang.foreign.MemorySegment;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import static org.lwjgl.opengl.ATIMeminfo.GL_TEXTURE_FREE_MEMORY_ATI;
import static org.lwjgl.opengl.GL33C.*;
import static org.lwjgl.opengl.NVXGPUMemoryInfo.GL_GPU_MEMORY_INFO_DEDICATED_VIDMEM_NVX;

/**
 * Creates and draws the GPU resources of one OpenGL core profile context of version 3.3 or later: the {@link GraphicsDevice} of the LWJGL
 * platform. Every operation works on the context current on the calling thread, which the window made current for its device. It compiles the
 * GLSL core versions from {@code 330} up to the context's version. It stores the RGTC block formats, the S3TC ones with
 * {@code GL_EXT_texture_compression_s3tc} and BPTC with OpenGL 4.2 or {@code GL_ARB_texture_compression_bptc} natively; other block formats
 * are stored decoded ({@link StandardTextureLayout}).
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

    /**
     * Reads the limits of the context current on the calling thread.
     *
     * @return the limits
     */
    private static @NotNull GraphicsCapabilities readCapabilities() {
        GLCapabilities extensions = GL.getCapabilities();
        int[] viewport = new int[VIEWPORT_DIMENSIONS];
        Set<TexelFormat> formats = GlFormatUtils.findNativeFormats(extensions.GL_EXT_texture_compression_s3tc,
                                                                   extensions.OpenGL42 || extensions.GL_ARB_texture_compression_bptc);
        Set<ShaderLanguage> languages = findShaderLanguages(glGetInteger(GL_MAJOR_VERSION), glGetInteger(GL_MINOR_VERSION));

        glGetIntegerv(GL_MAX_VIEWPORT_DIMS, viewport);

        return new GraphicsCapabilities(glGetString(GL_RENDERER) + " / OpenGL " + glGetString(GL_VERSION),
                                        glGetInteger(GL_MAX_TEXTURE_SIZE), glGetInteger(GL_MAX_ARRAY_TEXTURE_LAYERS),
                                        viewport[0], viewport[1], Math.min(MAXIMUM_COLOR_TARGETS, glGetInteger(GL_MAX_DRAW_BUFFERS)),
                                        readVideoMemory(),
                                        formats, languages, true);
    }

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
    private final @NotNull GraphicsCapabilities capabilities;

    private final @NotNull AtomicLong textureBytes;
    private final @NotNull AtomicLong arrayBytes;
    private final @NotNull AtomicLong bufferBytes;

    private @Nullable GlCanvas drawingCanvas;

    private @NotNull ByteBuffer staging;
    private @NotNull IntBuffer stagingInts;
    private @NotNull FloatBuffer stagingFloats;

    /**
     * Creates a {@link GlGraphicsDevice} instance for the context current on the calling thread, whose limits it reads.
     *
     * @param windowWidth    the width of the window's framebuffer in pixels
     * @param windowHeight   the height of the window's framebuffer in pixels
     * @param sharedContexts the factory of the window's shared contexts, giving {@code null} when it has none
     */
    public GlGraphicsDevice(@NotNull IntSupplier windowWidth, @NotNull IntSupplier windowHeight,
                            @NotNull Supplier<@Nullable SharedGraphicsContext> sharedContexts) {
        this(windowWidth, windowHeight, sharedContexts, readCapabilities(), new AtomicLong(), new AtomicLong(), new AtomicLong());
    }

    /**
     * Creates a {@link GlGraphicsDevice} instance for a shared context of a device's context: it has no window and no shared contexts, takes
     * the device's limits and counts its data in the device's memory, so both devices report the memory of the share group.
     *
     * @param group the device whose context objects the shared context shares
     */
    public GlGraphicsDevice(@NotNull GlGraphicsDevice group) {
        this(() -> 0, () -> 0, () -> null, group.capabilities, group.textureBytes, group.arrayBytes, group.bufferBytes);
    }

    private GlGraphicsDevice(@NotNull IntSupplier windowWidth, @NotNull IntSupplier windowHeight,
                             @NotNull Supplier<@Nullable SharedGraphicsContext> sharedContexts, @NotNull GraphicsCapabilities capabilities,
                             @NotNull AtomicLong textureBytes, @NotNull AtomicLong arrayBytes, @NotNull AtomicLong bufferBytes) {
        this.windowWidth    = windowWidth;
        this.windowHeight   = windowHeight;
        this.sharedContexts = sharedContexts;

        this.windowTarget = new GlRenderTarget(this, true);
        this.pass         = new GlRenderPass();
        this.capabilities = capabilities;

        this.textureBytes = textureBytes;
        this.arrayBytes   = arrayBytes;
        this.bufferBytes  = bufferBytes;

        this.drawingCanvas = null;

        this.staging       = ByteBuffer.allocateDirect(INITIAL_STAGING_BYTES).order(ByteOrder.nativeOrder());
        this.stagingInts   = this.staging.asIntBuffer();
        this.stagingFloats = this.staging.asFloatBuffer();
    }

    /**
     * @return the limits of the device, read from the context when the device was created
     */
    @Override
    public @NotNull GraphicsCapabilities getCapabilities() {
        return this.capabilities;
    }

    /**
     * @return the target of the window's default framebuffer, sized like the window's framebuffer
     */
    @Override
    public @NotNull GlRenderTarget getWindowTarget() {
        return this.windowTarget;
    }

    /**
     * Returns the bytes of the GPU data created through the device or its shared contexts ({@link #createSharedContext}) and not released; a
     * shared context's device reports the same bytes.
     *
     * @return the bytes by kind, read at the call
     */
    @Override
    public @NotNull GraphicsMemory getMemory() {
        return new GraphicsMemory(this.textureBytes.get(), this.arrayBytes.get(), this.bufferBytes.get());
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
     * Creates a {@link GlTexture} instance of one level with undefined texels.
     *
     * @param width    the width in texels
     * @param height   the height in texels
     * @param format   the format of the texel data
     * @param sampling the sampling
     * @return the created {@link GlTexture} instance, closed by the caller
     * @throws IllegalArgumentException if a dimension is not positive or above the device's limit, or the device stores the format in no way
     */
    @Override
    public @NotNull GlTexture createTexture(int width, int height, @NotNull TexelFormat format, @NotNull TextureSampling sampling) {
        return this.createTexture(this.createLayout(TextureSpec.of(width, height, format)), sampling);
    }

    /**
     * Creates a {@link GlTexture} instance of a layout with undefined texels.
     *
     * @param layout   the layout of a spec of one layer
     * @param sampling the sampling
     * @return the created {@link GlTexture} instance, closed by the caller
     * @throws IllegalArgumentException if the spec has more layers than one or is above the device's limits, or its stored format is not native
     */
    @Override
    public @NotNull GlTexture createTexture(@NotNull TextureLayout layout, @NotNull TextureSampling sampling) {
        this.requireLayout(layout);

        if (layout.getSpec().getLayerCount() != 1) {
            throw Exceptions.newIllegalArgumentException("A texture has one layer, not {0}.", layout.getSpec().getLayerCount());
        }

        GlTexture texture = new GlTexture(this, layout, sampling);

        this.textureBytes.addAndGet(layout.getStoredSize());

        return texture;
    }

    /**
     * Creates a {@link TextureArray} instance of a layout with undefined texels.
     *
     * @param layout   the layout
     * @param sampling the sampling
     * @return the created {@link TextureArray} instance, closed by the caller
     * @throws IllegalArgumentException if the spec is above the device's limits or the device does not store the stored format natively
     */
    @Override
    public @NotNull TextureArray createTextureArray(@NotNull TextureLayout layout, @NotNull TextureSampling sampling) {
        this.requireLayout(layout);

        TextureArray array = new GlTextureArray(this, layout, sampling);

        this.arrayBytes.addAndGet(layout.getStoredSize());

        return array;
    }

    private void requireLayout(@NotNull TextureLayout layout) {
        TextureSpec spec = layout.getSpec();
        GraphicsCapabilities limits = this.capabilities;

        if (spec.getWidth() > limits.getMaximumTextureSize() || spec.getHeight() > limits.getMaximumTextureSize() ||
            spec.getLayerCount() > limits.getMaximumArrayLayers()) {
            throw Exceptions.newIllegalArgumentException("The device takes no texture of {0}.", spec);
        }

        if (!limits.isNative(layout.getStoredFormat())) {
            throw Exceptions.newIllegalArgumentException("The device does not take {0} textures.", layout.getStoredFormat());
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
    public @NotNull TextureBuffer createTextureBuffer(@NotNull TexelFormat format) {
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
        if (!this.capabilities.getShaderLanguages().contains(source.getLanguage())) {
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
     * Inserts a fence after the commands issued so far and submits them.
     *
     * @return the fence, signaled once the commands before it completed, closed by the caller
     * @throws IllegalStateException if the context makes no sync object
     */
    @Override
    public @NotNull GpuFence insertFence() {
        this.flushCanvas();

        GlGpuFence fence = new GlGpuFence();

        glFlush();

        return fence;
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
        GlRenderTarget target = canvas != null ? canvas.findDrawingTarget() : null;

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
     * Returns bytes in native memory for an upload: the segment's own bytes when it is native, else a copy in the device's staging memory.
     *
     * @param segment the bytes from the segment's start
     * @param length  the bytes the upload reads
     * @return a direct buffer whose position starts the bytes and whose limit ends them
     */
    @NotNull ByteBuffer stageSegment(@NotNull MemorySegment segment, int length) {
        if (segment.isNative()) {
            return segment.asSlice(0, length).asByteBuffer();
        }

        ByteBuffer copy = this.requireStaging(length);

        MemorySegment.copy(segment, 0, MemorySegment.ofBuffer(copy), 0, length);

        return copy.limit(length);
    }

    /**
     * Counts the bytes of a closed texture out of the device's memory.
     *
     * @param layout the texture's layout
     */
    void releaseTexture(@NotNull TextureLayout layout) {
        this.textureBytes.addAndGet(-layout.getStoredSize());
    }

    /**
     * Counts the bytes of a closed texture array out of the device's memory.
     *
     * @param layout the array's layout
     */
    void releaseTextureArray(@NotNull TextureLayout layout) {
        this.arrayBytes.addAndGet(-layout.getStoredSize());
    }

    /**
     * Counts a new size of a texture or vertex buffer in the device's memory.
     *
     * @param oldBytes the bytes the buffer held
     * @param newBytes the bytes the buffer holds
     */
    void resizeBuffer(long oldBytes, long newBytes) {
        this.bufferBytes.addAndGet(newBytes - oldBytes);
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
