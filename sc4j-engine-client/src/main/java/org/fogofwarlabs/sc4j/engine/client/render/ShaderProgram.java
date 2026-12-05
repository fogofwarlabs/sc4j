package org.fogofwarlabs.sc4j.engine.client.render;

import org.jetbrains.annotations.NotNull;

/**
 * Holds a linked shader program of a {@link GraphicsDevice}: a vertex and a fragment stage that a {@link RenderPass} draws with
 * ({@link RenderPass#setProgram}). Its uniforms are typed handles found by name; a value set on a handle stays with the program and applies to
 * every later draw with it.
 * <p>
 * A name the program does not use (unknown, or removed by the shader compiler) gives a handle whose values are ignored. A sampler uniform is an
 * {@link IntUniform} holding the texture unit.
 */
public interface ShaderProgram extends AutoCloseable {
    /**
     * @return the program name that failure messages start with
     */
    @NotNull String getName();

    /**
     * Finds the handle of an {@code int} or sampler uniform.
     *
     * @param name the uniform name as the shader sources declare it
     * @return the handle; one per name and type
     * @throws IllegalStateException if the program is closed
     */
    @NotNull IntUniform getIntUniform(@NotNull String name);

    /**
     * Finds the handle of a {@code float} uniform.
     *
     * @param name the uniform name as the shader sources declare it
     * @return the handle; one per name and type
     * @throws IllegalStateException if the program is closed
     */
    @NotNull FloatUniform getFloatUniform(@NotNull String name);

    /**
     * Finds the handle of a {@code vec2} uniform.
     *
     * @param name the uniform name as the shader sources declare it
     * @return the handle; one per name and type
     * @throws IllegalStateException if the program is closed
     */
    @NotNull Vector2Uniform getVector2Uniform(@NotNull String name);

    /**
     * Finds the handle of a {@code vec4} uniform.
     *
     * @param name the uniform name as the shader sources declare it
     * @return the handle; one per name and type
     * @throws IllegalStateException if the program is closed
     */
    @NotNull Vector4Uniform getVector4Uniform(@NotNull String name);


    /**
     * Disposes resources: deletes the program. Closing again does nothing.
     */
    @Override
    void close();
}
