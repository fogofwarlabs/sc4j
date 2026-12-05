package org.fogofwarlabs.sc4j.engine.client.camera;

import org.jetbrains.annotations.NotNull;

/**
 * A camera of the camera scroll and jump tests: whole pixels from {@code 0} to a largest position, a fixed shown area and no zoom, as a game
 * with its own camera supplies its {@link CameraControl}. It moves to every position it is given; the scrolls keep it inside the range.
 */
public final class WholePixelCameraFixture implements CameraControl {
    private final int maximumX;
    private final int maximumY;

    private final int viewWidth;
    private final int viewHeight;

    private float x;
    private float y;

    /**
     * Creates a {@link WholePixelCameraFixture} instance.
     *
     * @param x          the projected x shown at the left edge
     * @param y          the projected y shown at the top edge
     * @param maximumX   the largest x of the position
     * @param maximumY   the largest y of the position
     * @param viewWidth  the width of the shown area in projected pixels
     * @param viewHeight the height of the shown area in projected pixels
     */
    public WholePixelCameraFixture(int x, int y, int maximumX, int maximumY, int viewWidth, int viewHeight) {
        this.maximumX = maximumX;
        this.maximumY = maximumY;

        this.viewWidth  = viewWidth;
        this.viewHeight = viewHeight;

        this.x = x;
        this.y = y;
    }

    /**
     * @return the projected x shown at the left edge
     */
    @Override
    public float getX() {
        return this.x;
    }

    /**
     * @return the projected y shown at the top edge
     */
    @Override
    public float getY() {
        return this.y;
    }

    /**
     * @return the smallest x of the position
     */
    @Override
    public float getMinimumX() {
        return 0;
    }

    /**
     * @return the largest x of the position; below {@link #getMinimumX} the camera has no room to move on the axis
     */
    @Override
    public float getMaximumX() {
        return this.maximumX;
    }

    /**
     * @return the smallest y of the position
     */
    @Override
    public float getMinimumY() {
        return 0;
    }

    /**
     * @return the largest y of the position; below {@link #getMinimumY} the camera has no room to move on the axis
     */
    @Override
    public float getMaximumY() {
        return this.maximumY;
    }

    /**
     * @return the width of the shown area in projected pixels
     */
    @Override
    public float getViewWidth() {
        return this.viewWidth;
    }

    /**
     * @return the height of the shown area in projected pixels
     */
    @Override
    public float getViewHeight() {
        return this.viewHeight;
    }

    /**
     * @return the screen pixels per projected pixel
     */
    @Override
    public float getZoom() {
        return 1;
    }

    /**
     * @return the position as its x and y, a new array
     */
    public float @NotNull [] getPosition() {
        return new float[]{this.x, this.y};
    }


    /**
     * Moves the camera to a position of the top-left corner; this camera takes every position, the scrolls keep it inside the range.
     *
     * @param x the projected x shown at the left edge
     * @param y the projected y shown at the top edge
     */
    @Override
    public void moveTo(float x, float y) {
        this.x = x;
        this.y = y;
    }
}
