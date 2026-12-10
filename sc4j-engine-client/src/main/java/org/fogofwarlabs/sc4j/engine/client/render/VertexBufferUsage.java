package org.fogofwarlabs.sc4j.engine.client.render;

/**
 * Names how often the vertices of a {@link VertexBuffer} change.
 */
public enum VertexBufferUsage {
    /**
     * Written once, drawn many times.
     */
    STATIC,
    /**
     * Written now and then, drawn many times.
     */
    DYNAMIC,
    /**
     * Written for one or a few draws.
     */
    STREAM
}
