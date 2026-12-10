package org.fogofwarlabs.sc4j.engine.client.camera;

import org.fogofwarlabs.sc4j.engine.client.camera.scripted.SteppedScrollRate;

/**
 * Gives the distance of one update of a {@link CameraScroll}. A stepped rate ({@link SteppedScrollRate}) moves one table step per update and is
 * updated at each interface tick; a continuous rate ({@link ContinuousScrollRate}) moves by speed and time and is updated every frame.
 * <p>
 * The step is the acceleration of the scroll: {@code 0} on an update without movement, then one more on each moving update up to
 * {@link #getStepCount()} {@code - 1}.
 */
public interface ScrollRate {
    /**
     * @return the number of acceleration steps, at least {@code 1}
     */
    int getStepCount();

    /**
     * @return {@code true} if the rate moves a fixed step per interface tick, {@code false} if it moves by time every frame
     */
    boolean isStepped();


    /**
     * Reads the distance of an update of key scrolling.
     *
     * @param step         the acceleration step from {@code 0} through {@link #getStepCount()} {@code - 1}
     * @param milliseconds the time of the update in milliseconds
     * @param zoom         the camera's screen pixels per projected pixel
     * @return the distance on each moving axis in projected pixels
     */
    float getKeyDistance(int step, long milliseconds, float zoom);

    /**
     * Reads the distance of an update of edge scrolling.
     *
     * @param step         the acceleration step from {@code 0} through {@link #getStepCount()} {@code - 1}
     * @param milliseconds the time of the update in milliseconds
     * @param zoom         the camera's screen pixels per projected pixel
     * @return the distance on each moving axis in projected pixels
     */
    float getEdgeDistance(int step, long milliseconds, float zoom);
}
