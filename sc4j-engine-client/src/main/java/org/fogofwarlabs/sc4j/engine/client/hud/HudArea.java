package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the place of a HUD part the game's own renderer draws. The HUD layer places it through its {@link HudLayout}, finds it under the pointer
 * and, while it is solid, keeps the presses on it from the world and from the widgets under it, but draws nothing. The game's renderer reads the
 * part's bounds in logical HUD units and {@link #isShown} after the screen's layout step.
 * <p>
 * The area takes the points its {@link HudHitShape} takes ({@link #contains}). An area with a {@link HudPressHandler} takes left presses
 * ({@link #isPressable}) and runs them through the handler; an area without one takes no press itself. An area that is not solid takes only the
 * left presses its handler runs. The pointer counts as over the HUD wherever the area takes a left press, so the engine issues no world order
 * there.
 */
public final class HudArea extends Widget {
    private final @NotNull HudHitShape hitShape;
    private final @Nullable HudPressHandler pressHandler;
    private final boolean solid;

    /**
     * Creates a solid {@link HudArea} instance without press handler that takes the points of its rectangle ({@link HudHitShape#RECTANGLE}).
     */
    public HudArea() {
        this(HudHitShape.RECTANGLE);
    }

    /**
     * Creates a solid {@link HudArea} instance without press handler that takes the points of a hit shape.
     *
     * @param hitShape the hit test of the area
     */
    public HudArea(@NotNull HudHitShape hitShape) {
        this(hitShape, null, true);
    }

    /**
     * Creates a solid {@link HudArea} instance that takes the points of a hit shape and runs the left presses on them.
     *
     * @param hitShape     the hit test of the area
     * @param pressHandler the handler of the left presses on the area
     */
    public HudArea(@NotNull HudHitShape hitShape, @NotNull HudPressHandler pressHandler) {
        this(hitShape, pressHandler, true);
    }

    /**
     * Creates a {@link HudArea} instance that takes the points of a hit shape.
     *
     * @param hitShape     the hit test of the area
     * @param pressHandler the handler of the left presses on the area, or {@code null} for an area that takes no press itself
     * @param solid        {@code true} if every press on the area belongs to the HUD, {@code false} if only the left presses its handler runs do
     */
    public HudArea(@NotNull HudHitShape hitShape, @Nullable HudPressHandler pressHandler, boolean solid) {
        this.hitShape     = hitShape;
        this.pressHandler = pressHandler;
        this.solid        = solid;
    }

    /**
     * @return the hit test of the area
     */
    public @NotNull HudHitShape getHitShape() {
        return this.hitShape;
    }

    /**
     * @return the handler of the left presses on the area, or {@code null} for an area that takes no press itself
     */
    public @Nullable HudPressHandler getPressHandler() {
        return this.pressHandler;
    }

    /**
     * @return {@code true} if the area has a press handler, so a left press on it goes to the area, {@code false} otherwise
     */
    @Override
    public boolean isPressable() {
        return this.pressHandler != null;
    }

    /**
     * @return {@code true} if every press on the area belongs to the HUD (the default), {@code false} if only its handler's left presses do
     */
    @Override
    public boolean isSolid() {
        return this.solid;
    }


    /**
     * Checks whether a point is on the area: whether its hit shape takes the point, which may lie outside the area's bounds.
     *
     * @param x the x relative to the widget
     * @param y the y relative to the widget
     * @return {@code true} if the hit shape takes the point, {@code false} otherwise
     */
    @Override
    public boolean contains(float x, float y) {
        return this.hitShape.contains(this, x, y);
    }

    /**
     * Called when a left press goes to the widget: the press handler hears it.
     *
     * @param x the x relative to the widget
     * @param y the y relative to the widget
     * @return {@code true} if the press itself activates the area (the layer reports it), {@code false} otherwise
     */
    @Override
    protected boolean onPressed(float x, float y) {
        return this.pressHandler != null && this.pressHandler.onPressed(this, x, y);
    }

    /**
     * Called when the pointer moves while the widget holds the press: the press handler hears it.
     *
     * @param x the x relative to the widget
     * @param y the y relative to the widget
     */
    @Override
    protected void onDragged(float x, float y) {
        if (this.pressHandler != null) {
            this.pressHandler.onDragged(this, x, y);
        }
    }

    /**
     * Called when the press of the widget is released, on the widget or elsewhere: the press handler hears it.
     *
     * @param x      the x relative to the widget
     * @param y      the y relative to the widget
     * @param inside {@code true} if the release lies on the widget (a press there would go to it), {@code false} if it lies elsewhere
     * @return {@code true} if a release on the area activates it (the layer reports it), {@code false} otherwise
     */
    @Override
    protected boolean onReleased(float x, float y, boolean inside) {
        return this.pressHandler != null && this.pressHandler.onReleased(this, x, y, inside);
    }

    /**
     * Called when the layer drops the press of the widget without a release: the press handler hears it.
     */
    @Override
    protected void onPressCanceled() {
        if (this.pressHandler != null) {
            this.pressHandler.onPressCanceled(this);
        }
    }

    /**
     * Draws the widget itself: nothing, the game's renderer draws the part.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     */
    @Override
    protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        // The game's renderer draws the part.
    }
}
