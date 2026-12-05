package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Renders a scene's frame with the scene's own render passes ({@link GraphicsDevice#beginPass}) into the window's target
 * ({@link GraphicsDevice#getWindowTarget}), before the canvas drawing of the frame, for example a world renderer or a lit scene renderer
 * ({@link ClientScene#findFrameRenderer}). The passes write the framebuffer the window presents, so nothing is copied; the client draws no
 * background under a scene with a renderer, so the renderer fills or clears the whole frame itself. The scene's {@link ClientScene#draw} and
 * the layers then draw over it on the canvas.
 */
@FunctionalInterface
public interface FrameRenderer {
    /**
     * Renders the frame. No pass and no canvas drawing runs when it is called, and the renderer ends every pass it begins.
     *
     * @param device  the graphics device of the client's window and canvas
     * @param surface the interface surface of the frame: the framebuffer size and the logical area the canvas draws in afterwards
     * @throws IOException if the renderer cannot read a resource it draws
     */
    void render(@NotNull GraphicsDevice device, @NotNull UiSurface surface) throws IOException;
}
