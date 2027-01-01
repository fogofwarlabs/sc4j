package org.fogofwarlabs.sc4j.engine.client.camera.scripted;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.camera.CameraControl;
import org.fogofwarlabs.sc4j.engine.client.camera.CameraScroll;
import org.fogofwarlabs.sc4j.engine.simulation.StatePart;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Scrolls a {@link CameraControl} toward a target position in steps of a {@link ScrollStepTable}, one step per {@link #tick}. The target is aligned
 * down to the alignment. Each axis accelerates like a stepped {@link CameraScroll} up to the last step of the table and takes a smaller step
 * where the full one would pass the target; the position stays inside the camera's range. The arrival callback runs once, when the camera
 * reaches the target or stops moving; starting another scroll first runs a pending callback. The scroll stays active after arrival until
 * {@link #finish} or {@link #reset}.
 */
public final class CameraTargetScroll implements StatePart {
    private final int alignmentMask;
    private final int speed;
    private final @NotNull ScrollStepTable steps;

    private boolean active;
    private int targetX;
    private int targetY;
    private @Nullable Runnable callback;

    private float lastX;
    private float lastY;

    private int indexX;
    private int indexY;

    /**
     * Creates an inactive {@link CameraTargetScroll} instance.
     *
     * @param alignment the alignment of the target in pixels, a power of two
     * @param speed     the speed row of the step table
     * @param steps     the step table, read at every {@link #tick}
     * @throws IllegalArgumentException if the alignment is not a positive power of two or the speed row is outside the table
     */
    public CameraTargetScroll(int alignment, int speed, @NotNull ScrollStepTable steps) {
        if (alignment <= 0 || Integer.bitCount(alignment) != 1) {
            throw Exceptions.newIllegalArgumentException("Invalid target alignment {0}", alignment);
        }

        if (speed < 0 || speed >= steps.getSpeedCount()) {
            throw Exceptions.newIllegalArgumentException("Invalid scroll speed row {0}", speed);
        }

        this.alignmentMask = -alignment;
        this.speed         = speed;
        this.steps         = steps;

        this.active   = false;
        this.targetX  = 0;
        this.targetY  = 0;
        this.callback = null;

        this.lastX = Float.NaN;
        this.lastY = Float.NaN;

        this.indexX = 0;
        this.indexY = 0;
    }

    /**
     * @return {@code true} if a scroll is active, {@code false} otherwise
     */
    public boolean isActive() {
        return this.active;
    }


    /**
     * Starts a scroll; a pending callback of a previous scroll runs first.
     *
     * @param x        the target camera x
     * @param y        the target camera y
     * @param callback the action run once on arrival
     */
    public void start(int x, int y, @NotNull Runnable callback) {
        if (this.callback != null) {
            Runnable pending = this.callback;

            this.callback = null;

            pending.run();
        }

        this.active   = true;
        this.targetX  = x & this.alignmentMask;
        this.targetY  = y & this.alignmentMask;
        this.callback = callback;

        this.lastX = Float.NaN;
        this.lastY = Float.NaN;
    }

    /**
     * Runs one scroll tick: moves the camera one step toward the target and runs the arrival callback once the camera is there or stops.
     *
     * @param camera the camera
     * @return {@code true} if a scroll is active, {@code false} otherwise
     */
    public boolean tick(@NotNull CameraControl camera) {
        if (!this.active) {
            return false;
        }

        float x = camera.getX();
        float y = camera.getY();
        int directionX = (int) Math.signum(this.targetX - x);
        int directionY = (int) Math.signum(this.targetY - y);

        if (directionX == 0 && directionY == 0) {
            this.indexX = 0;
            this.indexY = 0;
        } else {
            int lastIndex = this.steps.getStepCount() - 1;

            this.indexX = Math.min(lastIndex, this.indexX + 1);
            this.indexY = Math.min(lastIndex, this.indexY + 1);
        }

        float distanceY = Math.abs(this.targetY - y);

        while (distanceY != 0 && this.indexY > 0 && this.steps.getStep(this.speed, this.indexY) > distanceY) {
            this.indexY--;
        }

        float distanceX = Math.abs(this.targetX - x);

        while (distanceX != 0 && this.indexX > 0 && this.steps.getStep(this.speed, this.indexX) > distanceX) {
            this.indexX--;
        }

        float movedX = CameraScroll.move(x, directionX, this.steps.getStep(this.speed, this.indexX), camera.getMinimumX(), camera.getMaximumX());
        float movedY = CameraScroll.move(y, directionY, this.steps.getStep(this.speed, this.indexY), camera.getMinimumY(), camera.getMaximumY());

        camera.moveTo(movedX, movedY);

        boolean stuck = movedX == this.lastX && movedY == this.lastY;
        boolean arrived = movedX == this.targetX && movedY == this.targetY;

        if (this.callback != null && (stuck || arrived)) {
            Runnable arrival = this.callback;

            this.callback = null;

            arrival.run();
        }

        this.lastX = movedX;
        this.lastY = movedY;

        return true;
    }


    /**
     * Ends the scroll.
     */
    public void finish() {
        this.active = false;
    }

    /**
     * Resets to the inactive state and drops a pending callback without running it.
     */
    public void reset() {
        this.active   = false;
        this.targetX  = 0;
        this.targetY  = 0;
        this.callback = null;

        this.lastX = Float.NaN;
        this.lastY = Float.NaN;

        this.indexX = 0;
        this.indexY = 0;
    }

    /**
     * Saves the current values, between two ticks.
     * <p>
     * Saves the scroll with its arrival callback. The callback runs again when the scroll arrives again after a restore.
     *
     * @return the saved values
     */
    @Override
    public StatePart.@NotNull SavedValues saveValues() {
        boolean savedActive = this.active;
        int savedTargetX = this.targetX;
        int savedTargetY = this.targetY;
        Runnable savedCallback = this.callback;
        float savedLastX = this.lastX;
        float savedLastY = this.lastY;
        int savedIndexX = this.indexX;
        int savedIndexY = this.indexY;

        return () -> {
            this.active   = savedActive;
            this.targetX  = savedTargetX;
            this.targetY  = savedTargetY;
            this.callback = savedCallback;

            this.lastX = savedLastX;
            this.lastY = savedLastY;

            this.indexX = savedIndexX;
            this.indexY = savedIndexY;
        };
    }
}
