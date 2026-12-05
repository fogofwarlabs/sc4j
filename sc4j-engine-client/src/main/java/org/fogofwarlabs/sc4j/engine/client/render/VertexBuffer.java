package org.fogofwarlabs.sc4j.engine.client.render;

import org.jetbrains.annotations.NotNull;

import java.nio.FloatBuffer;

/**
 * Holds vertices of one {@link VertexLayout} on a {@link GraphicsDevice} ({@link GraphicsDevice#createVertexBuffer}) that a {@link RenderPass}
 * draws as triangles ({@link RenderPass#draw}). It starts without storage.
 */
public interface VertexBuffer extends AutoCloseable {
    /**
     * @return the layout of the vertices
     */
    @NotNull VertexLayout getLayout();

    /**
     * @return the vertices the storage holds, {@code 0} before the first {@link #allocate} or {@link #replace}
     */
    int getCapacity();


    /**
     * Gives the buffer new storage for a number of vertices with undefined contents, for example to start a new round of a ring of batches
     * without waiting for draws that still read the old storage.
     *
     * @param vertexCount the number of vertices
     * @throws IllegalArgumentException if the count is negative
     * @throws IllegalStateException    if the buffer is closed
     */
    void allocate(int vertexCount);

    /**
     * Writes vertices into the storage.
     *
     * @param firstVertex the first vertex written
     * @param vertices    whole vertices from the buffer's position to its limit
     * @throws IllegalArgumentException  if the floats are not whole vertices
     * @throws IndexOutOfBoundsException if the vertices do not fit the storage from the first vertex on
     * @throws IllegalStateException     if the buffer is closed
     */
    void write(int firstVertex, @NotNull FloatBuffer vertices);

    /**
     * Gives the buffer new storage that holds exactly the given vertices.
     *
     * @param vertices whole vertices from the buffer's position to its limit
     * @throws IllegalArgumentException if the floats are not whole vertices
     * @throws IllegalStateException    if the buffer is closed
     */
    void replace(@NotNull FloatBuffer vertices);


    /**
     * Disposes resources: releases the storage. Closing again does nothing.
     */
    @Override
    void close();
}
