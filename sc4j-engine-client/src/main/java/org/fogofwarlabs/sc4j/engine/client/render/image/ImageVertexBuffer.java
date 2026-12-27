package org.fogofwarlabs.sc4j.engine.client.render.image;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.VertexBuffer;
import org.fogofwarlabs.sc4j.engine.client.render.VertexLayout;
import org.jetbrains.annotations.NotNull;

import java.nio.FloatBuffer;

/**
 * Holds the capacity of a {@link VertexBuffer} of an {@link ImageGraphicsDevice}; its vertices are not kept.
 */
final class ImageVertexBuffer implements VertexBuffer {
    private final @NotNull ImageGraphicsDevice device;
    private final @NotNull VertexLayout layout;

    private int capacity;

    /**
     * Creates an {@link ImageVertexBuffer} instance without storage.
     *
     * @param device the device that created it
     * @param layout the layout of the vertices
     */
    ImageVertexBuffer(@NotNull ImageGraphicsDevice device, @NotNull VertexLayout layout) {
        this.device = device;
        this.layout = layout;

        this.capacity = 0;
    }

    /**
     * @return the layout of the vertices
     */
    @Override
    public @NotNull VertexLayout getLayout() {
        return this.layout;
    }

    /**
     * @return the vertices the storage holds, {@code 0} before the first {@link #allocate} or {@link #replace}
     */
    @Override
    public int getCapacity() {
        return this.capacity;
    }


    /**
     * Gives the buffer new storage of undefined contents for a number of vertices; a software buffer keeps only the count.
     *
     * @param vertexCount the number of vertices
     * @throws IllegalArgumentException if the count is negative
     */
    @Override
    public void allocate(int vertexCount) {
        if (vertexCount < 0) {
            throw Exceptions.newIllegalArgumentException("A vertex buffer holds no negative count: {0}", vertexCount);
        }

        this.setCapacity(vertexCount);
    }

    /**
     * Writes vertices into the storage: checks that they fit, and keeps none.
     *
     * @param firstVertex the first vertex written
     * @param vertices    whole vertices from the buffer's position to its limit
     * @throws IllegalArgumentException  if the floats are not whole vertices
     * @throws IndexOutOfBoundsException if the vertices do not fit the storage from the first vertex on
     */
    @Override
    public void write(int firstVertex, @NotNull FloatBuffer vertices) {
        int count = this.countVertices(vertices);

        if (firstVertex < 0 || firstVertex + count > this.capacity) {
            throw Exceptions.newIndexOutOfBoundsException("Vertices {0} to {1} are outside {2}.", firstVertex, firstVertex + count, this.capacity);
        }
    }

    /**
     * Gives the buffer new storage that holds exactly the given vertices: keeps their count.
     *
     * @param vertices whole vertices from the buffer's position to its limit
     * @throws IllegalArgumentException if the floats are not whole vertices
     */
    @Override
    public void replace(@NotNull FloatBuffer vertices) {
        this.setCapacity(this.countVertices(vertices));
    }

    private void setCapacity(int capacity) {
        int vertexBytes = this.layout.getStride() * Float.BYTES;

        this.device.resizeBuffer((long) this.capacity * vertexBytes, (long) capacity * vertexBytes);
        this.capacity = capacity;
    }

    private int countVertices(@NotNull FloatBuffer vertices) {
        if (vertices.remaining() % this.layout.getStride() != 0) {
            throw Exceptions.newIllegalArgumentException("{0} floats are not whole vertices of {1}.", vertices.remaining(), this.layout);
        }

        return vertices.remaining() / this.layout.getStride();
    }


    /**
     * Disposes resources: stops counting the storage in the device's memory; a software buffer holds no storage. Closing again does nothing.
     */
    @Override
    public void close() {
        this.setCapacity(0);
    }
}
