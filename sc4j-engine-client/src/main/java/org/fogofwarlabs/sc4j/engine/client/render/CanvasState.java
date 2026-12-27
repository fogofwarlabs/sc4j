package org.fogofwarlabs.sc4j.engine.client.render;

/**
 * Holds the drawing state that {@link Canvas#save} saved: the transform, the opacity, the blend mode and the clip. Closing it restores them, so
 * a {@code try} block draws with its own state:
 * {@snippet :
 * try (CanvasState state = canvas.save()) {
 *     canvas.translate(x, y);
 *     canvas.rotate(angle);
 *     canvas.drawTexture(texture, -width / 2, -height / 2, width, height, color);
 * }
 *}
 */
public interface CanvasState extends AutoCloseable {
    /**
     * Restores the transform, the opacity, the blend mode and the clip of the canvas to those at the save; the states saved after this one are
     * closed with it. Closing a closed state, or a state of a drawing that ended, does nothing until a later save returns the state again
     * ({@link Canvas#save}); closing it then closes that save, so a caller drops a state once it is closed.
     */
    @Override
    void close();
}
