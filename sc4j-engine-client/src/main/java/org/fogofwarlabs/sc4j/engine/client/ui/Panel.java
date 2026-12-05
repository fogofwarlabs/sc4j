package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.Texture;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.BoxStyle;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.StyleKey;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.WidgetSkin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Frames or groups other widgets. Its look is the theme's {@link #SKIN}; the plain skin draws the panel's picture when it has one, else the box its
 * style key gives ({@link #getStyleKey}, by default {@link #STYLE}), else the background and frame colours.
 */
public class Panel extends Container {
    /**
     * The box of dialog panels, or none for the background and frame colours.
     */
    public static final @NotNull StyleKey<BoxStyle> STYLE = StyleKey.of("panel", null);
    /**
     * The look of panels.
     */
    public static final @NotNull StyleKey<WidgetSkin<Panel>> SKIN = StyleKey.of("panel-skin", Panel::drawPlain);

    private static final int OPAQUE_WHITE = 0xFFFFFFFF;

    private static void drawPlain(@NotNull Canvas canvas, @NotNull Theme theme, @NotNull Panel panel, float x, float y) {
        Texture shownImage = panel.image;
        BoxStyle style = theme.find(panel.styleKey);
        float width = panel.getWidth();
        float height = panel.getHeight();

        if (shownImage != null) {
            canvas.drawTexture(shownImage, x, y, width, height, OPAQUE_WHITE);

            return;
        }

        if (style != null) {
            style.draw(canvas, x, y, width, height);

            return;
        }

        canvas.fillRectangle(x, y, width, height, theme.getColor(BACKGROUND_COLOR));
        canvas.drawRectangle(x, y, width, height, theme.getSize(FRAME_THICKNESS), theme.getColor(FRAME_COLOR));
    }


    private @NotNull StyleKey<BoxStyle> styleKey;
    private @Nullable Texture image;

    /**
     * Creates an empty {@link Panel} instance.
     */
    public Panel() {
        this.styleKey = STYLE;
        this.image    = null;
    }

    /**
     * @return the style of the box the plain skin draws
     */
    public final @NotNull StyleKey<BoxStyle> getStyleKey() {
        return this.styleKey;
    }

    /**
     * Sets the style of the box the plain skin draws, for example a HUD panel's own box apart from dialog panels.
     *
     * @param styleKey the style
     */
    public final void setStyleKey(@NotNull StyleKey<BoxStyle> styleKey) {
        this.styleKey = styleKey;
    }

    /**
     * @return the picture drawn over the panel's bounds, or {@code null}
     */
    public final @Nullable Texture getImage() {
        return this.image;
    }

    /**
     * Sets the picture drawn over the panel's bounds; the panel does not close it.
     *
     * @param image the picture, or {@code null} for the theme's box
     */
    public final void setImage(@Nullable Texture image) {
        this.image = image;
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
