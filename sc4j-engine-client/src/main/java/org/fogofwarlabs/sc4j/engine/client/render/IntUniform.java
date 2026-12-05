package org.fogofwarlabs.sc4j.engine.client.render;

/**
 * Sets an {@code int} or sampler uniform of a {@link ShaderProgram} ({@link ShaderProgram#getIntUniform}).
 */
public interface IntUniform {
    /**
     * Sets the value; it applies to the program's next draw and stays until it is set again.
     *
     * @param value the value, or the texture unit of a sampler
     */
    void set(int value);
}
