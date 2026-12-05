package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the place of a HUD part that the game's own renderer draws, beside the parts the engine widgets draw: the widget of such a part
 * ({@link HudPart#getWidget}). The HUD layer places it through its {@link HudLayout}, finds it under the pointer and, while it is solid (the
 * default, {@link #isSolid}), keeps the presses on it from the world and from the widgets under it like the other parts, but it draws nothing on
 * the canvas. The game's renderer reads where to draw the part from its bounds in the logical units of the HUD ({@link #getLeft}, {@link #getTop},
 * {@link #getWidth}, {@link #getHeight}) and whether to draw it from {@link #isShown}, after the screen's layout step
 * ({@link org.fogofwarlabs.sc4j.engine.client.game.GameScreen#layOut}).
 * <p>
 * The area takes the points its {@link HudHitShape} takes ({@link #contains}), by default its whole rectangle ({@link HudHitShape#RECTANGLE}):
 * the HUD finds it, keeps presses from the world and counts the pointer as over the HUD only there. A part whose art has transparent parts or
 * reaches past the area's bounds gives its area the shape of the art.
 * <p>
 * An area with a {@link HudPressHandler} takes left presses ({@link #isPressable}): the HUD step runs them through the handler like the presses
 * of the other widgets, so a part that acts on presses, for example a bar of icons, needs no widget of its own. An area without a handler takes
 * no press itself; a game takes the pointer events on it in its own input route, before the screen's HUD step. In an area that is not solid
 * the HUD step takes only the left presses its handler runs and leaves the other buttons to the rest of the input route. The screen's cursor
 * resolver and target picker still count every point where the area takes a left press as over the HUD, so the engine route issues no order at
 * the world there; a game whose other buttons reach the world under the area picks through a target picker of its own.
 */
public final class HudArea extends Widget {
    private final @NotNull HudHitShape hitShape;
    private final @Nullable HudPressHandler pressHandler;
    private final boolean solid;

    /**
     * Creates a {@link HudArea} instance with an empty rectangle at the origin that takes the points of its rectangle
     * ({@link HudHitShape#RECTANGLE}), solid and without presses, shown until the layout hides it.
     */
    public HudArea() {
        this(HudHitShape.RECTANGLE);
    }

    /**
     * Creates a {@link HudArea} instance with an empty rectangle at the origin that takes the points of a hit shape, solid and without presses,
     * shown until the layout hides it.
     *
     * @param hitShape the hit test of the area
     */
    public HudArea(@NotNull HudHitShape hitShape) {
        this(hitShape, null, true);
    }

    /**
     * Creates a solid {@link HudArea} instance with an empty rectangle at the origin that takes the points of a hit shape and runs the left
     * presses on them, shown until the layout hides it.
     *
     * @param hitShape     the hit test of the area
     * @param pressHandler the handler of the left presses on the area
     */
    public HudArea(@NotNull HudHitShape hitShape, @NotNull HudPressHandler pressHandler) {
        this(hitShape, pressHandler, true);
    }

    /**
     * Creates a {@link HudArea} instance with an empty rectangle at the origin that takes the points of a hit shape, shown until the layout hides
     * it.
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
