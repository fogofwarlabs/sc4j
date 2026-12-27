package org.fogofwarlabs.sc4j.engine.client.lwjgl.gl;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.VertexBuffer;
import org.fogofwarlabs.sc4j.engine.client.render.VertexBufferUsage;
import org.fogofwarlabs.sc4j.engine.client.render.VertexLayout;
import org.jetbrains.annotations.NotNull;

import java.nio.FloatBuffer;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Holds an OpenGL vertex buffer with the vertex array that describes its {@link VertexLayout}: the {@link VertexBuffer} of the OpenGL device.
 * The vertex array belongs to the context that created it.
 */
final class GlVertexBuffer implements VertexBuffer {
    private final @NotNull GlGraphicsDevice device;

    private final @NotNull VertexLayout layout;
    private final int usage;

    private final int vertexArray;
    private final int buffer;

    private int capacity;

    private boolean closed;

    /**
     * Creates a {@link GlVertexBuffer} instance without storage and binds its attributes to the buffer.
     *
     * @param device the device that creates it, whose staging memory its writes use
     * @param layout the layout of the vertices
     * @param usage  how often the vertices change
     */
    GlVertexBuffer(@NotNull GlGraphicsDevice device, @NotNull VertexLayout layout, @NotNull VertexBufferUsage usage) {
        this.device = device;

        this.layout = layout;
        this.usage  = GlFormatUtils.toBufferUsage(usage);

        this.vertexArray = glGenVertexArrays();
        this.buffer      = glGenBuffers();

        this.capacity = 0;

        this.closed = false;

        int stride = layout.getStride() * Float.BYTES;

        glBindVertexArray(this.vertexArray);
        glBindBuffer(GL_ARRAY_BUFFER, this.buffer);

        for (int attribute = 0; attribute < layout.getAttributeCount(); attribute++) {
            glEnableVertexAttribArray(attribute);
            glVertexAttribPointer(attribute, layout.getComponentCount(attribute), GL_FLOAT, false,
                                  stride, (long) layout.getOffset(attribute) * Float.BYTES);
        }

        glBindVertexArray(0);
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
     * Gives the buffer new storage of undefined contents for a number of vertices, without waiting for draws that still read the old storage.
     *
     * @param vertexCount the number of vertices
     * @throws IllegalArgumentException if the count is negative
     * @throws IllegalStateException    if the buffer is closed
     */
    @Override
    public void allocate(int vertexCount) {
        if (vertexCount < 0) {
            throw Exceptions.newIllegalArgumentException("A vertex buffer holds no negative count: {0}", vertexCount);
        }

        this.bind();
        glBufferData(GL_ARRAY_BUFFER, (long) vertexCount * this.layout.getStride() * Float.BYTES, this.usage);

        this.setCapacity(vertexCount);
    }

    /**
     * Writes vertices into the storage.
     *
     * @param firstVertex the first vertex written
     * @param vertices    whole vertices from the buffer's position to its limit
     * @throws IllegalArgumentException  if the floats are not whole vertices
     * @throws IndexOutOfBoundsException if the vertices do not fit the storage from the first vertex on
     * @throws IllegalStateException     if the buffer is closed
     */
    @Override
    public void write(int firstVertex, @NotNull FloatBuffer vertices) {
        int count = this.countVertices(vertices);

        if (firstVertex < 0 || firstVertex + count > this.capacity) {
            throw Exceptions.newIndexOutOfBoundsException("Vertices {0} to {1} are outside {2}.", firstVertex, firstVertex + count, this.capacity);
        }

        this.bind();
        glBufferSubData(GL_ARRAY_BUFFER, (long) firstVertex * this.layout.getStride() * Float.BYTES, this.device.stageFloats(vertices));
    }

    /**
     * Gives the buffer new storage that holds exactly the given vertices.
     *
     * @param vertices whole vertices from the buffer's position to its limit
     * @throws IllegalArgumentException if the floats are not whole vertices
     * @throws IllegalStateException    if the buffer is closed
     */
    @Override
    public void replace(@NotNull FloatBuffer vertices) {
        int count = this.countVertices(vertices);

        this.bind();
        glBufferData(GL_ARRAY_BUFFER, this.device.stageFloats(vertices), this.usage);

        this.setCapacity(count);
    }

    private void setCapacity(int capacity) {
        int vertexBytes = this.layout.getStride() * Float.BYTES;

        this.device.resizeBuffer((long) this.capacity * vertexBytes, (long) capacity * vertexBytes);
        this.capacity = capacity;
    }

    /**
     * Binds the vertex array for a draw.
     */
    void bindArray() {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The vertex buffer is closed.");
        }

        glBindVertexArray(this.vertexArray);
    }

    private int countVertices(@NotNull FloatBuffer vertices) {
        if (vertices.remaining() % this.layout.getStride() != 0) {
            throw Exceptions.newIllegalArgumentException("{0} floats are not whole vertices of {1}.", vertices.remaining(), this.layout);
        }

        return vertices.remaining() / this.layout.getStride();
    }

    private void bind() {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The vertex buffer is closed.");
        }

        glBindBuffer(GL_ARRAY_BUFFER, this.buffer);
    }


    /**
     * Disposes resources: deletes the buffer and its vertex array and stops counting the storage in the device's memory. Closing again does
     * nothing.
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;

        glDeleteBuffers(this.buffer);
        glDeleteVertexArrays(this.vertexArray);
        this.setCapacity(0);
    }
}
