package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Draws one layer of the world view, such as terrain, sprites, overlays or fog, in the order its {@link WorldView} holds the layers.
 */
@FunctionalInterface
public interface WorldLayer {
    /**
     * Sets the theme the layer takes its colours from. The default does nothing.
     *
     * @param theme the theme
     */
    default void setTheme(@NotNull Theme theme) {
    }


    /**
     * Updates the layer's timed visuals before the frame draws. The default does nothing.
     *
     * @param milliseconds   the time since the last frame in milliseconds
     * @param interfaceTicks the number of interface ticks due since the last frame
     */
    default void update(long milliseconds, int interfaceTicks) {
    }

    /**
     * Draws the layer for a frame.
     *
     * @param viewport the frame's viewport
     * @throws IOException if a resource the layer draws cannot be read
     */
    void draw(@NotNull ViewTransform viewport) throws IOException;
}
