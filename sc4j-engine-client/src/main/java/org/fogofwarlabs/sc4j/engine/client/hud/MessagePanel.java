package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.console.Console;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;

/**
 * Shows the message lines and the typed line of a {@link Console} under a status line in a HUD rectangle: the engine default
 * {@link MessageDisplay}. The status line stands at the top right of the rectangle in the theme's {@link HudStyles#STATUS_COLOR}; the console's
 * lines stand from the left edge one text row lower in the theme's {@link HudStyles#MESSAGE_COLOR}, each on its backing and fading as the
 * console's line times say ({@link Console#draw}). The panel takes no press, so the world under it stays pointable; its host opens the console
 * and hands it the typed keys.
 */
public final class MessagePanel extends Widget implements MessageDisplay {
    private final @NotNull Console console;
    private final @NotNull Font font;

    private @NotNull String status;

    /**
     * Creates a {@link MessagePanel} instance without status line.
     *
     * @param console the console whose lines the panel shows
     * @param font    the font of the lines
     */
    public MessagePanel(@NotNull Console console, @NotNull Font font) {
        this.console = console;
        this.font    = font;

        this.status = "";
    }

    /**
     * @return the widget that shows the part in the HUD layer: the panel itself
     */
    @Override
    public @NotNull Widget getWidget() {
        return this;
    }

    /**
     * @return the console whose lines the panel shows
     */
    public @NotNull Console getConsole() {
        return this.console;
    }

    /**
     * @return the status line, empty for none
     */
    public @NotNull String getStatus() {
        return this.status;
    }

    /**
     * Sets the status line.
     *
     * @param status the status line, empty for none
     */
    @Override
    public void setStatus(@NotNull String status) {
        this.status = status;
    }


    /**
     * Shows a message line, the oldest line making room: adds it to the console.
     *
     * @param message the message
     */
    @Override
    public void addMessage(@NotNull String message) {
        this.console.addLine(message);
    }

    /**
     * Lets time pass for the lines, for example their fading: the console's line times.
     *
     * @param milliseconds the time since the last frame
     */
    @Override
    public void update(long milliseconds) {
        this.console.update(milliseconds);
    }

    /**
     * Draws the widget itself: the console's lines one text row below its top edge, then the status line at its top right.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     */
    @Override
    protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        Font shown = this.font;
        String line = this.status;

        this.console.draw(canvas, shown, x, y + shown.getLineHeight(), theme.getColor(HudStyles.MESSAGE_COLOR));
        shown.draw(canvas, line, x + this.getWidth() - shown.measure(line), y, theme.getColor(HudStyles.STATUS_COLOR));
    }
}
