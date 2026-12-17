package org.fogofwarlabs.sc4j.engine.client.render;

import org.jetbrains.annotations.NotNull;

import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Holds the limits of a {@link GraphicsDevice}: the largest texture and viewport, the number of colour targets a pass writes at once, the video
 * memory it reports, the texture formats it takes, the shader languages it compiles and a description of the device for logs.
 */
public final class GraphicsCapabilities {
    private final @NotNull String description;

    private final int maximumTextureSize;
    private final int maximumViewportWidth;
    private final int maximumViewportHeight;
    private final int maximumColorTargets;

    private final long videoMemory;

    private final @NotNull Set<TextureFormat> formats;
    private final @NotNull Set<@NotNull ShaderLanguage> shaderLanguages;

    /**
     * Creates a {@link GraphicsCapabilities} instance.
     *
     * @param description           the device's name and version for logs
     * @param maximumTextureSize    the largest width and height of a texture in texels
     * @param maximumViewportWidth  the largest viewport width in pixels
     * @param maximumViewportHeight the largest viewport height in pixels
     * @param maximumColorTargets   the number of colour targets a pass writes at once
     * @param videoMemory           the video memory the device reports in bytes, {@code 0} if it reports none
     * @param formats               the formats textures may have, copied
     * @param shaderLanguages       the languages of the shader sources the device compiles, copied
     */
    public GraphicsCapabilities(@NotNull String description,
                                int maximumTextureSize, int maximumViewportWidth, int maximumViewportHeight, int maximumColorTargets,
                                long videoMemory,
                                @NotNull Set<TextureFormat> formats, @NotNull Set<@NotNull ShaderLanguage> shaderLanguages) {
        this.description = description;

        this.maximumTextureSize    = maximumTextureSize;
        this.maximumViewportWidth  = maximumViewportWidth;
        this.maximumViewportHeight = maximumViewportHeight;
        this.maximumColorTargets   = maximumColorTargets;

        this.videoMemory = videoMemory;

        this.formats         = formats.isEmpty() ? EnumSet.noneOf(TextureFormat.class) : EnumSet.copyOf(formats);
        this.shaderLanguages = Collections.unmodifiableSet(new LinkedHashSet<>(shaderLanguages));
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
     * @return the languages of the shader sources the device compiles ({@link GraphicsDevice#createShaderProgram}), unmodifiable
     */
    public @NotNull Set<@NotNull ShaderLanguage> getShaderLanguages() {
        return this.shaderLanguages;
    }

    /**
     * Checks whether the device creates textures of a format.
     *
     * @param format the format
     * @return {@code true} if the device creates textures of the format, {@code false} otherwise
     */
    public boolean isSupported(@NotNull TextureFormat format) {
        return this.formats.contains(format);
    }
}
