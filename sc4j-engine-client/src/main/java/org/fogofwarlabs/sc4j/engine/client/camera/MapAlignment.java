package org.fogofwarlabs.sc4j.engine.client.camera;

/**
 * Names where the {@link Camera} places its shown area on an axis on which the map's bounds are shorter than the shown area.
 */
public enum MapAlignment {
    /**
     * The shown area is centred over the map's bounds, so the room past the map shows at both ends.
     */
    CENTER,
    /**
     * The shown area starts at the map's lower bound (its left or top edge on the projected plane), so the room past the map shows at the end.
     */
    START
}
