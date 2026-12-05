package org.fogofwarlabs.sc4j.engine.client.render.image;

import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.jetbrains.annotations.NotNull;

/**
 * Holds a {@link ShaderProgram} of an {@link ImageGraphicsDevice} that runs nowhere: its uniform handles ignore their values, one shared
 * handle per uniform type.
 */
final class ImageShaderProgram implements ShaderProgram {
    private static final @NotNull IntUniform IGNORED_INT = value -> {
    };
    private static final @NotNull FloatUniform IGNORED_FLOAT = value -> {
    };
    private static final @NotNull Vector2Uniform IGNORED_VECTOR2 = (x, y) -> {
    };
    private static final @NotNull Vector4Uniform IGNORED_VECTOR4 = (x, y, z, w) -> {
    };

    private final @NotNull String name;

    /**
     * Creates an {@link ImageShaderProgram} instance.
     *
     * @param name the program name that failure messages start with
     */
    ImageShaderProgram(@NotNull String name) {
        this.name = name;
    }

    /**
     * @return the program name that failure messages start with
     */
    @Override
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * Finds the handle of an {@code int} or sampler uniform.
     *
     * @param name the uniform name as the shader sources declare it
     * @return a handle that ignores its values
     */
    @Override
    public @NotNull IntUniform getIntUniform(@NotNull String name) {
        return IGNORED_INT;
    }

    /**
     * Finds the handle of a {@code float} uniform.
     *
     * @param name the uniform name as the shader sources declare it
     * @return a handle that ignores its values
     */
    @Override
    public @NotNull FloatUniform getFloatUniform(@NotNull String name) {
        return IGNORED_FLOAT;
    }

    /**
     * Finds the handle of a {@code vec2} uniform.
     *
     * @param name the uniform name as the shader sources declare it
     * @return a handle that ignores its values
     */
    @Override
    public @NotNull Vector2Uniform getVector2Uniform(@NotNull String name) {
        return IGNORED_VECTOR2;
    }

    /**
     * Finds the handle of a {@code vec4} uniform.
     *
     * @param name the uniform name as the shader sources declare it
     * @return a handle that ignores its values
     */
    @Override
    public @NotNull Vector4Uniform getVector4Uniform(@NotNull String name) {
        return IGNORED_VECTOR4;
    }


    /**
     * Disposes resources: a program that runs nowhere holds none. Closing again does nothing.
     */
    @Override
    public void close() {
    }
}
