package org.fogofwarlabs.sc4j.engine.client.hud;

import org.jetbrains.annotations.NotNull;

/**
 * Runs the left presses on a pressable {@link HudArea}: the press, its drags, its release and its cancel. A left press goes to the area where its
 * {@link HudHitShape} takes the point and no solid widget above it does; the release reaches the area wherever it lies. Positions are relative to
 * the area's left and top edges and may lie outside its bounds. Every method does nothing by default.
 */
public interface HudPressHandler {
    /**
     * Called when a left press goes to the area.
     *
     * @param area the pressed area
     * @param x    the x relative to the area's left edge
     * @param y    the y relative to the area's top edge
     * @return {@code true} if the press itself activates the area, {@code false} otherwise
     */
    default boolean onPressed(@NotNull HudArea area, float x, float y) {
        return false;
    }

    /**
     * Called when the pointer moves while the area holds the press.
     *
     * @param area the pressed area
     * @param x    the x relative to the area's left edge
     * @param y    the y relative to the area's top edge
     */
    default void onDragged(@NotNull HudArea area, float x, float y) {
    }

    /**
     * Called when the press of the area is released, on the area or elsewhere. Only a release on the area can activate it.
     *
     * @param area   the released area
     * @param x      the x relative to the area's left edge
     * @param y      the y relative to the area's top edge
     * @param inside {@code true} if the release lies on the area, {@code false} otherwise
     * @return {@code true} if a release on the area activates it, {@code false} otherwise
     */
    default boolean onReleased(@NotNull HudArea area, float x, float y, boolean inside) {
        return false;
    }

    /**
     * Called when the layer drops the press of the area without a release, for example when the area is hidden or the HUD closes. Nothing
     * activates.
     *
     * @param area the area whose press ended
     */
    default void onPressCancelled(@NotNull HudArea area) {
    }
}
