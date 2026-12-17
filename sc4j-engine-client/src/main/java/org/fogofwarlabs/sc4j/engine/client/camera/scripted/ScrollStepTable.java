package org.fogofwarlabs.sc4j.engine.client.camera.scripted;

/**
 * Gives the step of a stepped camera scroll in pixels by speed row and step index, for a {@link SteppedScrollRate} and a
 * {@link CameraTargetScroll}. The table has {@link #getSpeedCount()} rows of {@link #getStepCount()} steps each and is read at every update.
 */
public interface ScrollStepTable {
    /**
     * @return the number of speed rows, at least {@code 1}
     */
    int getSpeedCount();

    /**
     * @return the number of steps of every speed row, at least {@code 1}
     */
    int getStepCount();

    /**
     * Reads one step.
     *
     * @param speed the speed row from {@code 0} through {@link #getSpeedCount()} {@code - 1}
     * @param index the step index from {@code 0} through {@link #getStepCount()} {@code - 1}
     * @return the step in pixels
     */
    int getStep(int speed, int index);
}
