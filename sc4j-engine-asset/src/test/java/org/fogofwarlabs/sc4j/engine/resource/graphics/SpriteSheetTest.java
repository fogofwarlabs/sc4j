package org.fogofwarlabs.sc4j.engine.resource.graphics;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests the checks of sprite sheets and layouts, frames that share pixels and per-frame values.
 */
final class SpriteSheetTest {
    private static final int ATLAS_WIDTH = 4;
    private static final int ATLAS_HEIGHT = 2;

    private static final @NotNull FrameProperty<Integer> DEPTH = new FrameProperty<>("depth", Integer.class, 0);

    private static @NotNull SpriteLayout createLayout() {
        return SpriteLayout.builder(2, 2, ATLAS_WIDTH, ATLAS_HEIGHT)
                           .addFrame(new SpriteFrame(-1, 0, 2, 2, 0, 0))
                           .addFrame(new SpriteFrame(0, 0, 2, 2, 2, 0))
                           .addFrame(new SpriteFrame(1, 1, 2, 2, 0, 0))
                           .setValue(DEPTH, 1, 7)
                           .build();
    }

    private static @NotNull SheetLayer createLayer(@NotNull LayerRole role, int width, int height) {
        return SheetLayer.of(role, PixelStorage.ofAlpha(width, height, new byte[width * height]));
    }

    @Test
    void constructor_should_reject_broken_layers() {
        SpriteLayout layout = createLayout();
        SheetLayer color = SheetLayer.of(LayerRoles.COLOR, PixelStorage.ofRgba(ATLAS_WIDTH, ATLAS_HEIGHT, new int[ATLAS_WIDTH * ATLAS_HEIGHT]));
        SheetLayer indexedMask = SheetLayer.of(LayerRoles.TEAM_MASK, PixelStorage.ofIndexed(ATLAS_WIDTH, ATLAS_HEIGHT,
                                                                                            new byte[ATLAS_WIDTH * ATLAS_HEIGHT]));

        Assertions.assertThrows(IllegalArgumentException.class, () -> new SpriteSheet(layout, List.of()), "no layer");
        Assertions.assertThrows(IllegalArgumentException.class, () -> new SpriteSheet(layout, List.of(color, color)), "a role twice");
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new SpriteSheet(layout, List.of(color, createLayer(LayerRoles.SHADOW, ATLAS_WIDTH, ATLAS_WIDTH))),
                                "another aspect ratio");
        Assertions.assertThrows(IllegalArgumentException.class, () -> new SpriteSheet(layout, List.of(color, indexedMask)),
                                "indices for a scalar role");
    }

    @Test
    void layers_may_have_other_resolutions_of_the_same_aspect_ratio() {
        SheetLayer color = SheetLayer.of(LayerRoles.COLOR, PixelStorage.ofRgba(ATLAS_WIDTH * 2, ATLAS_HEIGHT * 2,
                                                                               new int[ATLAS_WIDTH * ATLAS_HEIGHT * 4]));
        SpriteSheet sheet = new SpriteSheet(createLayout(), List.of(color, createLayer(LayerRoles.TEAM_MASK, ATLAS_WIDTH, ATLAS_HEIGHT)));

        Assertions.assertEquals(2.0, sheet.getTexelsPerPixel(LayerRoles.COLOR));
        Assertions.assertEquals(1.0, sheet.getTexelsPerPixel(LayerRoles.TEAM_MASK));
        Assertions.assertTrue(sheet.hasLayer(LayerRoles.TEAM_MASK));
        Assertions.assertNull(sheet.findLayer(LayerRoles.SHADOW));
        Assertions.assertThrows(IllegalArgumentException.class, () -> sheet.getLayer(LayerRoles.SHADOW));
    }

    @Test
    void with_units_per_pixel_should_keep_the_frames_and_values_of_the_layout() {
        SpriteLayout layout = createLayout();
        SpriteLayout detail = layout.withUnitsPerPixel(2);
        SheetLayer color = SheetLayer.of(LayerRoles.COLOR, PixelStorage.ofRgba(ATLAS_WIDTH, ATLAS_HEIGHT, new int[ATLAS_WIDTH * ATLAS_HEIGHT]));

        Assertions.assertEquals(2, detail.getUnitsPerPixel());
        Assertions.assertEquals(1, layout.getUnitsPerPixel());
        Assertions.assertEquals(layout.getBoxWidth(), detail.getBoxWidth());
        Assertions.assertEquals(layout.getFrameCount(), detail.getFrameCount());
        Assertions.assertSame(layout.getFrame(1), detail.getFrame(1));
        Assertions.assertEquals(7, detail.getValues(DEPTH).get(1));
        Assertions.assertEquals(2.0, new SpriteSheet(detail, List.of(color)).getTexelsPerPixel(LayerRoles.COLOR));
        Assertions.assertThrows(IllegalArgumentException.class, () -> layout.withUnitsPerPixel(0));
    }

    @Test
    void build_should_reject_frames_outside_the_atlas_and_accept_frames_outside_the_box() {
        SpriteLayout.Builder outside = SpriteLayout.builder(2, 2, ATLAS_WIDTH, ATLAS_HEIGHT).addFrame(new SpriteFrame(0, 0, 2, 2, 3, 0));

        Assertions.assertThrows(IllegalArgumentException.class, outside::build);
        Assertions.assertEquals(-1, createLayout().getFrame(0).getX());
    }

    @Test
    void frames_of_the_same_atlas_rectangle_have_the_same_pixels() {
        SpriteLayout layout = createLayout();

        Assertions.assertTrue(layout.getFrame(0).hasSamePixels(layout.getFrame(2)), "the box position does not count");
        Assertions.assertFalse(layout.getFrame(0).hasSamePixels(layout.getFrame(1)));
    }

    @Test
    void frame_values_should_give_the_default_for_frames_without_value() {
        SpriteLayout layout = createLayout();
        FrameValues<Integer> depths = layout.getValues(DEPTH);
        FrameValues<String> names = layout.getValues(new FrameProperty<>("name", String.class, "none"));

        Assertions.assertEquals(layout.getFrameCount(), depths.getFrameCount());
        Assertions.assertEquals(0, depths.get(0));
        Assertions.assertEquals(7, depths.get(1));
        Assertions.assertEquals("none", names.get(2));
        Assertions.assertTrue(layout.hasValues(DEPTH));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> depths.get(layout.getFrameCount()));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> SpriteLayout.builder(1, 1, 1, 1).addFrame(new SpriteFrame(0, 0, 1, 1, 0, 0)).setValue(DEPTH, 1, 2).build());
    }
}
