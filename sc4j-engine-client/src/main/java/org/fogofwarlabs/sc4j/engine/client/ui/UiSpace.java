package org.fogofwarlabs.sc4j.engine.client.ui;

/**
 * Gives layers of a {@link UiLayerStack} a coordinate space of their own instead of the stack's surface ({@link UiLayer#setSpace}): the space
 * of a target that a scene's renderer draws them into, for example a fixed-size compose target that the renderer scales into the window
 * ({@link ScaledUiSpace}). The stack places such layers in the space's size, maps the pointer positions of the surface into the space before
 * it routes them, and leaves their drawing to the renderer
 * ({@link UiLayerStack#draw(org.fogofwarlabs.sc4j.engine.client.render.Canvas, UiSpace)}).
 */
public interface UiSpace {
    /**
     * @return the width of the space in its own units, the width its layers are placed in
     */
    float getWidth();

    /**
     * @return the height of the space in its own units, the height its layers are placed in
     */
    float getHeight();


    /**
     * Maps an x of the stack's surface into the space.
     *
     * @param surfaceX the x on the surface, in logical units
     * @return the x in the space's units
     */
    float toSpaceX(float surfaceX);

    /**
     * Maps a y of the stack's surface into the space.
     *
     * @param surfaceY the y on the surface, in logical units
     * @return the y in the space's units
     */
    float toSpaceY(float surfaceY);
}
