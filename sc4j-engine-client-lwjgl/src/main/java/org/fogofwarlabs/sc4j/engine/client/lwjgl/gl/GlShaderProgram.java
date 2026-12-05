package org.fogofwarlabs.sc4j.engine.client.lwjgl.gl;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Holds a linked OpenGL program ({@link GlShaderProgramUtils#linkProgram}): the {@link ShaderProgram} of the OpenGL device. A uniform handle
 * keeps its value until the program is next used for a draw ({@link #use}), which uploads the values set since; the program keeps the uploaded
 * values. A handle of a name without a location ({@code -1}) uploads nothing.
 */
final class GlShaderProgram implements ShaderProgram {
    /**
     * Holds the location of a uniform and whether its value changed since the last upload.
     */
    private abstract static class GlUniform {
        final int location;

        boolean changed;

        GlUniform(int location) {
            this.location = location;

            this.changed = false;
        }

        /**
         * Uploads the value to the current program if it changed since the last upload.
         */
        final void upload() {
            if (this.changed) {
                this.changed = false;
                this.write();
            }
        }

        /**
         * Uploads the value to the uniform's location in the current program.
         */
        abstract void write();
    }

    /**
     * An {@code int} or sampler uniform.
     */
    private static final class GlIntUniform extends GlUniform implements IntUniform {
        private int value;

        GlIntUniform(int location) {
            super(location);

            this.value = 0;
        }

        /**
         * Sets the value; it applies to the program's next draw and stays until it is set again.
         *
         * @param value the value, or the texture unit of a sampler
         */
        @Override
        public void set(int value) {
            this.value   = value;
            this.changed = this.location >= 0;
        }

        /**
         * Uploads the value to the uniform's location in the current program.
         */
        @Override
        void write() {
            glUniform1i(this.location, this.value);
        }
    }

    /**
     * A {@code float} uniform.
     */
    private static final class GlFloatUniform extends GlUniform implements FloatUniform {
        private float value;

        GlFloatUniform(int location) {
            super(location);

            this.value = 0;
        }

        /**
         * Sets the value; it applies to the program's next draw and stays until it is set again.
         *
         * @param value the value
         */
        @Override
        public void set(float value) {
            this.value   = value;
            this.changed = this.location >= 0;
        }

        /**
         * Uploads the value to the uniform's location in the current program.
         */
        @Override
        void write() {
            glUniform1f(this.location, this.value);
        }
    }

    /**
     * A {@code vec2} uniform.
     */
    private static final class GlVector2Uniform extends GlUniform implements Vector2Uniform {
        private float x;
        private float y;

        GlVector2Uniform(int location) {
            super(location);

            this.x = 0;
            this.y = 0;
        }

        /**
         * Sets the value; it applies to the program's next draw and stays until it is set again.
         *
         * @param x the first component
         * @param y the second component
         */
        @Override
        public void set(float x, float y) {
            this.x       = x;
            this.y       = y;
            this.changed = this.location >= 0;
        }

        /**
         * Uploads the value to the uniform's location in the current program.
         */
        @Override
        void write() {
            glUniform2f(this.location, this.x, this.y);
        }
    }

    /**
     * A {@code vec4} uniform.
     */
    private static final class GlVector4Uniform extends GlUniform implements Vector4Uniform {
        private float x;
        private float y;
        private float z;
        private float w;

        GlVector4Uniform(int location) {
            super(location);

            this.x = 0;
            this.y = 0;
            this.z = 0;
            this.w = 0;
        }

        /**
         * Sets the value; it applies to the program's next draw and stays until it is set again.
         *
         * @param x the first component
         * @param y the second component
         * @param z the third component
         * @param w the fourth component
         */
        @Override
        public void set(float x, float y, float z, float w) {
            this.x       = x;
            this.y       = y;
            this.z       = z;
            this.w       = w;
            this.changed = this.location >= 0;
        }

        /**
         * Uploads the value to the uniform's location in the current program.
         */
        @Override
        void write() {
            glUniform4f(this.location, this.x, this.y, this.z, this.w);
        }
    }

    private final @NotNull String name;
    private final int program;

    private final @NotNull Map<String, GlUniform> uniformsByKey;
    private final @NotNull List<GlUniform> uniforms;

    private boolean closed;

    /**
     * Creates a {@link GlShaderProgram} instance over a linked program, which it deletes when it closes.
     *
     * @param name    the program name
     * @param program the OpenGL program name
     */
    GlShaderProgram(@NotNull String name, int program) {
        this.name    = name;
        this.program = program;

        this.uniformsByKey = new HashMap<>();
        this.uniforms      = new ArrayList<>();

        this.closed = false;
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
     * @return the handle; one per name and type
     * @throws IllegalStateException if the program is closed
     */
    @Override
    public @NotNull IntUniform getIntUniform(@NotNull String name) {
        return (IntUniform) this.findUniform("int:" + name, name, GlIntUniform::new);
    }

    /**
     * Finds the handle of a {@code float} uniform.
     *
     * @param name the uniform name as the shader sources declare it
     * @return the handle; one per name and type
     * @throws IllegalStateException if the program is closed
     */
    @Override
    public @NotNull FloatUniform getFloatUniform(@NotNull String name) {
        return (FloatUniform) this.findUniform("float:" + name, name, GlFloatUniform::new);
    }

    /**
     * Finds the handle of a {@code vec2} uniform.
     *
     * @param name the uniform name as the shader sources declare it
     * @return the handle; one per name and type
     * @throws IllegalStateException if the program is closed
     */
    @Override
    public @NotNull Vector2Uniform getVector2Uniform(@NotNull String name) {
        return (Vector2Uniform) this.findUniform("vec2:" + name, name, GlVector2Uniform::new);
    }

    /**
     * Finds the handle of a {@code vec4} uniform.
     *
     * @param name the uniform name as the shader sources declare it
     * @return the handle; one per name and type
     * @throws IllegalStateException if the program is closed
     */
    @Override
    public @NotNull Vector4Uniform getVector4Uniform(@NotNull String name) {
        return (Vector4Uniform) this.findUniform("vec4:" + name, name, GlVector4Uniform::new);
    }

    private @NotNull GlUniform findUniform(@NotNull String key, @NotNull String name, @NotNull IntFunction<GlUniform> factory) {
        this.requireOpen();

        GlUniform uniform = this.uniformsByKey.get(key);

        if (uniform == null) {
            uniform = factory.apply(glGetUniformLocation(this.program, name));
            this.uniformsByKey.put(key, uniform);
            this.uniforms.add(uniform);
        }

        return uniform;
    }


    /**
     * Makes this program the one the following draws use and uploads the uniform values set since its last use.
     *
     * @throws IllegalStateException if the program is closed
     */
    void use() {
        this.requireOpen();

        glUseProgram(this.program);

        for (GlUniform uniform : this.uniforms) {
            uniform.upload();
        }
    }

    private void requireOpen() {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The shader program {0} is closed.", this.name);
        }
    }


    /**
     * Disposes resources: deletes the program. Closing again does nothing.
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;

        glDeleteProgram(this.program);
    }
}
