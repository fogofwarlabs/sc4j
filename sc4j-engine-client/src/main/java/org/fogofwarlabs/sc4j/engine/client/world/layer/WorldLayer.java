package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Draws one layer of the world view (terrain, sprites, overlays, fog), in the order its {@link WorldView} holds the layers. A layer whose colours
 * come from the screen's theme takes it through {@link #setTheme}; a layer with timed visuals runs them in the frame's update ({@link #update}).
 */
@FunctionalInterface
public interface WorldLayer {
    /**
     * Sets the theme the layer takes its colours from, for example the theme of the local player's faction. The default takes none.
     *
     * @param theme the theme
     */
    default void setTheme(@NotNull Theme theme) {
    }


    /**
     * Updates the layer's timed visuals for the time since the last frame and the interface ticks due since, before the frame draws: for example a
     * colour cycle that steps at interface ticks or an indicator that fades on the frame time. The game screen calls it at its parts step
     * ({@link org.fogofwarlabs.sc4j.engine.client.game.GameScreen#updateParts(long, int)}); the default updates nothing.
     *
     * @param milliseconds   the time since the last frame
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
