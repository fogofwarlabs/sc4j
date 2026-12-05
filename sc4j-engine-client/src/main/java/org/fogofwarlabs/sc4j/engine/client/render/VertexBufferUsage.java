package org.fogofwarlabs.sc4j.engine.client.render;

/**
 * Names how often the vertices of a {@link VertexBuffer} change, so that the device keeps them where they draw fastest.
 */
public enum VertexBufferUsage {
    /**
     * Written once, drawn many times: a fixed quad.
     */
    STATIC,
    /**
     * Written now and then, drawn many times.
     */
    DYNAMIC,
    /**
     * Written for one or a few draws: the batches of a frame.
     */
    STREAM
}
