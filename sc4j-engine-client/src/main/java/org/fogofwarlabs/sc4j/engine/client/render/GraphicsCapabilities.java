package org.fogofwarlabs.sc4j.engine.client.render;

import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;

import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Holds the limits of a {@link GraphicsDevice}: the largest texture, texture array and viewport, the number of colour targets a pass writes at
 * once, the video memory it reports, the texel formats it stores natively, the shader languages it takes, whether it runs shaders and a
 * description of the device for logs.
 */
public final class GraphicsCapabilities {
    private final @NotNull String description;

    private final int maximumTextureSize;
    private final int maximumArrayLayers;
    private final int maximumViewportWidth;
    private final int maximumViewportHeight;
    private final int maximumColorTargets;

    private final long videoMemory;

    private final @NotNull Set<TexelFormat> nativeFormats;
    private final @NotNull Set<@NotNull ShaderLanguage> shaderLanguages;
    private final boolean runsShaders;

    /**
     * Creates a {@link GraphicsCapabilities} instance.
     *
     * @param description           the device's name and version for logs
     * @param maximumTextureSize    the largest width and height of a texture in texels
     * @param maximumArrayLayers    the largest number of layers of a texture array
     * @param maximumViewportWidth  the largest viewport width in pixels
     * @param maximumViewportHeight the largest viewport height in pixels
     * @param maximumColorTargets   the number of colour targets a pass writes at once
     * @param videoMemory           the video memory the device reports in bytes, {@code 0} if it reports none
     * @param nativeFormats         the formats the device stores as they are, copied
     * @param shaderLanguages       the languages of the shader sources the device takes, copied
     * @param runsShaders           {@code true} if the device runs the shader programs it creates, {@code false} if it only checks their language
     */
    public GraphicsCapabilities(@NotNull String description,
                                int maximumTextureSize, int maximumArrayLayers,
                                int maximumViewportWidth, int maximumViewportHeight, int maximumColorTargets,
                                long videoMemory,
                                @NotNull Set<TexelFormat> nativeFormats, @NotNull Set<@NotNull ShaderLanguage> shaderLanguages, boolean runsShaders) {
        this.description = description;

        this.maximumTextureSize    = maximumTextureSize;
        this.maximumArrayLayers    = maximumArrayLayers;
        this.maximumViewportWidth  = maximumViewportWidth;
        this.maximumViewportHeight = maximumViewportHeight;
        this.maximumColorTargets   = maximumColorTargets;

        this.videoMemory = videoMemory;

        this.nativeFormats   = nativeFormats.isEmpty() ? EnumSet.noneOf(TexelFormat.class) : EnumSet.copyOf(nativeFormats);
        this.shaderLanguages = Collections.unmodifiableSet(new LinkedHashSet<>(shaderLanguages));
        this.runsShaders     = runsShaders;
    }

    /**
     * @return the device's name and version for logs
     */
    public @NotNull String getDescription() {
        return this.description;
    }

    /**
     * @return the largest width and height of a texture in texels
     */
    public int getMaximumTextureSize() {
        return this.maximumTextureSize;
    }

    /**
     * @return the largest number of layers of a texture array
     */
    public int getMaximumArrayLayers() {
        return this.maximumArrayLayers;
    }

    /**
     * @return the largest viewport width in pixels
     */
    public int getMaximumViewportWidth() {
        return this.maximumViewportWidth;
    }

    /**
     * @return the largest viewport height in pixels
     */
    public int getMaximumViewportHeight() {
        return this.maximumViewportHeight;
    }

    /**
     * @return the number of colour targets a pass writes at once, at most {@link GraphicsDevice#MAXIMUM_COLOR_TARGETS}
     */
    public int getMaximumColorTargets() {
        return this.maximumColorTargets;
    }

    /**
     * @return the video memory the device reports in bytes, {@code 0} if it reports none
     */
    public long getVideoMemory() {
        return this.videoMemory;
    }

    /**
     * @return the languages of the shader sources the device takes ({@link GraphicsDevice#createShaderProgram}), unmodifiable
     */
    public @NotNull Set<@NotNull ShaderLanguage> getShaderLanguages() {
        return this.shaderLanguages;
    }

    /**
     * Checks whether the device stores texels of a format as they are. A texture of another format is stored converted
     * ({@link GraphicsDevice#createLayout}).
     *
     * @param format the format
     * @return {@code true} if the device stores the format as it is, {@code false} otherwise
     */
    public boolean isNative(@NotNull TexelFormat format) {
        return this.nativeFormats.contains(format);
    }

    /**
     * @return {@code true} if the device runs the shader programs it creates, {@code false} if it only checks their language
     */
    public boolean canRunShaders() {
        return this.runsShaders;
    }
}
