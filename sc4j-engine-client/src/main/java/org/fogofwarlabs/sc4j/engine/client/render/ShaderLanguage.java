package org.fogofwarlabs.sc4j.engine.client.render;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Names the language of a {@link ShaderSource}: a language name and its version, for example GLSL {@code 330} (core profile). A
 * {@link GraphicsDevice} lists the languages it compiles ({@link GraphicsCapabilities#getShaderLanguages}); a renderer picks the sources of one
 * of them.
 */
public final class ShaderLanguage {
    /**
     * The name of the OpenGL shading language, core profile.
     */
    public static final @NotNull String GLSL = "GLSL";
    /**
     * The OpenGL shading language 3.30, core profile: the language that every OpenGL device of the engine compiles.
     */
    public static final @NotNull ShaderLanguage GLSL_330 = new ShaderLanguage(GLSL, 330);

    private static final int HASH_MULTIPLIER = 31;

    /**
     * Creates a {@link ShaderLanguage} instance.
     *
     * @param name    the language name, for example {@link #GLSL}
     * @param version the version as the language's sources declare it, for example {@code 450}
     * @return the created {@link ShaderLanguage} instance
     */
    public static @NotNull ShaderLanguage of(@NotNull String name, int version) {
        return new ShaderLanguage(name, version);
    }


    private final @NotNull String name;
    private final int version;

    private ShaderLanguage(@NotNull String name, int version) {
        this.name    = name;
        this.version = version;
    }

    /**
     * @return the language name, for example {@link #GLSL}
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the version as the language's sources declare it, for example {@code 330}
     */
    public int getVersion() {
        return this.version;
    }


    /**
     * Indicates whether some other object is "equal to" this one.
     *
     * @param other the reference object with which to compare
     * @return {@code true} if this object is the same as the other argument, {@code false} otherwise
     * @implSpec Two languages are equal when their names and versions are equal.
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof ShaderLanguage language && this.name.equals(language.name) && this.version == language.version;
    }

    /**
     * Returns a hash code value for the object.
     *
     * @return a hash code value for this object
     * @implSpec Combines the name and the version, consistent with {@link #equals(Object)}.
     */
    @Override
    public int hashCode() {
        return this.name.hashCode() * HASH_MULTIPLIER + this.version;
    }

    /**
     * {@return a string representation of the object}
     *
     * @implSpec Returns the name and the version, separated by a space.
     */
    @Override
    public @NotNull String toString() {
        return this.name + " " + this.version;
    }
}
