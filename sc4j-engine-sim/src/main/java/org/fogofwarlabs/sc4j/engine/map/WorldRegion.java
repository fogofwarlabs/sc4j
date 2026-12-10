package org.fogofwarlabs.sc4j.engine.map;

/**
 * Names an area of the world plane in world units, such as a map location that triggers act in. The engine default is
 * {@link RectangleRegion}.
 * <p>
 * A region belongs to its map and never changes; a game keeps moved bounds in its own state
 * ({@link org.fogofwarlabs.sc4j.engine.trigger.TriggerRegions}). Queries allocate nothing.
 */
public interface WorldRegion {
    /**
     * Checks whether a point lies in the region.
     *
     * @param x the x coordinate
     * @param y the y coordinate
     * @return {@code true} if the point lies in the region, {@code false} otherwise
     */
    boolean contains(int x, int y);

    /**
     * @return the x coordinate of the point units are created at in the region, usually its centre
     */
    int getCenterX();

    /**
     * @return the y coordinate of the point units are created at in the region, usually its centre
     */
    int getCenterY();
}
