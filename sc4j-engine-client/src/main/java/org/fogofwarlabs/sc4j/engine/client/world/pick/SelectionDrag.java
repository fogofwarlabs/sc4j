package org.fogofwarlabs.sc4j.engine.client.world.pick;

/**
 * The box the local player drags over the world view to select units: whether a drag runs and its edges on the screen. The engine default is
 * {@link SelectionBox}.
 */
public interface SelectionDrag {
    /**
     * @return {@code true} if a box is being dragged, {@code false} otherwise
     */
    boolean isDragging();

    /**
     * @return the column of the box's left edge
     */
    float getLeft();

    /**
     * @return the row of the box's top edge
     */
    float getTop();

    /**
     * @return the column of the box's right edge
     */
    float getRight();

    /**
     * @return the row of the box's bottom edge
     */
    float getBottom();
}
