package org.fogofwarlabs.sc4j.engine.resource.graphics;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Holds one still picture of the interface: a screen background, an emblem, a portrait, an icon, a piece of a HUD or dialog skin, or a cursor.
 * <p>
 * A picture is a sprite sheet of one frame ({@link #getSheet}) with nine-slice borders. The colour layer ({@link LayerRoles#COLOR}) is
 * {@link PixelFormat#RGBA_8888}. An optional team colour mask ({@link LayerRoles#TEAM_MASK}, {@link PixelFormat#ALPHA_8}) says how strongly
 * each pixel takes a player's colour, by the engine mix rule {@code rgb = mix(rgb, team, mask / 255)} ({@link TeamColorComposer}). The
 * anchor is the pixel placed on a position, for example the hot spot of a cursor. The borders are the widths of the edges that a sliced
 * drawing keeps unscaled (nine-slice): the corners keep their size, the edges stretch along one axis and the center along both.
 */
public final class Picture {
    private final @NotNull PixelStorage color;
    private final @Nullable PixelStorage teamMask;
    private final @NotNull SpriteSheet sheet;

    private final int borderLeft;
    private final int borderTop;
    private final int borderRight;
    private final int borderBottom;

    /**
     * Creates a {@link Picture} instance without team colour mask, anchor at the top-left corner and without borders.
     *
     * @param color the colour layer, RGBA
     * @throws IllegalArgumentException if the layer is not RGBA
     */
    public Picture(@NotNull PixelStorage color) {
        this(color, null, 0, 0, 0, 0, 0, 0);
    }

    /**
     * Creates a {@link Picture} instance. A border is invalid when it is negative or the borders of its axis are wider than the picture.
     *
     * @param color        the colour layer, RGBA
     * @param teamMask     the team colour mask, an alpha layer of the colour layer's size, or {@code null} for none
     * @param anchorX      the horizontal position of the anchor
     * @param anchorY      the vertical position of the anchor
     * @param borderLeft   the width of the left edge a sliced drawing keeps
     * @param borderTop    the height of the top edge a sliced drawing keeps
     * @param borderRight  the width of the right edge a sliced drawing keeps
     * @param borderBottom the height of the bottom edge a sliced drawing keeps
     * @throws IllegalArgumentException if a layer has the wrong format or size, or a border is invalid
     */
    public Picture(@NotNull PixelStorage color, @Nullable PixelStorage teamMask,
                   int anchorX, int anchorY,
                   int borderLeft, int borderTop, int borderRight, int borderBottom) {
        int width = color.getWidth();
        int height = color.getHeight();

        if (color.getPixelFormat() != PixelFormat.RGBA_8888) {
            throw Exceptions.newIllegalArgumentException("The colour layer must be RGBA, not {0}.", color.getPixelFormat());
        }

        if (teamMask != null &&
            (teamMask.getPixelFormat() != PixelFormat.ALPHA_8 || teamMask.getWidth() != width || teamMask.getHeight() != height)) {
            throw Exceptions.newIllegalArgumentException("The team mask must be an alpha layer of {0}x{1} pixels.", width, height);
        }

        if (borderLeft < 0 || borderTop < 0 || borderRight < 0 || borderBottom < 0 ||
            borderLeft + borderRight > width || borderTop + borderBottom > height) {
            throw Exceptions.newIllegalArgumentException("The borders {0}, {1}, {2}, {3} do not fit the {4}x{5} picture.",
                                                         borderLeft, borderTop, borderRight, borderBottom, width, height);
        }

        SpriteLayout layout = SpriteLayout.builder(width, height, width, height)
                                          .setAnchor(anchorX, anchorY)
                                          .addFrame(new SpriteFrame(0, 0, width, height, 0, 0))
                                          .build();
        List<SheetLayer> layers = teamMask != null
                                  ? List.of(SheetLayer.of(LayerRoles.COLOR, color), SheetLayer.of(LayerRoles.TEAM_MASK, teamMask))
                                  : List.of(SheetLayer.of(LayerRoles.COLOR, color));

        this.color    = color;
        this.teamMask = teamMask;
        this.sheet    = new SpriteSheet(layout, layers);

        this.borderLeft   = borderLeft;
        this.borderTop    = borderTop;
        this.borderRight  = borderRight;
        this.borderBottom = borderBottom;
    }

    /**
     * @return the width in pixels
     */
    public int getWidth() {
        return this.color.getWidth();
    }

    /**
     * @return the height in pixels
     */
    public int getHeight() {
        return this.color.getHeight();
    }

    /**
     * @return the colour layer, RGBA
     */
    public @NotNull PixelStorage getColor() {
        return this.color;
    }

    /**
     * @return the team colour mask, or {@code null} if the picture has none
     */
    public @Nullable PixelStorage getTeamMask() {
        return this.teamMask;
    }

    /**
     * @return the picture as a sprite sheet of one frame: the colour layer and the team colour mask, if any, with the anchor
     */
    public @NotNull SpriteSheet getSheet() {
        return this.sheet;
    }

    /**
     * @return the horizontal position of the anchor
     */
    public int getAnchorX() {
        return this.sheet.getLayout().getAnchorX();
    }

    /**
     * @return the vertical position of the anchor
     */
    public int getAnchorY() {
        return this.sheet.getLayout().getAnchorY();
    }

    /**
     * @return the width of the left edge a sliced drawing keeps
     */
    public int getBorderLeft() {
        return this.borderLeft;
    }

    /**
     * @return the height of the top edge a sliced drawing keeps
     */
    public int getBorderTop() {
        return this.borderTop;
    }

    /**
     * @return the width of the right edge a sliced drawing keeps
     */
    public int getBorderRight() {
        return this.borderRight;
    }

    /**
     * @return the height of the bottom edge a sliced drawing keeps
     */
    public int getBorderBottom() {
        return this.borderBottom;
    }
}
