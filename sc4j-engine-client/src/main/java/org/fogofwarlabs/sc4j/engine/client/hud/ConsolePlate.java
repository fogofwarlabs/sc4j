package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;

/**
 * Shows the console plate behind the console panels in the theme's {@link HudStyles#CONSOLE} box. It is the engine default console plate
 * ({@link HudLayer#setConsolePlate}) and is solid, so pointer presses on it belong to the HUD.
 */
public final class ConsolePlate extends Widget implements HudPart {
    /**
     * Creates a {@link ConsolePlate} instance with an empty rectangle at the origin.
     */
    public ConsolePlate() {
    }

    /**
     * @return the widget that shows the part in the HUD layer: the plate itself
     */
    @Override
    public @NotNull Widget getWidget() {
        return this;
    }

    /**
     * @return {@code true} always: every press on the plate belongs to the HUD
     */
    @Override
    public boolean isSolid() {
        return true;
    }


    /**
     * Draws the widget itself: the console box over its bounds.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     */
    @Override
    protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        theme.get(HudStyles.CONSOLE).draw(canvas, x, y, this.getWidth(), this.getHeight());
    }
}
