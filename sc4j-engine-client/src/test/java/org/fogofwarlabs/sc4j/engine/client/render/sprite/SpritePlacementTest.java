package org.fogofwarlabs.sc4j.engine.client.render.sprite;

import org.fogofwarlabs.sc4j.engine.client.render.QuadrilateralUtils;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteFrame;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteLayout;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the placement of a sprite quad: the frame relative to the anchor at the pixels per unit, a source region stretched to a destination
 * size, the mirror about the anchor, the clockwise rotation about the anchor, and the texture coordinates of the drawn part.
 */
final class SpritePlacementTest {
    /**
     * A box of {@code 4x2} with the anchor at {@code (2, 1)}, and a frame of {@code 2x2} at {@code (1, 0)} of the box, stored at {@code (2, 0)}
     * of a {@code 4x2} atlas.
     */
    private static final @NotNull SpriteLayout LAYOUT = SpriteLayout.builder(4, 2, 4, 2)
                                                                    .setAnchor(2, 1)
                                                                    .addFrame(new SpriteFrame(1, 0, 2, 2, 2, 0))
                                                                    .build();
    private static final float POSITION_X = 10;
    private static final float POSITION_Y = 20;
    private static final float PIXELS_PER_UNIT = 2;
    private static final float TOLERANCE = 1.0e-4f;

    private static final float @NotNull [] PLACED = {8, 18, 12, 18, 12, 22, 8, 22};
    private static final float @NotNull [] FLIPPED = {12, 18, 8, 18, 8, 22, 12, 22};
    private static final float @NotNull [] ROTATED = {12, 18, 12, 22, 8, 22, 8, 18};
    private static final float @NotNull [] STRETCHED = {10, 20, 16, 20, 16, 23, 10, 23};
    private static final float @NotNull [] TEXTURE = {0.5f, 0, 1, 1};
    private static final float @NotNull [] REGION_TEXTURE = {0.75f, 0.5f, 1, 1};

    private static @NotNull SpriteDraw createDraw() {
        SpriteDraw draw = new SpriteDraw();

        draw.setPosition(POSITION_X, POSITION_Y);
        draw.setPixelsPerUnit(PIXELS_PER_UNIT);

        return draw;
    }

    private static float @NotNull [] place(@NotNull SpriteDraw draw) {
        float[] corners = new float[QuadrilateralUtils.CORNER_VALUES];

        SpritePlacement.place(LAYOUT, 0, draw, corners);

        return corners;
    }

    @Test
    void place_should_scale_the_frame_about_the_anchor_and_mirror_it_when_flipped() {
        SpriteDraw draw = createDraw();

        Assertions.assertArrayEquals(PLACED, place(draw), TOLERANCE);

        draw.setFlipped(true);

        Assertions.assertArrayEquals(FLIPPED, place(draw), TOLERANCE);
    }

    @Test
    void place_should_rotate_clockwise_about_the_anchor() {
        SpriteDraw draw = createDraw();

        draw.setRotation((float) (Math.PI / 2));

        Assertions.assertArrayEquals(ROTATED, place(draw), TOLERANCE);
    }

    @Test
    void place_should_stretch_a_source_region_to_the_destination_size() {
        SpriteDraw draw = createDraw();
        float[] coordinates = new float[SpritePlacement.COORDINATE_VALUES];

        draw.setSourceRegion(1, 1, 1, 1);
        draw.setDestinationSize(6, 3);
        SpritePlacement.placeTexture(LAYOUT, 0, draw, coordinates);

        Assertions.assertArrayEquals(STRETCHED, place(draw), TOLERANCE);
        Assertions.assertArrayEquals(REGION_TEXTURE, coordinates, TOLERANCE);

        draw.reset();
        SpritePlacement.placeTexture(LAYOUT, 0, draw, coordinates);

        Assertions.assertArrayEquals(TEXTURE, coordinates, TOLERANCE);
    }
}
