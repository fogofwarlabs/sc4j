package org.fogofwarlabs.sc4j.engine.client.camera;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.camera.scripted.CameraTargetScroll;
import org.fogofwarlabs.sc4j.engine.client.projection.WorldProjection;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the world camera of a client: the position of the top-left corner of the screen area that shows the map on the projected plane of
 * the client's {@link WorldProjection} and the zoom (screen pixels per projected pixel) between a lower and an upper limit. The camera keeps
 * the shown area inside the map's bounds on the projected plane (the box of the projected map) and the centre of the shown area over the map,
 * so a turned map (a diamond in the isometric projection) never leaves more than about half the screen empty at the corners of its box. On an
 * axis on which the map is shorter than the shown area the camera has no room: the shown area is centred over the map, or starts at its left
 * or top edge ({@link #setMapAlignment}). Every change clamps the camera at once. With the top-down square projection the projected plane is
 * the world plane, and the box is the map.
 * <p>
 * Parts of the screen area may be covered, for example by a HUD over its top and bottom rows: the view insets ({@link #setViewInsets}) leave
 * the free part of the screen area, the shown area ({@link #getShownX}, {@link #getShownWidth}), and the camera keeps that part inside the
 * map's bounds and centred over the map instead of the whole screen area, so the covered rows may show past the map's edge. Without insets the
 * shown area is the whole screen area.
 * <p>
 * The camera keeps its view in its {@link ViewTransform} ({@link #getTransform}), the one state the world layers draw through and the
 * pointer maps back through.
 * <p>
 * The camera is the engine's {@link CameraControl}: a {@link CameraScroll} scrolls it by keys and at the screen edges, a {@link CameraTargetScroll}
 * and {@link ViewJumps} move it. The client's slash commands ({@link CameraCommands}) change the zoom and its limits.
 */
public final class Camera implements CameraControl {
    /**
     * The default lower zoom limit.
     */
    public static final float DEFAULT_MINIMUM_ZOOM = 0.5f;
    /**
     * The default upper zoom limit.
     */
    public static final float DEFAULT_MAXIMUM_ZOOM = 2;

    /**
     * Finds the smallest camera position on one axis: the lower bound, or the aligned position when the shown length is at least the length of
     * the bounds.
     *
     * @param shown     the shown length in projected pixels
     * @param minimum   the lower bound on the axis
     * @param maximum   the upper bound on the axis
     * @param alignment the place of the shown area over shorter bounds
     * @return the smallest position
     */
    private static float findMinimumPosition(float shown, float minimum, float maximum, @NotNull MapAlignment alignment) {
        float size = maximum - minimum;

        if (shown < size || alignment == MapAlignment.START) {
            return minimum;
        }

        return minimum + (size - shown) / 2;
    }

    /**
     * Finds the largest camera position on one axis: the upper bound less the shown length, or the aligned position when the shown length is
     * at least the length of the bounds.
     *
     * @param shown     the shown length in projected pixels
     * @param minimum   the lower bound on the axis
     * @param maximum   the upper bound on the axis
     * @param alignment the place of the shown area over shorter bounds
     * @return the largest position
     */
    private static float findMaximumPosition(float shown, float minimum, float maximum, @NotNull MapAlignment alignment) {
        float size = maximum - minimum;

        if (shown < size) {
            return maximum - shown;
        }

        return alignment == MapAlignment.START ? minimum : minimum + (size - shown) / 2;
    }

    /**
     * Finds the free length of one axis of the screen area between its insets.
     *
     * @param length the length of the screen area in pixels
     * @param start  the covered pixels at the start
     * @param end    the covered pixels at the end
     * @return the free length in pixels, at least one pixel
     */
    private static float findFreeLength(int length, float start, float end) {
        return Math.max(length - start - end, 1);
    }


    private final @NotNull WorldProjection projection;

    private final int mapWidth;
    private final int mapHeight;

    private final float boundsLeft;
    private final float boundsTop;
    private final float boundsRight;
    private final float boundsBottom;

    private final @NotNull ViewTransform transform;

    private float minimumZoom;
    private float maximumZoom;

    private @NotNull MapAlignment mapAlignment;

    private float insetLeft;
    private float insetTop;
    private float insetRight;
    private float insetBottom;

    /**
     * Creates a {@link Camera} instance at the top-left corner of a map's projected bounds without zoom, with the default zoom limits, centred
     * over a map shorter than the shown area ({@link MapAlignment#CENTER}).
     *
     * @param projection the projection of the client's world view
     * @param mapWidth   the map width in world units
     * @param mapHeight  the map height in world units
     * @throws IllegalArgumentException if a map size is not positive
     */
    public Camera(@NotNull WorldProjection projection, int mapWidth, int mapHeight) {
        if (mapWidth <= 0 || mapHeight <= 0) {
            throw Exceptions.newIllegalArgumentException("Invalid map size {0}x{1}", mapWidth, mapHeight);
        }

        this.projection = projection;

        this.mapWidth  = mapWidth;
        this.mapHeight = mapHeight;

        this.boundsLeft   = projection.getProjectedLeft(mapWidth, mapHeight);
        this.boundsTop    = projection.getProjectedTop(mapWidth, mapHeight);
        this.boundsRight  = projection.getProjectedRight(mapWidth, mapHeight);
        this.boundsBottom = projection.getProjectedBottom(mapWidth, mapHeight);

        this.transform = new ViewTransform(projection);

        this.minimumZoom = DEFAULT_MINIMUM_ZOOM;
        this.maximumZoom = DEFAULT_MAXIMUM_ZOOM;

        this.mapAlignment = MapAlignment.CENTER;

        this.insetLeft   = 0;
        this.insetTop    = 0;
        this.insetRight  = 0;
        this.insetBottom = 0;

        this.transform.set(1, 1, this.boundsLeft, this.boundsTop, 1);
    }

    /**
     * @return the view transform that holds the camera's screen area, position and zoom; it changes only through the camera
     */
    public @NotNull ViewTransform getTransform() {
        return this.transform;
    }

    /**
     * @return the projection of the client's world view
     */
    public @NotNull WorldProjection getProjection() {
        return this.projection;
    }

    /**
     * @return the map width in world units
     */
    public int getMapWidth() {
        return this.mapWidth;
    }

    /**
     * @return the map height in world units
     */
    public int getMapHeight() {
        return this.mapHeight;
    }

    /**
     * @return the left edge of the map's bounds on the projected plane
     */
    public float getBoundsLeft() {
        return this.boundsLeft;
    }

    /**
     * @return the top edge of the map's bounds on the projected plane
     */
    public float getBoundsTop() {
        return this.boundsTop;
    }

    /**
     * @return the right edge of the map's bounds on the projected plane
     */
    public float getBoundsRight() {
        return this.boundsRight;
    }

    /**
     * @return the bottom edge of the map's bounds on the projected plane
     */
    public float getBoundsBottom() {
        return this.boundsBottom;
    }

    /**
     * @return the width of the screen area in pixels
     */
    public int getScreenWidth() {
        return this.transform.getWidth();
    }

    /**
     * @return the height of the screen area in pixels
     */
    public int getScreenHeight() {
        return this.transform.getHeight();
    }

    /**
     * Sets the size of the screen area that shows the map and clamps the camera.
     *
     * @param screenWidth  the width in pixels
     * @param screenHeight the height in pixels
     * @throws IllegalArgumentException if a size is not positive
     */
    public void setScreenSize(int screenWidth, int screenHeight) {
        if (screenWidth <= 0 || screenHeight <= 0) {
            throw Exceptions.newIllegalArgumentException("Invalid screen area {0}x{1}", screenWidth, screenHeight);
        }

        this.place(screenWidth, screenHeight, this.transform.getCameraX(), this.transform.getCameraY(), this.transform.getZoom());
    }

    /**
     * @return the covered columns at the left edge of the screen area, in pixels
     */
    public float getViewInsetLeft() {
        return this.insetLeft;
    }

    /**
     * @return the covered rows at the top edge of the screen area, in pixels
     */
    public float getViewInsetTop() {
        return this.insetTop;
    }

    /**
     * @return the covered columns at the right edge of the screen area, in pixels
     */
    public float getViewInsetRight() {
        return this.insetRight;
    }

    /**
     * @return the covered rows at the bottom edge of the screen area, in pixels
     */
    public float getViewInsetBottom() {
        return this.insetBottom;
    }

    /**
     * Sets the covered parts at the edges of the screen area, for example the rows a HUD covers, and clamps the camera: the free part between
     * them is the shown area the camera keeps inside the map. Insets that leave no free part leave one pixel.
     *
     * @param left   the covered columns at the left edge, in pixels
     * @param top    the covered rows at the top edge, in pixels
     * @param right  the covered columns at the right edge, in pixels
     * @param bottom the covered rows at the bottom edge, in pixels
     * @throws IllegalArgumentException if an inset is negative or not finite
     */
    public void setViewInsets(float left, float top, float right, float bottom) {
        if (!(left >= 0) || !(top >= 0) || !(right >= 0) || !(bottom >= 0) || Float.isInfinite(left + top + right + bottom)) {
            throw Exceptions.newIllegalArgumentException("Invalid view insets {0}, {1}, {2}, {3}", left, top, right, bottom);
        }

        ViewTransform view = this.transform;

        this.insetLeft   = left;
        this.insetTop    = top;
        this.insetRight  = right;
        this.insetBottom = bottom;

        this.place(view.getWidth(), view.getHeight(), view.getCameraX(), view.getCameraY(), view.getZoom());
    }

    /**
     * @return the projected x shown at the left edge
     */
    @Override
    public float getX() {
        return this.transform.getCameraX();
    }

    /**
     * @return the projected y shown at the top edge
     */
    @Override
    public float getY() {
        return this.transform.getCameraY();
    }

    /**
     * @return the smallest x of the position: the shown area starts at the left bound, or is placed over a narrower map's bounds by the map alignment ({@link #getMapAlignment})
     */
    @Override
    public float getMinimumX() {
        float zoom = this.transform.getZoom();

        return findMinimumPosition(this.getShownWidth(), this.boundsLeft, this.boundsRight, this.mapAlignment) - this.insetLeft / zoom;
    }

    /**
     * @return the largest x of the position; below {@link #getMinimumX} the camera has no room to move on the axis
     */
    @Override
    public float getMaximumX() {
        float zoom = this.transform.getZoom();

        return findMaximumPosition(this.getShownWidth(), this.boundsLeft, this.boundsRight, this.mapAlignment) - this.insetLeft / zoom;
    }

    /**
     * @return the smallest y of the position: the shown area starts at the top bound, or is placed over a lower map's bounds by the map alignment ({@link #getMapAlignment})
     */
    @Override
    public float getMinimumY() {
        float zoom = this.transform.getZoom();

        return findMinimumPosition(this.getShownHeight(), this.boundsTop, this.boundsBottom, this.mapAlignment) - this.insetTop / zoom;
    }

    /**
     * @return the largest y of the position; below {@link #getMinimumY} the camera has no room to move on the axis
     */
    @Override
    public float getMaximumY() {
        float zoom = this.transform.getZoom();

        return findMaximumPosition(this.getShownHeight(), this.boundsTop, this.boundsBottom, this.mapAlignment) - this.insetTop / zoom;
    }

    /**
     * @return the width of the shown area in projected pixels
     */
    @Override
    public float getViewWidth() {
        return this.transform.getWidth() / this.transform.getZoom();
    }

    /**
     * @return the height of the shown area in projected pixels
     */
    @Override
    public float getViewHeight() {
        return this.transform.getHeight() / this.transform.getZoom();
    }

    /**
     * @return the projected x shown at the left edge of the free part of the screen area, inside the view insets
     */
    public float getShownX() {
        return this.transform.getCameraX() + this.insetLeft / this.transform.getZoom();
    }

    /**
     * @return the projected y shown at the top edge of the free part of the screen area, inside the view insets
     */
    public float getShownY() {
        return this.transform.getCameraY() + this.insetTop / this.transform.getZoom();
    }

    /**
     * @return the width of the free part of the screen area in projected pixels, at least one screen pixel
     */
    public float getShownWidth() {
        return findFreeLength(this.transform.getWidth(), this.insetLeft, this.insetRight) / this.transform.getZoom();
    }

    /**
     * @return the height of the free part of the screen area in projected pixels, at least one screen pixel
     */
    public float getShownHeight() {
        return findFreeLength(this.transform.getHeight(), this.insetTop, this.insetBottom) / this.transform.getZoom();
    }

    /**
     * @return the screen pixels per projected pixel
     */
    @Override
    public float getZoom() {
        return this.transform.getZoom();
    }

    /**
     * Sets the zoom, limited to the zoom limits, keeping the centre of the shown area (the free part of the screen area), and clamps the camera.
     *
     * @param zoom the screen pixels per projected pixel
     * @throws IllegalArgumentException if the zoom is not positive
     */
    public void setZoom(float zoom) {
        if (!(zoom > 0)) {
            throw Exceptions.newIllegalArgumentException("Invalid zoom {0}", zoom);
        }

        ViewTransform view = this.transform;
        float centerX = this.getShownX() + this.getShownWidth() / 2;
        float centerY = this.getShownY() + this.getShownHeight() / 2;
        float shownZoom = Math.clamp(zoom, this.minimumZoom, this.maximumZoom);
        float screenCenterX = this.insetLeft + findFreeLength(view.getWidth(), this.insetLeft, this.insetRight) / 2;
        float screenCenterY = this.insetTop + findFreeLength(view.getHeight(), this.insetTop, this.insetBottom) / 2;

        this.place(view.getWidth(), view.getHeight(), centerX - screenCenterX / shownZoom, centerY - screenCenterY / shownZoom, shownZoom);
    }

    /**
     * @return the lower zoom limit
     */
    public float getMinimumZoom() {
        return this.minimumZoom;
    }

    /**
     * @return the upper zoom limit
     */
    public float getMaximumZoom() {
        return this.maximumZoom;
    }

    /**
     * Sets the zoom limits and limits the current zoom to them.
     *
     * @param minimumZoom the lower limit
     * @param maximumZoom the upper limit
     * @throws IllegalArgumentException if a limit is not positive or the lower limit is above the upper one
     */
    public void setZoomLimits(float minimumZoom, float maximumZoom) {
        if (!(minimumZoom > 0) || !(maximumZoom >= minimumZoom)) {
            throw Exceptions.newIllegalArgumentException("Invalid zoom limits {0} to {1}", minimumZoom, maximumZoom);
        }

        this.minimumZoom = minimumZoom;
        this.maximumZoom = maximumZoom;

        this.setZoom(this.transform.getZoom());
    }

    /**
     * @return where the shown area sits on an axis on which the map is shorter than it
     */
    public @NotNull MapAlignment getMapAlignment() {
        return this.mapAlignment;
    }

    /**
     * Sets where the shown area sits on an axis on which the map is shorter than it, and clamps the camera.
     *
     * @param mapAlignment the alignment: centred over the map, or at its left or top edge
     */
    public void setMapAlignment(@NotNull MapAlignment mapAlignment) {
        ViewTransform view = this.transform;

        this.mapAlignment = mapAlignment;

        this.place(view.getWidth(), view.getHeight(), view.getCameraX(), view.getCameraY(), view.getZoom());
    }


    /**
     * Moves the camera to a position of the top-left corner; the camera keeps itself inside the map as it does for every move.
     *
     * @param x the projected x shown at the left edge
     * @param y the projected y shown at the top edge
     */
    @Override
    public void moveTo(float x, float y) {
        ViewTransform view = this.transform;

        this.place(view.getWidth(), view.getHeight(), x, y, view.getZoom());
    }

    /**
     * Moves the camera so that a world position is in the centre of the shown area (the free part of the screen area), as far as the map's
     * bounds allow.
     *
     * @param worldX the world x
     * @param worldY the world y
     */
    public void centerOn(float worldX, float worldY) {
        float zoom = this.transform.getZoom();

        this.moveTo(this.projection.toProjectedX(worldX, worldY) - this.getShownWidth() / 2 - this.insetLeft / zoom,
                    this.projection.toProjectedY(worldX, worldY) - this.getShownHeight() / 2 - this.insetTop / zoom);
    }

    /**
     * Moves the camera by screen pixels.
     *
     * @param screenX the horizontal move in screen pixels, right positive
     * @param screenY the vertical move in screen pixels, down positive
     */
    public void scroll(float screenX, float screenY) {
        this.moveTo(this.transform.toProjectedX(screenX), this.transform.toProjectedY(screenY));
    }

    /**
     * Converts a position of the screen area to a world x through the projection.
     *
     * @param screenX the column
     * @param screenY the row
     * @return the world x
     */
    public float toWorldX(float screenX, float screenY) {
        return this.transform.screenToWorldX(screenX, screenY);
    }

    /**
     * Converts a position of the screen area to a world y through the projection.
     *
     * @param screenX the column
     * @param screenY the row
     * @return the world y
     */
    public float toWorldY(float screenX, float screenY) {
        return this.transform.screenToWorldY(screenX, screenY);
    }

    /**
     * Sets the transform to a screen area, a position and a zoom, then keeps the shown area (the free part of the screen area) inside the map's
     * bounds and its centre over the map, or at the map alignment's place on an axis on which the map is shorter. The shown area is clamped on
     * the projected plane; the camera position is its corner less the covered part at the left and top.
     *
     * @param screenWidth  the width of the screen area in pixels
     * @param screenHeight the height of the screen area in pixels
     * @param x            the projected x shown at the left edge
     * @param y            the projected y shown at the top edge
     * @param zoom         the screen pixels per projected pixel
     */
    private void place(int screenWidth, int screenHeight, float x, float y, float zoom) {
        ViewTransform view = this.transform;
        float offsetX = this.insetLeft / zoom;
        float offsetY = this.insetTop / zoom;
        float shownWidth = findFreeLength(screenWidth, this.insetLeft, this.insetRight) / zoom;
        float shownHeight = findFreeLength(screenHeight, this.insetTop, this.insetBottom) / zoom;

        float minimumX = findMinimumPosition(shownWidth, this.boundsLeft, this.boundsRight, this.mapAlignment);
        float maximumX = findMaximumPosition(shownWidth, this.boundsLeft, this.boundsRight, this.mapAlignment);
        float minimumY = findMinimumPosition(shownHeight, this.boundsTop, this.boundsBottom, this.mapAlignment);
        float maximumY = findMaximumPosition(shownHeight, this.boundsTop, this.boundsBottom, this.mapAlignment);

        float shownX = Math.clamp(x + offsetX, minimumX, maximumX);
        float shownY = Math.clamp(y + offsetY, minimumY, maximumY);
        float centerX = shownX + shownWidth / 2;
        float centerY = shownY + shownHeight / 2;
        float worldX = this.projection.toWorldX(centerX, centerY);
        float worldY = this.projection.toWorldY(centerX, centerY);
        float insideX = Math.clamp(worldX, 0, this.mapWidth);
        float insideY = Math.clamp(worldY, 0, this.mapHeight);

        if (insideX != worldX || insideY != worldY) {
            shownX = Math.clamp(this.projection.toProjectedX(insideX, insideY) - shownWidth / 2, minimumX, maximumX);
            shownY = Math.clamp(this.projection.toProjectedY(insideX, insideY) - shownHeight / 2, minimumY, maximumY);
        }

        view.set(screenWidth, screenHeight, shownX - offsetX, shownY - offsetY, zoom);
    }
}
