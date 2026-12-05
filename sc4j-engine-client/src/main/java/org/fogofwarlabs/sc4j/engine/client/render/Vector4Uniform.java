package org.fogofwarlabs.sc4j.engine.client.render;

/**
 * Sets a {@code vec4} uniform of a {@link ShaderProgram} ({@link ShaderProgram#getVector4Uniform}).
 */
public interface Vector4Uniform {
    /**
     * Sets the value; it applies to the program's next draw and stays until it is set again.
     *
     * @param x the first component
     * @param y the second component
     * @param z the third component
     * @param w the fourth component
     */
    void set(float x, float y, float z, float w);
}
