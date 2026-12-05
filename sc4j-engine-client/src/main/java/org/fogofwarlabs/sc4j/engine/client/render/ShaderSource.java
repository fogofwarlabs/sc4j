package org.fogofwarlabs.sc4j.engine.client.render;

import org.jetbrains.annotations.NotNull;

/**
 * Holds the sources of a {@link ShaderProgram} in one {@link ShaderLanguage}: a vertex and a fragment stage that a {@link GraphicsDevice}
 * compiles and links ({@link GraphicsDevice#createShaderProgram}).
 */
public final class ShaderSource {
    private final @NotNull ShaderLanguage language;
    private final @NotNull String vertexSource;
    private final @NotNull String fragmentSource;

    /**
     * Creates a {@link ShaderSource} instance.
     *
     * @param language       the language of both stages
     * @param vertexSource   the vertex stage source
     * @param fragmentSource the fragment stage source
     */
    public ShaderSource(@NotNull ShaderLanguage language, @NotNull String vertexSource, @NotNull String fragmentSource) {
        this.language       = language;
        this.vertexSource   = vertexSource;
        this.fragmentSource = fragmentSource;
    }

    /**
     * @return the language of both stages
     */
    public @NotNull ShaderLanguage getLanguage() {
        return this.language;
    }

    /**
     * @return the vertex stage source
     */
    public @NotNull String getVertexSource() {
        return this.vertexSource;
    }

    /**
     * @return the fragment stage source
     */
    public @NotNull String getFragmentSource() {
        return this.fragmentSource;
    }
}
