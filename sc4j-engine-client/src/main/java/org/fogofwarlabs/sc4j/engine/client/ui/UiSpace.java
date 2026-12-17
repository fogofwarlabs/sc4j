package org.fogofwarlabs.sc4j.engine.client.ui;

/**
 * Defines a coordinate space of layers of a {@link UiLayerStack} other than the stack's surface ({@link UiLayer#setSpace}).
 * <p>
 * The stack places such layers in the space's size and maps surface pointer positions into the space. The layers are drawn by
 * {@link UiLayerStack#draw(org.fogofwarlabs.sc4j.engine.client.render.Canvas, UiSpace)}, not with the stack's other layers.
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
