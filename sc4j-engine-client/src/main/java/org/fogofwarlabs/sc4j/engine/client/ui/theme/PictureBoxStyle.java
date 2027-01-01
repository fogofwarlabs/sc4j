package org.fogofwarlabs.sc4j.engine.client.ui.theme;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.PictureRenderer;
import org.fogofwarlabs.sc4j.engine.client.render.SliceFill;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Picture;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Draws a box as a picture sliced by its borders ({@link PictureRenderer#drawSliced}): the corners keep their size and the edges and the center
 * stretch to the rectangle or repeat at the picture's size ({@link SliceFill#TILE}).
 * <p>
 * An optional fill picture lies under the sliced one, repeated at its own size over the rectangle from the canvas origin
 * ({@link PictureRenderer#drawTiled}). Adjacent boxes with the same fill show one continuous texture.
 */
public final class PictureBoxStyle implements BoxStyle {
    private final @NotNull PictureRenderer renderer;

    private final @Nullable Picture fill;
    private final @NotNull Picture picture;
    private final @NotNull SliceFill sliceFill;
    private final int color;

    /**
     * Creates a {@link PictureBoxStyle} instance without fill and colour, with stretched edges and center.
     *
     * @param renderer the renderer that draws the picture on the canvas of the box
     * @param picture  the picture with its borders
     */
    public PictureBoxStyle(@NotNull PictureRenderer renderer, @NotNull Picture picture) {
        this(renderer, picture, PictureRenderer.OPAQUE_WHITE);
    }

    /**
     * Creates a {@link PictureBoxStyle} instance without fill, with stretched edges and center.
     *
     * @param renderer the renderer that draws the picture on the canvas of the box
     * @param picture  the picture with its borders
     * @param color    the packed {@code 0xRRGGBBAA} colour multiplied with the picture, {@link PictureRenderer#OPAQUE_WHITE} for none
     */
    public PictureBoxStyle(@NotNull PictureRenderer renderer, @NotNull Picture picture, int color) {
        this(renderer, null, picture, SliceFill.STRETCH, color);
    }

    /**
     * Creates a {@link PictureBoxStyle} instance.
     *
     * @param renderer  the renderer that draws the pictures on the canvas of the box
     * @param fill      the picture repeated from the canvas origin under the sliced picture, or {@code null} for none
     * @param picture   the picture with its borders
     * @param sliceFill how the edges and the center of the sliced picture fill their parts
     * @param color     the packed {@code 0xRRGGBBAA} colour multiplied with the pictures, {@link PictureRenderer#OPAQUE_WHITE} for none
     */
    public PictureBoxStyle(@NotNull PictureRenderer renderer, @Nullable Picture fill, @NotNull Picture picture, @NotNull SliceFill sliceFill,
                           int color) {
        this.renderer = renderer;

        this.fill      = fill;
        this.picture   = picture;
        this.sliceFill = sliceFill;
        this.color     = color;
    }

    /**
     * @return the picture repeated under the sliced picture, or {@code null} for none
     */
    public @Nullable Picture findFill() {
        return this.fill;
    }

    /**
     * @return the picture with its borders
     */
    public @NotNull Picture getPicture() {
        return this.picture;
    }

    /**
     * @return how the edges and the center of the sliced picture fill their parts
     */
    public @NotNull SliceFill getSliceFill() {
        return this.sliceFill;
    }


    /**
     * Draws the box: the fill repeated over the rectangle from the canvas origin, if any, then the sliced picture over it.
     *
     * @param canvas the canvas, between its begin and end
     * @param x      the left coordinate
     * @param y      the top coordinate
     * @param width  the width
     * @param height the height
     * @throws IllegalArgumentException if the canvas is not the canvas of the renderer
     */
    @Override
    public void draw(@NotNull Canvas canvas, float x, float y, float width, float height) {
        Picture fillPicture = this.fill;

        if (fillPicture != null) {
            this.renderer.drawTiled(canvas, fillPicture, x, y, width, height, 0, 0, this.color);
        }

        this.renderer.drawSliced(canvas, this.picture, x, y, width, height, this.sliceFill, this.color);
    }
}
