package org.fogofwarlabs.sc4j.engine.client.render;

/**
 * Sets a {@code vec2} uniform of a {@link ShaderProgram} ({@link ShaderProgram#getVector2Uniform}).
 */
public interface Vector2Uniform {
    /**
     * Sets the value; it applies to the program's next draw and stays until it is set again.
     *
     * @param x the first component
     * @param y the second component
     */
    void set(float x, float y);
}
