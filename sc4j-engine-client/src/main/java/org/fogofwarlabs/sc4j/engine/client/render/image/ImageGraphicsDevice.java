package org.fogofwarlabs.sc4j.engine.client.render.image;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.util.EnumSet;
import java.util.Set;

/**
 * Draws into pictures in memory without a GPU: the {@link GraphicsDevice} of the headless platform. The window target is a picture of a fixed
 * size ({@link #getWindowImage()}), textures are pictures ({@link TextureFormat#RGBA8}, {@link TextureFormat#RG8} and {@link TextureFormat#R8})
 * and canvases are {@link ImageCanvas}es.
 * <p>
 * Render passes clear and copy pictures but run no shader. Texture arrays, texture buffers and vertex buffers keep only their sizes, and shader
 * programs of {@link ShaderLanguage#GLSL_330} sources are not compiled. The device has no shared context, its timestamps read {@code 0} and it
 * reports no video memory.
 */
public final class ImageGraphicsDevice implements GraphicsDevice {
    private static final @NotNull String DESCRIPTION = "SC4J software device";
    private static final int MAXIMUM_TEXTURE_SIZE = 16384;
    /**
     * The video memory the device reports: none.
     */
    private static final long VIDEO_MEMORY = 0;

    private final @NotNull BufferedImage windowImage;
    private final @NotNull GraphicsCapabilities capabilities;

    private final @NotNull ImageRenderTarget windowTarget;
    private final @NotNull ImageRenderPass pass;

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
                                                     MAXIMUM_TEXTURE_SIZE, MAXIMUM_TEXTURE_SIZE, MAXIMUM_TEXTURE_SIZE, MAXIMUM_COLOR_TARGETS,
                                                     VIDEO_MEMORY,
                                                     EnumSet.of(TextureFormat.RGBA8, TextureFormat.R8, TextureFormat.RG8),
                                                     Set.of(ShaderLanguage.GLSL_330));

        this.windowTarget = new ImageRenderTarget(this, true);
        this.pass         = new ImageRenderPass(this);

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
     * Creates an {@link ImageCanvas} instance that draws into the window picture, which it paints opaque black.
     *
     * @return the created {@link ImageCanvas} instance, closed by the caller
     */
    @Override
    public @NotNull ImageCanvas createCanvas() {
        return new ImageCanvas(this);
    }

    /**
     * Creates an {@link ImageTexture} instance with transparent texels.
     *
     * @param width    the width in texels
     * @param height   the height in texels
     * @param format   the texel format
     * @param sampling the sampling
     * @return the created {@link ImageTexture} instance, closed by the caller
     * @throws IllegalArgumentException if a dimension is not positive or above the device's limit, or the device does not take the format
     */
    @Override
    public @NotNull ImageTexture createTexture(int width, int height, @NotNull TextureFormat format, @NotNull TextureSampling sampling) {
        this.requireTextureSize(width, height);

        if (!this.capabilities.isSupported(format)) {
            throw Exceptions.newIllegalArgumentException("The software device does not draw {0} textures.", format);
        }

        return new ImageTexture(this, width, height, format, sampling);
    }

    /**
     * Creates a {@link TextureArray} instance that keeps only its size.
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
        this.requireTextureSize(width, height);

        if (layerCount <= 0 || !this.capabilities.isSupported(format)) {
            throw Exceptions.newIllegalArgumentException("The software device takes no {0} array of {1} layers.", format, layerCount);
        }

        return new ImageTextureArray(width, height, layerCount, format, sampling);
    }

    /**
     * Creates a {@link TextureBuffer} instance that keeps only its texel count.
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

        return new ImageTextureBuffer(format);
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
        return new ImageVertexBuffer(layout);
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
     * Marks the running pass as ended.
     */
    void endPass() {
        this.passActive = false;
    }

    private void requireTextureSize(int width, int height) {
        if (width <= 0 || height <= 0 || width > MAXIMUM_TEXTURE_SIZE || height > MAXIMUM_TEXTURE_SIZE) {
            throw Exceptions.newIllegalArgumentException("A texture of {0} by {1} is outside 1 to {2}.", width, height, MAXIMUM_TEXTURE_SIZE);
        }
    }
}
