package org.fogofwarlabs.sc4j.engine.client.ui.theme;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.PictureRenderer;
import org.fogofwarlabs.sc4j.engine.client.render.PictureScaling;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Picture;
import org.jetbrains.annotations.NotNull;

/**
 * Draws one picture of an {@link IconCatalog} fitted into a rectangle ({@link PictureScaling#FIT}), with an optional team colour and a
 * colour multiplied with it.
 */
public final class Icon {
    private final @NotNull PictureRenderer renderer;
    private final @NotNull Picture picture;

    /**
     * Creates an {@link Icon} instance.
     *
     * @param renderer the renderer that draws the picture, on the canvas of the interface
     * @param picture  the picture
     */
    public Icon(@NotNull PictureRenderer renderer, @NotNull Picture picture) {
        this.renderer = renderer;
        this.picture  = picture;
    }

    /**
     * @return the picture
     */
    public @NotNull Picture getPicture() {
        return this.picture;
    }


    /**
     * Draws the icon fitted into a rectangle.
     *
     * @param canvas    the canvas of the renderer, between its begin and end
     * @param x         the left coordinate
     * @param y         the top coordinate
     * @param width     the width
     * @param height    the height
     * @param teamColor the team colour of a picture with a team colour mask, packed {@code 0xRRGGBB}, or {@link PictureRenderer#NO_TEAM_COLOR}
     * @param color     the packed {@code 0xRRGGBBAA} colour multiplied with the picture, {@link PictureRenderer#OPAQUE_WHITE} for none
     * @throws IllegalArgumentException if the canvas is not the canvas of the renderer
     */
    public void draw(@NotNull Canvas canvas, float x, float y, float width, float height, int teamColor, int color) {
        this.renderer.draw(canvas, this.picture, x, y, width, height, PictureScaling.FIT, teamColor, color);
    }
}
