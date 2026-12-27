package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;

/**
 * Draws over the map area of a {@link Minimap} after its units and pings ({@link Minimap#addOverlay}), for example a tint or marks of a game.
 * The minimap converts world positions to its positions ({@link Minimap#worldToMinimapX}, {@link Minimap#outlineOnMinimap}).
 */
@FunctionalInterface
public interface MinimapOverlay {
    /**
     * Draws the overlay over the minimap's map area.
     *
     * @param canvas  the canvas that draws
     * @param theme   the theme of the minimap
     * @param minimap the minimap, in logical units on its layer
     */
    void draw(@NotNull Canvas canvas, @NotNull Theme theme, @NotNull Minimap minimap);
}
