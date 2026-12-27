package org.fogofwarlabs.sc4j.engine.resource.graphics.build;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the result of an {@link AtlasPacker}: the size of the atlas and the place of each request, in request order.
 */
public final class AtlasPlan {
    private final int width;
    private final int height;

    private final int @NotNull [] xs;
    private final int @NotNull [] ys;

    /**
     * Creates an {@link AtlasPlan} instance.
     *
     * @param width  the width of the atlas
     * @param height the height of the atlas
     * @param xs     the left of each request's place, owned by the plan
     * @param ys     the top of each request's place, owned by the plan
     */
    AtlasPlan(int width, int height, int @NotNull [] xs, int @NotNull [] ys) {
        this.width  = width;
        this.height = height;

        this.xs = xs;
        this.ys = ys;
    }

    /**
     * @return the width of the atlas, at least {@code 1}
     */
    public int getWidth() {
        return this.width;
    }

    /**
     * @return the height of the atlas, at least {@code 1}
     */
    public int getHeight() {
        return this.height;
    }

    /**
     * @return the number of requests
     */
    public int getRequestCount() {
        return this.xs.length;
    }

    /**
     * Returns the left of a request's place.
     *
     * @param request the index of the request in the packed list
     * @return the left of the place
     * @throws IndexOutOfBoundsException if there is no such request
     */
    public int getX(int request) {
        this.checkRequest(request);

        return this.xs[request];
    }

    /**
     * Returns the top of a request's place.
     *
     * @param request the index of the request in the packed list
     * @return the top of the place
     * @throws IndexOutOfBoundsException if there is no such request
     */
    public int getY(int request) {
        this.checkRequest(request);

        return this.ys[request];
    }

    private void checkRequest(int request) {
        if (request < 0 || request >= this.xs.length) {
            throw Exceptions.newIndexOutOfBoundsException("No request {0}; the plan has {1}.", request, this.xs.length);
        }
    }
}
