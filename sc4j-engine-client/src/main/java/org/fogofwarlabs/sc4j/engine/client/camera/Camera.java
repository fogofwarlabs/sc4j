package org.fogofwarlabs.sc4j.engine.client.camera;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.projection.WorldProjection;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the world camera of a client: the top-left corner of the screen area on the projected plane of a {@link WorldProjection} and the zoom
 * (screen pixels per projected pixel) between a lower and an upper limit.
 * <p>
 * Every change clamps the camera: the shown area stays inside the map's projected bounds widened by the margins ({@link #setMargins}) and its
 * center stays over the map. On an axis on which the widened bounds are shorter than the shown area, the map alignment
 * ({@link #setMapAlignment}) places the shown area.
 * <p>
 * The view insets ({@link #setViewInsets}) mark covered edges of the screen area; the shown area is the free part between them
 * ({@link #getShownX}, {@link #getShownWidth}). Without insets it is the whole screen area. The view is kept in one {@link ViewTransform}
 * ({@link #getTransform}).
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
     * Finds the smallest camera position on one axis: the lower bound, or the aligned position if the shown length covers the bounds.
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
     * Finds the largest camera position on one axis: the upper bound less the shown length, or the aligned position if the shown length covers
     * the bounds.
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

    private float marginLeft;
    private float marginTop;
    private float marginRight;
    private float marginBottom;

    /**
     * Creates a {@link Camera} instance at the top-left corner of the map's projected bounds with zoom {@code 1}, the default zoom limits,
     * {@link MapAlignment#CENTER} and no margins.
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

        this.marginLeft   = 0;
        this.marginTop    = 0;
        this.marginRight  = 0;
        this.marginBottom = 0;

        this.transform.set(1, 1, this.boundsLeft, this.boundsTop, 1);
    }

    /**
     * @return the view transform with the screen area, position and zoom, changed only through the camera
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
     * Sets the covered pixels at the edges of the screen area and clamps the camera. The free part between them is the shown area; insets that
     * leave no free part leave one pixel.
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
     * @return the room left of the map's projected bounds the shown area may cover, in projected pixels
     */
    public float getMarginLeft() {
        return this.marginLeft;
    }

    /**
     * @return the room above the map's projected bounds the shown area may cover, in projected pixels
     */
    public float getMarginTop() {
        return this.marginTop;
    }

    /**
     * @return the room right of the map's projected bounds the shown area may cover, in projected pixels
     */
    public float getMarginRight() {
        return this.marginRight;
    }

    /**
     * @return the room below the map's projected bounds the shown area may cover, in projected pixels
     */
    public float getMarginBottom() {
        return this.marginBottom;
    }

    /**
     * Sets the room beyond the edges of the map's projected bounds the shown area may cover and clamps the camera. Margins are in projected
     * pixels, screen pixels at zoom {@code 1}; the center of the shown area still stays over the map.
     *
     * @param left   the room left of the map, in projected pixels
     * @param top    the room above the map, in projected pixels
     * @param right  the room right of the map, in projected pixels
     * @param bottom the room below the map, in projected pixels
     * @throws IllegalArgumentException if a margin is negative or not finite
     */
    public void setMargins(float left, float top, float right, float bottom) {
        if (!(left >= 0) || !(top >= 0) || !(right >= 0) || !(bottom >= 0) || Float.isInfinite(left + top + right + bottom)) {
            throw Exceptions.newIllegalArgumentException("Invalid camera margins {0}, {1}, {2}, {3}", left, top, right, bottom);
        }

        ViewTransform view = this.transform;

        this.marginLeft   = left;
        this.marginTop    = top;
        this.marginRight  = right;
        this.marginBottom = bottom;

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
     * @return the smallest x of the position; over a map narrower with its margins the map alignment ({@link #getMapAlignment}) places the shown area
     */
    @Override
    public float getMinimumX() {
        float zoom = this.transform.getZoom();
        float left = this.boundsLeft - this.marginLeft;
        float right = this.boundsRight + this.marginRight;

        return findMinimumPosition(this.getShownWidth(), left, right, this.mapAlignment) - this.insetLeft / zoom;
    }

    /**
     * @return the largest x of the position; at or below {@link #getMinimumX} the camera has no room to move on the axis
     */
    @Override
    public float getMaximumX() {
        float zoom = this.transform.getZoom();
        float left = this.boundsLeft - this.marginLeft;
        float right = this.boundsRight + this.marginRight;

        return findMaximumPosition(this.getShownWidth(), left, right, this.mapAlignment) - this.insetLeft / zoom;
    }

    /**
     * @return the smallest y of the position; over a map lower with its margins the map alignment ({@link #getMapAlignment}) places the shown area
     */
    @Override
    public float getMinimumY() {
        float zoom = this.transform.getZoom();
        float top = this.boundsTop - this.marginTop;
        float bottom = this.boundsBottom + this.marginBottom;

        return findMinimumPosition(this.getShownHeight(), top, bottom, this.mapAlignment) - this.insetTop / zoom;
    }

    /**
     * @return the largest y of the position; at or below {@link #getMinimumY} the camera has no room to move on the axis
     */
    @Override
    public float getMaximumY() {
        float zoom = this.transform.getZoom();
        float top = this.boundsTop - this.marginTop;
        float bottom = this.boundsBottom + this.marginBottom;

        return findMaximumPosition(this.getShownHeight(), top, bottom, this.mapAlignment) - this.insetTop / zoom;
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
     * @return the projected x shown at the left edge of the shown area, inside the view insets
     */
    public float getShownX() {
        return this.transform.getCameraX() + this.insetLeft / this.transform.getZoom();
    }

    /**
     * @return the projected y shown at the top edge of the shown area, inside the view insets
     */
    public float getShownY() {
        return this.transform.getCameraY() + this.insetTop / this.transform.getZoom();
    }

    /**
     * @return the width of the shown area inside the view insets in projected pixels, at least one screen pixel
     */
    public float getShownWidth() {
        return findFreeLength(this.transform.getWidth(), this.insetLeft, this.insetRight) / this.transform.getZoom();
    }

    /**
     * @return the height of the shown area inside the view insets in projected pixels, at least one screen pixel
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
     * Sets the zoom, limited to the zoom limits, keeps the center of the shown area and clamps the camera.
     *
     * @param zoom the screen pixels per projected pixel
     * @throws IllegalArgumentException if the zoom is not positive
     */
    public void setZoom(float zoom) {
        ViewTransform view = this.transform;
        float screenCenterX = this.insetLeft + findFreeLength(view.getWidth(), this.insetLeft, this.insetRight) / 2;
        float screenCenterY = this.insetTop + findFreeLength(view.getHeight(), this.insetTop, this.insetBottom) / 2;

        this.setZoom(zoom, screenCenterX, screenCenterY);
    }

    /**
     * Sets the zoom, limited to the zoom limits, keeps the projected point under a point of the screen area at that point and clamps the camera.
     *
     * @param zoom    the screen pixels per projected pixel
     * @param anchorX the column of the point, in pixels of the screen area
     * @param anchorY the row of the point, in pixels of the screen area
     * @throws IllegalArgumentException if the zoom is not positive or a coordinate of the point is not finite
     */
    public void setZoom(float zoom, float anchorX, float anchorY) {
        if (!(zoom > 0) || !Float.isFinite(anchorX) || !Float.isFinite(anchorY)) {
            throw Exceptions.newIllegalArgumentException("Invalid zoom {0} at {1}, {2}", zoom, anchorX, anchorY);
        }

        ViewTransform view = this.transform;
        float shownZoom = Math.clamp(zoom, this.minimumZoom, this.maximumZoom);
        float x = view.toProjectedX(anchorX) - anchorX / shownZoom;
        float y = view.toProjectedY(anchorY) - anchorY / shownZoom;

        this.place(view.getWidth(), view.getHeight(), x, y, shownZoom);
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
     * @param mapAlignment the alignment
     */
    public void setMapAlignment(@NotNull MapAlignment mapAlignment) {
        ViewTransform view = this.transform;

        this.mapAlignment = mapAlignment;

        this.place(view.getWidth(), view.getHeight(), view.getCameraX(), view.getCameraY(), view.getZoom());
    }


    /**
     * Moves the top-left corner of the camera to a position, kept inside the map.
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
     * Moves the camera to show a world position in the center of the shown area, as far as the map's bounds allow.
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
     * Sets the transform to a screen area, position and zoom, then keeps the shown area inside the map's projected bounds widened by the margins
     * with its center over the map, or at the map alignment's place on an axis on which the widened bounds are shorter. The camera position is the
     * shown area's corner less the covered part at the left and top.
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

        float left = this.boundsLeft - this.marginLeft;
        float top = this.boundsTop - this.marginTop;
        float right = this.boundsRight + this.marginRight;
        float bottom = this.boundsBottom + this.marginBottom;

        float minimumX = findMinimumPosition(shownWidth, left, right, this.mapAlignment);
        float maximumX = findMaximumPosition(shownWidth, left, right, this.mapAlignment);
        float minimumY = findMinimumPosition(shownHeight, top, bottom, this.mapAlignment);
        float maximumY = findMaximumPosition(shownHeight, top, bottom, this.mapAlignment);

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
