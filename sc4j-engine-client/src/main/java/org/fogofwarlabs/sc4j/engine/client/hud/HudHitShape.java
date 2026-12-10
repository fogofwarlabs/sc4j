package org.fogofwarlabs.sc4j.engine.client.hud;

import org.jetbrains.annotations.NotNull;

/**
 * Decides which points a {@link HudArea} takes in hit tests ({@link org.fogofwarlabs.sc4j.engine.client.ui.UiLayer#findSolidAt},
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.UiLayer#findWidgetAt}). A game supplies one for art that is not a solid rectangle, such as art
 * with transparent parts or art that reaches past the area's bounds. The default is {@link #RECTANGLE}.
 */
@FunctionalInterface
public interface HudHitShape {
    /**
     * The solid rectangle: every point inside the area's bounds.
     */
    @NotNull HudHitShape RECTANGLE = (area, x, y) -> x >= 0 && y >= 0 && x < area.getWidth() && y < area.getHeight();

    /**
     * Checks whether the area takes a point. The point may lie outside the area's bounds.
     *
     * @param area the area whose bounds give the point's origin
     * @param x    the x relative to the area's left edge
     * @param y    the y relative to the area's top edge
     * @return {@code true} if the area takes the point, {@code false} otherwise
     */
    boolean contains(@NotNull HudArea area, float x, float y);
}
