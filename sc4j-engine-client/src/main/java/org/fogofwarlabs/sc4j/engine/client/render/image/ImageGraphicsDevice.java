package org.fogofwarlabs.sc4j.engine.client.render.image;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.util.EnumSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Draws into pictures in memory without a GPU: the {@link GraphicsDevice} of the headless platform. The window target is a picture of a fixed
 * size ({@link #getWindowImage()}), textures are pictures of level {@code 0} and canvases are {@link ImageCanvas}es. The device stores
 * {@link TexelFormat#RGBA8}, {@link TexelFormat#RG8} and {@link TexelFormat#R8} texels natively; block-compressed formats are stored decoded
 * ({@link StandardTextureLayout}), so the client and its tests take the same path as a device without block formats.
 * <p>
 * Render passes clear and copy pictures but run no shader. Texture arrays keep level {@code 0} of each layer as a picture, texture buffers and
 * vertex buffers keep only their sizes, and shader programs of {@link ShaderLanguage#GLSL_330} sources are not compiled. The device has no
 * shared context, its fences are signaled at once, its timestamps read {@code 0} and it reports no video memory. Its memory report counts the
 * stored sizes of its resources.
 */
public final class ImageGraphicsDevice implements GraphicsDevice {
    private static final @NotNull String DESCRIPTION = "SC4J software device";
    private static final int MAXIMUM_TEXTURE_SIZE = 16384;
    private static final int MAXIMUM_ARRAY_LAYERS = 2048;
    /**
     * The video memory the device reports: none.
     */
    private static final long VIDEO_MEMORY = 0;

    private final @NotNull BufferedImage windowImage;
    private final @NotNull GraphicsCapabilities capabilities;

    private final @NotNull ImageRenderTarget windowTarget;
    private final @NotNull ImageRenderPass pass;

    private final @NotNull AtomicLong textureBytes;
    private final @NotNull AtomicLong arrayBytes;
    private final @NotNull AtomicLong bufferBytes;

    private boolean passActive;

    /**
     * Creates an {@link ImageGraphicsDevice} instance with a transparent window picture.
     *
     * @param width  the window width in pixels
     * @param height the window height in pixels
     * @throws IllegalArgumentException if a dimension is not positive
     */
    public ImageGraphicsDevice(int width, int height) {
        if (width <= 0 || height <= 0) {
            throw Exceptions.newIllegalArgumentException("Invalid image device size {0}x{1}", width, height);
        }

        this.windowImage  = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        this.capabilities = new GraphicsCapabilities(DESCRIPTION,
                                                     MAXIMUM_TEXTURE_SIZE, MAXIMUM_ARRAY_LAYERS,
                                                     MAXIMUM_TEXTURE_SIZE, MAXIMUM_TEXTURE_SIZE, MAXIMUM_COLOR_TARGETS,
                                                     VIDEO_MEMORY,
                                                     EnumSet.of(TexelFormat.RGBA8, TexelFormat.R8, TexelFormat.RG8),
                                                     Set.of(ShaderLanguage.GLSL_330), false);

        this.windowTarget = new ImageRenderTarget(this, true);
        this.pass         = new ImageRenderPass(this);

        this.textureBytes = new AtomicLong();
        this.arrayBytes   = new AtomicLong();
        this.bufferBytes  = new AtomicLong();

        this.passActive = false;
    }

    /**
     * @return the window picture, packed {@code 0xAARRGGBB}
     */
    public @NotNull BufferedImage getWindowImage() {
        return this.windowImage;
    }

    /**
     * @return the limits of the device
     */
    @Override
    public @NotNull GraphicsCapabilities getCapabilities() {
        return this.capabilities;
    }

    /**
     * @return the target of the window picture
     */
    @Override
    public @NotNull RenderTarget getWindowTarget() {
        return this.windowTarget;
    }

    /**
     * Returns the bytes of the GPU data the device created and has not released.
     *
     * @return the stored sizes of the device's resources by kind, read at the call
     */
    @Override
    public @NotNull GraphicsMemory getMemory() {
        return new GraphicsMemory(this.textureBytes.get(), this.arrayBytes.get(), this.bufferBytes.get());
    }


    /**
     * Creates an {@link ImageCanvas} instance that draws into the window picture, which it paints opaque black.
     *
     * @return the created {@link ImageCanvas} instance, closed by the caller
     */
    @Override
    public @NotNull ImageCanvas createCanvas() {
        return new ImageCanvas(this);
    }

    /**
     * Creates an {@link ImageTexture} instance of one level with transparent texels.
     *
     * @param width    the width in texels
     * @param height   the height in texels
     * @param format   the format of the texel data
     * @param sampling the sampling
     * @return the created {@link ImageTexture} instance, closed by the caller
     * @throws IllegalArgumentException if a dimension is not positive or above the device's limit, or the device stores the format in no way
     */
    @Override
    public @NotNull ImageTexture createTexture(int width, int height, @NotNull TexelFormat format, @NotNull TextureSampling sampling) {
        return this.createTexture(this.createLayout(TextureSpec.of(width, height, format)), sampling);
    }

    /**
     * Creates an {@link ImageTexture} instance of a layout with transparent texels.
     *
     * @param layout   the layout of a spec of one layer
     * @param sampling the sampling
     * @return the created {@link ImageTexture} instance, closed by the caller
     * @throws IllegalArgumentException if the spec has more layers than one or is above the device's limits, or its stored format is not native
     */
    @Override
    public @NotNull ImageTexture createTexture(@NotNull TextureLayout layout, @NotNull TextureSampling sampling) {
        this.requireLayout(layout);

        if (layout.getSpec().getLayerCount() != 1) {
            throw Exceptions.newIllegalArgumentException("A texture has one layer, not {0}.", layout.getSpec().getLayerCount());
        }

        ImageTexture texture = new ImageTexture(this, layout, sampling);

        this.textureBytes.addAndGet(layout.getStoredSize());

        return texture;
    }

    /**
     * Creates a {@link TextureArray} instance of a layout with transparent layers.
     *
     * @param layout   the layout
     * @param sampling the sampling
     * @return the created {@link TextureArray} instance, closed by the caller
     * @throws IllegalArgumentException if the spec is above the device's limits or the device does not store the stored format natively
     */
    @Override
    public @NotNull TextureArray createTextureArray(@NotNull TextureLayout layout, @NotNull TextureSampling sampling) {
        this.requireLayout(layout);

        TextureArray array = new ImageTextureArray(this, layout, sampling);

        this.arrayBytes.addAndGet(layout.getStoredSize());

        return array;
    }

    private void requireLayout(@NotNull TextureLayout layout) {
        TextureSpec spec = layout.getSpec();

        if (spec.getWidth() > MAXIMUM_TEXTURE_SIZE || spec.getHeight() > MAXIMUM_TEXTURE_SIZE || spec.getLayerCount() > MAXIMUM_ARRAY_LAYERS) {
            throw Exceptions.newIllegalArgumentException("The software device takes no texture of {0}.", spec);
        }

        if (!this.capabilities.isNative(layout.getStoredFormat())) {
            throw Exceptions.newIllegalArgumentException("The software device does not draw {0} textures.", layout.getStoredFormat());
        }
    }

    /**
     * Creates a {@link TextureBuffer} instance that keeps only its texel count.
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

        return new ImageTextureBuffer(this, format);
    }

    /**
     * Creates a {@link RenderTarget} instance without colour targets.
     *
     * @return the created {@link RenderTarget} instance, closed by the caller
     */
    @Override
    public @NotNull RenderTarget createRenderTarget() {
        return new ImageRenderTarget(this, false);
    }

    /**
     * Creates a {@link ShaderProgram} instance that runs nowhere; its sources are not compiled.
     *
     * @param name   the program name that the failure messages start with
     * @param source the sources of the stages, in a language of {@link GraphicsCapabilities#getShaderLanguages}
     * @return the created {@link ShaderProgram} instance, closed by the caller
     * @throws IllegalArgumentException if the device does not take the language of the sources
     */
    @Override
    public @NotNull ShaderProgram createShaderProgram(@NotNull String name, @NotNull ShaderSource source) {
        if (!this.capabilities.getShaderLanguages().contains(source.getLanguage())) {
            throw Exceptions.newIllegalArgumentException("The software device takes no {0} sources.", source.getLanguage());
        }

        return new ImageShaderProgram(name);
    }

    /**
     * Creates a {@link VertexBuffer} instance that keeps only its capacity.
     *
     * @param layout the layout of the vertices
     * @param usage  how often the vertices change
     * @return the created {@link VertexBuffer} instance, closed by the caller
     */
    @Override
    public @NotNull VertexBuffer createVertexBuffer(@NotNull VertexLayout layout, @NotNull VertexBufferUsage usage) {
        return new ImageVertexBuffer(this, layout);
    }

    /**
     * Creates a {@link GpuTimestamps} instance whose timestamps read {@code 0}.
     *
     * @param count the number of timestamp slots
     * @return the created {@link GpuTimestamps} instance, closed by the caller
     */
    @Override
    public @NotNull GpuTimestamps createTimestamps(int count) {
        return new ImageTimestamps(count);
    }

    /**
     * Creates a {@link SharedGraphicsContext} instance for a loader thread.
     *
     * @return {@code null}: the software device has none to share
     */
    @Override
    public @Nullable SharedGraphicsContext createSharedContext() {
        return null;
    }


    /**
     * Begins a pass that clears and copies the target's pictures.
     *
     * @param target the target of this device
     * @return the pass, valid until its {@link RenderPass#end}
     * @throws IllegalArgumentException if the target belongs to another device
     * @throws IllegalStateException    if a pass runs
     */
    @Override
    public @NotNull RenderPass beginPass(@NotNull RenderTarget target) {
        if (!(target instanceof ImageRenderTarget imageTarget) || imageTarget.getDevice() != this ||
            target != this.windowTarget && imageTarget.isWindow()) {
            throw Exceptions.newIllegalArgumentException("The target belongs to another device: {0}", target);
        }

        if (this.passActive) {
            throw Exceptions.newIllegalStateException("A pass runs on the device.");
        }

        this.passActive = true;
        this.pass.begin(imageTarget);

        return this.pass;
    }

    /**
     * Submits the commands issued so far: a software device has none pending.
     */
    @Override
    public void flush() {
    }

    /**
     * Inserts a fence after the commands issued so far and submits them.
     *
     * @return a fence that is signaled at once, closed by the caller
     */
    @Override
    public @NotNull GpuFence insertFence() {
        return new ImageFence();
    }

    /**
     * Marks the running pass as ended.
     */
    void endPass() {
        this.passActive = false;
    }

    /**
     * Stops counting a closed texture in the device's memory.
     *
     * @param layout the texture's layout
     */
    void releaseTexture(@NotNull TextureLayout layout) {
        this.textureBytes.addAndGet(-layout.getStoredSize());
    }

    /**
     * Stops counting a closed texture array in the device's memory.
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
}
