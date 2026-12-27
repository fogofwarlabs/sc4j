package org.fogofwarlabs.sc4j.launcher.ui.session;

import org.jetbrains.annotations.NotNull;

/**
 * Gives the speed at which a list scrolls while a selection drag holds the pointer past its top or bottom edge: proportional to the distance
 * past the edge, up to a top speed, upwards above the top edge and downwards below the bottom edge. Instances are immutable.
 */
final class EdgeScrollSpeed {
    /**
     * The speed of the chat log: 12 pixels per second for each pixel past the edge, at most 3000 pixels per second.
     */
    static final @NotNull EdgeScrollSpeed CHAT_LOG = new EdgeScrollSpeed(12.0, 3_000.0);

    private static final double NANOS_PER_SECOND = 1_000_000_000.0;

    private final double pixelsPerSecondPerPixel;
    private final double maximumPixelsPerSecond;

    /**
     * Creates a {@link EdgeScrollSpeed} instance.
     *
     * @param pixelsPerSecondPerPixel the speed for each pixel past the edge, in pixels per second
     * @param maximumPixelsPerSecond  the top speed, in pixels per second
     */
    EdgeScrollSpeed(double pixelsPerSecondPerPixel, double maximumPixelsPerSecond) {
        this.pixelsPerSecondPerPixel = pixelsPerSecondPerPixel;
        this.maximumPixelsPerSecond  = maximumPixelsPerSecond;
    }

    /**
     * Returns the speed for a pointer position relative to the edges of the list.
     *
     * @param distance the pixels the pointer is past an edge: negative above the top, positive below the bottom, {@code 0} between them
     * @return the speed in pixels per second, negative upwards and positive downwards
     */
    double getPixelsPerSecond(double distance) {
        double speed = Math.min(Math.abs(distance) * this.pixelsPerSecondPerPixel, this.maximumPixelsPerSecond);

        return Math.copySign(speed, distance);
    }

    /**
     * Returns how far the list scrolls in a time at the speed for a pointer position ({@link #getPixelsPerSecond}).
     *
     * @param distance     how far the pointer is past an edge, in pixels: negative above the top edge, positive below the bottom edge
     * @param elapsedNanos the time, in nanoseconds
     * @return the scrolled pixels, negative upwards and positive downwards
     */
    double getStep(double distance, long elapsedNanos) {
        return this.getPixelsPerSecond(distance) * elapsedNanos / NANOS_PER_SECOND;
    }
}
