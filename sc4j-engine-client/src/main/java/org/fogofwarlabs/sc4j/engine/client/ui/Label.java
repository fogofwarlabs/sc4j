package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.StyleKey;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.WidgetSkin;
import org.jetbrains.annotations.NotNull;

/**
 * Shows a one-line text the user cannot edit, aligned as its text alignment says. Its look is the theme's {@link #SKIN}.
 */
public class Label extends TextWidget {
    /**
     * The look of labels.
     */
    public static final @NotNull StyleKey<WidgetSkin<Label>> SKIN = StyleKey.of("label-skin", Label::drawPlain);

    private static void drawPlain(@NotNull Canvas canvas, @NotNull Theme theme, @NotNull Label label, float x, float y) {
        int color = theme.getColor(label.isEnabled() ? TEXT_COLOR : DISABLED_TEXT_COLOR);

        label.drawText(canvas, theme, label.getText(), x, y, label.getWidth(), label.getHeight(), color);
    }


    /**
     * Creates a {@link Label} instance with a text.
     *
     * @param text the text
     */
    public Label(@NotNull String text) {
        super(text);
    }


    /**
     * Draws the widget itself through the theme's {@link #SKIN}.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     */
    @Override
    protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        theme.get(SKIN).draw(canvas, theme, this, x, y);
    }
}
