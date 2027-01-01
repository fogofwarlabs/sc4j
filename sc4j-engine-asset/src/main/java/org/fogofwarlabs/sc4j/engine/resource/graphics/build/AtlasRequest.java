package org.fogofwarlabs.sc4j.engine.resource.graphics.build;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.Nullable;

/**
 * Asks an {@link AtlasPacker} for a place of a rectangle. Requests with equal content keys ({@link Object#equals}) show the same pixels and
 * share one place.
 */
public final class AtlasRequest {
    private final int width;
    private final int height;
    private final @Nullable Object contentKey;

    /**
     * Creates an {@link AtlasRequest} instance.
     *
     * @param width      the width of the rectangle, at least {@code 0}
     * @param height     the height of the rectangle, at least {@code 0}
     * @param contentKey the key of the rectangle's pixels, or {@code null} for pixels no other request shares
     * @throws IllegalArgumentException if the size is negative
     */
    public AtlasRequest(int width, int height, @Nullable Object contentKey) {
        if (width < 0 || height < 0) {
            throw Exceptions.newIllegalArgumentException("An atlas rectangle must not be negative: {0}x{1}", width, height);
        }

        this.width      = width;
        this.height     = height;
        this.contentKey = contentKey;
    }

    /**
     * @return the width of the rectangle
     */
    public int getWidth() {
        return this.width;
    }

    /**
     * @return the height of the rectangle
     */
    public int getHeight() {
        return this.height;
    }

    /**
     * @return the key of the rectangle's pixels, or {@code null} if no other request shares them
     */
    public @Nullable Object findContentKey() {
        return this.contentKey;
    }
}
