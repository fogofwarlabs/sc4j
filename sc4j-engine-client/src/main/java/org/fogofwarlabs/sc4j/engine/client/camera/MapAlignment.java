package org.fogofwarlabs.sc4j.engine.client.camera;

/**
 * Names where the {@link Camera} places its shown area on an axis on which the map's bounds are shorter than the shown area.
 */
public enum MapAlignment {
    /**
     * The shown area is centered over the map's bounds.
     */
    CENTER,
    /**
     * The shown area starts at the map's lower bound, its left or top edge on the projected plane.
     */
    START
}
