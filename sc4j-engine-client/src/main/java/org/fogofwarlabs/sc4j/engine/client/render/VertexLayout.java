package org.fogofwarlabs.sc4j.engine.client.render;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/**
 * Holds the attributes of the vertices of a {@link VertexBuffer}: interleaved {@code float} attributes at the shader input locations {@code 0}
 * onward, each of one to four components, in declaration order without gaps.
 */
public final class VertexLayout {
    /**
     * The most attributes a vertex has.
     */
    public static final int MAXIMUM_ATTRIBUTES = 16;
    /**
     * The most components of one attribute ({@code vec4}).
     */
    public static final int MAXIMUM_COMPONENTS = 4;

    /**
     * Creates a {@link VertexLayout} instance. A layout has {@code 1} to {@link #MAXIMUM_ATTRIBUTES} attributes of {@code 1} to
     * {@link #MAXIMUM_COMPONENTS} components each.
     *
     * @param componentCounts the components of each attribute, by shader input location
     * @return the created {@link VertexLayout} instance
     * @throws IllegalArgumentException if the attribute count or a component count is outside its range
     */
    public static @NotNull VertexLayout of(int @NotNull ... componentCounts) {
        if (componentCounts.length == 0 || componentCounts.length > MAXIMUM_ATTRIBUTES) {
            throw Exceptions.newIllegalArgumentException("A vertex layout has 1 to {0} attributes, not {1}.", MAXIMUM_ATTRIBUTES,
                                                         componentCounts.length);
        }

        int[] offsets = new int[componentCounts.length];
        int stride = 0;

        for (int index = 0; index < componentCounts.length; index++) {
            int components = componentCounts[index];

            if (components < 1 || components > MAXIMUM_COMPONENTS) {
                throw Exceptions.newIllegalArgumentException("Vertex attribute {0} has {1} components.", index, components);
            }

            offsets[index] = stride;
                             stride += components;
        }

        return new VertexLayout(componentCounts.clone(), offsets, stride);
    }

    private final int @NotNull [] componentCounts;
    private final int @NotNull [] offsets;
    private final int stride;

    private VertexLayout(int @NotNull [] componentCounts, int @NotNull [] offsets, int stride) {
        this.componentCounts = componentCounts;
        this.offsets         = offsets;
        this.stride          = stride;
    }

    /**
     * @return the number of attributes
     */
    public int getAttributeCount() {
        return this.componentCounts.length;
    }

    /**
     * Returns the components of an attribute.
     *
     * @param attribute the attribute's shader input location
     * @return the component count, {@code 1} to {@link #MAXIMUM_COMPONENTS}
     * @throws IndexOutOfBoundsException if the layout has no such attribute
     */
    public int getComponentCount(int attribute) {
        return this.componentCounts[attribute];
    }

    /**
     * Returns where an attribute starts within a vertex.
     *
     * @param attribute the attribute's shader input location
     * @return the offset in floats from the start of the vertex
     * @throws IndexOutOfBoundsException if the layout has no such attribute
     */
    public int getOffset(int attribute) {
        return this.offsets[attribute];
    }

    /**
     * @return the floats of one vertex
     */
    public int getStride() {
        return this.stride;
    }


    /**
     * Indicates whether some other object is "equal to" this one.
     *
     * @param other the reference object with which to compare
     * @return {@code true} if this object is the same as the other argument, {@code false} otherwise
     * @implSpec Two layouts are equal when their attributes have the same component counts.
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof VertexLayout layout && Arrays.equals(this.componentCounts, layout.componentCounts);
    }

    /**
     * Returns a hash code value for the object.
     *
     * @return a hash code value for this object
     * @implSpec Combines the component counts, consistent with {@link #equals(Object)}.
     */
    @Override
    public int hashCode() {
        return Arrays.hashCode(this.componentCounts);
    }

    /**
     * {@return a string representation of the object}
     *
     * @implSpec Returns {@code VertexLayout} followed by the component counts.
     */
    @Override
    public @NotNull String toString() {
        return "VertexLayout" + Arrays.toString(this.componentCounts);
    }
}
