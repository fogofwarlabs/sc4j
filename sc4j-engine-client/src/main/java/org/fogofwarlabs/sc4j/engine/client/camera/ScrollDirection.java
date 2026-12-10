package org.fogofwarlabs.sc4j.engine.client.camera;

/**
 * Names a direction a held key scrolls the camera in, the action of the {@link StandardCameraDriver} key bindings. Each direction has a
 * horizontal and a vertical part of {@code -1}, {@code 0} or {@code 1}; held keys add their parts.
 */
public enum ScrollDirection {
    /**
     * Scrolls up.
     */
    UP(0, -1),
    /**
     * Scrolls down.
     */
    DOWN(0, 1),
    /**
     * Scrolls left.
     */
    LEFT(-1, 0),
    /**
     * Scrolls right.
     */
    RIGHT(1, 0),
    /**
     * Scrolls up and left.
     */
    UP_LEFT(-1, -1),
    /**
     * Scrolls up and right.
     */
    UP_RIGHT(1, -1),
    /**
     * Scrolls down and left.
     */
    DOWN_LEFT(-1, 1),
    /**
     * Scrolls down and right.
     */
    DOWN_RIGHT(1, 1);

    private final int horizontal;
    private final int vertical;

    ScrollDirection(int horizontal, int vertical) {
        this.horizontal = horizontal;
        this.vertical   = vertical;
    }

    /**
     * @return the horizontal part: {@code -1} left, {@code 1} right, else {@code 0}
     */
    public int getHorizontal() {
        return this.horizontal;
    }

    /**
     * @return the vertical part: {@code -1} up, {@code 1} down, else {@code 0}
     */
    public int getVertical() {
        return this.vertical;
    }
}
