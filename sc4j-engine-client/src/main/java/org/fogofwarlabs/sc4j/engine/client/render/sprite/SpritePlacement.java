package org.fogofwarlabs.sc4j.engine.client.render.sprite;

import org.fogofwarlabs.sc4j.engine.client.render.QuadrilateralUtils;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteFrame;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteLayout;
import org.jetbrains.annotations.NotNull;

/**
 * Places the quad of a sprite draw ({@link SpriteDraw}) from the sheet's geometry: the frame's stored rectangle, or the draw's source region of
 * it, relative to the sheet's anchor, scaled by the draw's pixels per unit or stretched to its destination size, mirrored about the anchor
 * when flipped, rotated clockwise about the anchor and moved to the draw's position. Drawers that place sprites themselves use it as the
 * canvases do.
 */
public final class SpritePlacement {
    private static final int TOP_RIGHT = 2;
    private static final int BOTTOM_RIGHT = 4;
    private static final int BOTTOM_LEFT = 6;

    private static final int LEFT = 0;
    private static final int TOP = 1;
    private static final int RIGHT = 2;
    private static final int BOTTOM = 3;

    /**
     * The values {@link #placeTexture} writes: left, top, right and bottom.
     */
    public static final int COORDINATE_VALUES = 4;

    private SpritePlacement() {
    }

    /**
     * Places the corners of a draw's quad in drawing coordinates, in the order top left, top right, bottom right and bottom left of the drawn
     * part's texels, so that a mirrored or rotated quad keeps its texture coordinates ({@link #placeTexture}).
     *
     * @param layout  the geometry of the sheet
     * @param frame   the index of the frame
     * @param draw    the draw
     * @param corners receives the x and y of the four corners, {@value QuadrilateralUtils#CORNER_VALUES} values
     * @throws IndexOutOfBoundsException if the sheet has no such frame or the array is shorter than {@value QuadrilateralUtils#CORNER_VALUES}
     */
    public static void place(@NotNull SpriteLayout layout, int frame, @NotNull SpriteDraw draw, float @NotNull [] corners) {
        SpriteFrame placed = layout.getFrame(frame);
        float regionX = draw.hasSourceRegion() ? draw.getSourceX() : 0;
        float regionY = draw.hasSourceRegion() ? draw.getSourceY() : 0;
        float regionWidth = draw.hasSourceRegion() ? draw.getSourceWidth() : placed.getWidth();
        float regionHeight = draw.hasSourceRegion() ? draw.getSourceHeight() : placed.getHeight();
        float scaleX = draw.getPixelsPerUnit();
        float scaleY = draw.getPixelsPerUnit();

        if (draw.hasDestinationSize()) {
            scaleX = regionWidth != 0 ? draw.getDestinationWidth() / regionWidth : 0;
            scaleY = regionHeight != 0 ? draw.getDestinationHeight() / regionHeight : 0;
        }

        float left = (placed.getX() + regionX - layout.getAnchorX()) * scaleX;
        float top = (placed.getY() + regionY - layout.getAnchorY()) * scaleY;
        float right = left + regionWidth * scaleX;
        float bottom = top + regionHeight * scaleY;

        if (draw.isFlipped()) {
            left  = -left;
            right = -right;
        }

        corners[0]                = left;
        corners[1]                = top;
        corners[TOP_RIGHT]        = right;
        corners[TOP_RIGHT + 1]    = top;
        corners[BOTTOM_RIGHT]     = right;
        corners[BOTTOM_RIGHT + 1] = bottom;
        corners[BOTTOM_LEFT]      = left;
        corners[BOTTOM_LEFT + 1]  = bottom;

        float rotation = draw.getRotation();
        float cosine = rotation != 0 ? (float) Math.cos(rotation) : 1;
        float sine = rotation != 0 ? (float) Math.sin(rotation) : 0;

        for (int index = 0; index < QuadrilateralUtils.CORNER_VALUES; index += 2) {
            float cornerX = corners[index];
            float cornerY = corners[index + 1];

            corners[index]     = cornerX * cosine - cornerY * sine + draw.getX();
            corners[index + 1] = cornerX * sine + cornerY * cosine + draw.getY();
        }
    }

    /**
     * Places the texture coordinates of a draw's drawn part, the same for every layer of the sheet.
     *
     * @param layout      the geometry of the sheet
     * @param frame       the index of the frame
     * @param draw        the draw
     * @param coordinates receives the left, top, right and bottom texture coordinates over the atlas, {@value #COORDINATE_VALUES} values
     * @throws IndexOutOfBoundsException if the sheet has no such frame or the array is shorter than {@value #COORDINATE_VALUES}
     */
    public static void placeTexture(@NotNull SpriteLayout layout, int frame, @NotNull SpriteDraw draw, float @NotNull [] coordinates) {
        SpriteFrame placed = layout.getFrame(frame);
        float atlasWidth = layout.getAtlasWidth();
        float atlasHeight = layout.getAtlasHeight();
        float regionX = draw.hasSourceRegion() ? draw.getSourceX() : 0;
        float regionY = draw.hasSourceRegion() ? draw.getSourceY() : 0;
        float regionWidth = draw.hasSourceRegion() ? draw.getSourceWidth() : placed.getWidth();
        float regionHeight = draw.hasSourceRegion() ? draw.getSourceHeight() : placed.getHeight();

        coordinates[LEFT]   = (placed.getAtlasX() + regionX) / atlasWidth;
        coordinates[TOP]    = (placed.getAtlasY() + regionY) / atlasHeight;
        coordinates[RIGHT]  = (placed.getAtlasX() + regionX + regionWidth) / atlasWidth;
        coordinates[BOTTOM] = (placed.getAtlasY() + regionY + regionHeight) / atlasHeight;
    }
}
