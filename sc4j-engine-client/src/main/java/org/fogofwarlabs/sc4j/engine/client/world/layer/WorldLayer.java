package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.visibility.SightingMemory;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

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
     * Sets the memory of what the viewed player last saw, whose sightings the layer draws where it draws units. The game screen sets the memory it
     * keeps and sets it again when it builds a new one. The default does nothing.
     *
     * @param memory the memory, or {@code null} for none
     */
    default void setSightingMemory(@Nullable SightingMemory memory) {
    }


    /**
     * Updates the layer's timed visuals before the frame draws. The default does nothing.
     *
     * @param time the time of the frame, filled again for the next frame
     */
    default void update(@NotNull FrameTime time) {
    }

    /**
     * Draws the layer for a frame.
     *
     * @param viewport the frame's viewport
     * @throws IOException if a resource the layer draws cannot be read
     */
    void draw(@NotNull ViewTransform viewport) throws IOException;
}
