package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.visibility.SightingMemory;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;

/**
 * Draws the world of a frame as an ordered list of {@link WorldLayer}s, bottom first. A layer that cannot read a resource stops the frame's world
 * drawing.
 * <p>
 * As a {@link WorldLayer} it draws its layers in the place of one layer of another view, such as the units and the projectiles in a game
 * world's unit layer.
 */
public final class WorldView implements WorldLayer {
    private final @NotNull List<@NotNull WorldLayer> layers;

    /**
     * Creates a {@link WorldView} instance.
     *
     * @param layers the layers, bottom first, copied
     */
    public WorldView(@NotNull List<@NotNull WorldLayer> layers) {
        this.layers = List.copyOf(layers);
    }

    /**
     * @return the layers, bottom first
     */
    public @NotNull List<@NotNull WorldLayer> getLayers() {
        return this.layers;
    }


    /**
     * Sets the theme of every layer in order ({@link WorldLayer#setTheme}).
     *
     * @param theme the theme
     */
    @Override
    public void setTheme(@NotNull Theme theme) {
        for (int index = 0; index < this.layers.size(); index++) {
            this.layers.get(index).setTheme(theme);
        }
    }

    /**
     * Sets the sighting memory of every layer in order ({@link WorldLayer#setSightingMemory}).
     *
     * @param memory the memory, or {@code null} for none
     */
    @Override
    public void setSightingMemory(@Nullable SightingMemory memory) {
        for (int index = 0; index < this.layers.size(); index++) {
            this.layers.get(index).setSightingMemory(memory);
        }
    }


    /**
     * Updates every layer in order ({@link WorldLayer#update}).
     *
     * @param time the time of the frame, filled again for the next frame
     */
    @Override
    public void update(@NotNull FrameTime time) {
        for (int index = 0; index < this.layers.size(); index++) {
            this.layers.get(index).update(time);
        }
    }

    /**
     * Draws every layer in order.
     *
     * @param viewport the frame's viewport
     * @throws IOException if a layer cannot read a resource it draws
     */
    @Override
    public void draw(@NotNull ViewTransform viewport) throws IOException {
        for (int index = 0; index < this.layers.size(); index++) {
            this.layers.get(index).draw(viewport);
        }
    }
}
