package org.fogofwarlabs.sc4j.engine.client.camera;

import org.fogofwarlabs.sc4j.engine.client.camera.scripted.CameraTargetScroll;

/**
 * Moves a world camera for {@link CameraScroll}, {@link CameraTargetScroll}, {@link ViewJumps} and {@link CameraCommands}. The position is the
 * top-left corner of the shown area on the projected plane, in projected pixels, between a smallest and a largest position on each axis.
 */
public interface CameraControl {
    /**
     * @return the projected x shown at the left edge
     */
    float getX();

    /**
     * @return the projected y shown at the top edge
     */
    float getY();

    /**
     * @return the smallest x of the position
     */
    float getMinimumX();

    /**
     * @return the largest x of the position; at or below {@link #getMinimumX} the camera has no room to move on the axis
     */
    float getMaximumX();

    /**
     * @return the smallest y of the position
     */
    float getMinimumY();

    /**
     * @return the largest y of the position; at or below {@link #getMinimumY} the camera has no room to move on the axis
     */
    float getMaximumY();

    /**
     * @return the width of the shown area in projected pixels
     */
    float getViewWidth();

    /**
     * @return the height of the shown area in projected pixels
     */
    float getViewHeight();

    /**
     * @return the screen pixels per projected pixel
     */
    float getZoom();


    /**
     * Moves the top-left corner of the camera to a position, kept inside the map.
     *
     * @param x the projected x shown at the left edge
     * @param y the projected y shown at the top edge
     */
    void moveTo(float x, float y);
}
