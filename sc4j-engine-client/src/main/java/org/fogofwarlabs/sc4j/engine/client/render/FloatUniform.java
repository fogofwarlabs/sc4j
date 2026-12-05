package org.fogofwarlabs.sc4j.engine.client.render;

/**
 * Sets a {@code float} uniform of a {@link ShaderProgram} ({@link ShaderProgram#getFloatUniform}).
 */
public interface FloatUniform {
    /**
     * Sets the value; it applies to the program's next draw and stays until it is set again.
     *
     * @param value the value
     */
    void set(float value);
}
