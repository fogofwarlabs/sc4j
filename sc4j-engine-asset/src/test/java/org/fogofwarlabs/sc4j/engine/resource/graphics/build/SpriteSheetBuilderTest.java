package org.fogofwarlabs.sc4j.engine.resource.graphics.build;

import org.fogofwarlabs.sc4j.engine.resource.graphics.*;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Map;

/**
 * Tests that built sheets cut frames to their visible box at the right place, store equal frames once and keep the frame values.
 */
final class SpriteSheetBuilderTest {
    private static final int BOX_SIZE = 4;
    private static final int OPAQUE_RED = 0xFFFF0000;
    private static final byte MASK_VALUE = (byte) 0x80;

    private static final @NotNull FrameProperty<Integer> DEPTH = new FrameProperty<>("depth", Integer.class, 0);

    private static @NotNull Map<@NotNull LayerRole, @NotNull PixelStorage> createFrame(int colorX, int colorY, int maskX, int maskY) {
        int[] colors = new int[BOX_SIZE * BOX_SIZE];
        byte[] mask = new byte[BOX_SIZE * BOX_SIZE];

        colors[colorY * BOX_SIZE + colorX] = OPAQUE_RED;
        mask[maskY * BOX_SIZE + maskX]     = MASK_VALUE;

        return Map.of(LayerRoles.COLOR, PixelStorage.ofRgba(BOX_SIZE, BOX_SIZE, colors),
                      LayerRoles.TEAM_MASK, PixelStorage.ofAlpha(BOX_SIZE, BOX_SIZE, mask));
    }

    @Test
    void build_should_cut_frames_to_the_box_of_every_visible_layer_and_store_equal_frames_once() {
        SpriteSheet sheet = SpriteSheetBuilder.create(BOX_SIZE, BOX_SIZE, 2, 3)
                                              .setTrimmed(true)
                                              .addFrame(createFrame(1, 2, 3, 3))
                                              .addFrame(createFrame(0, 0, 0, 0))
                                              .addFrame(createFrame(1, 2, 3, 3))
                                              .addFrame(Map.of(LayerRoles.COLOR, PixelStorage.ofRgba(BOX_SIZE, BOX_SIZE, new int[BOX_SIZE * BOX_SIZE]),
                                                               LayerRoles.TEAM_MASK, PixelStorage.ofAlpha(BOX_SIZE, BOX_SIZE,
                                                                                                          new byte[BOX_SIZE * BOX_SIZE])))
                                              .setValue(DEPTH, 1, 5)
                                              .build();
        SpriteLayout layout = sheet.getLayout();
        SpriteFrame first = layout.getFrame(0);
        SpriteFrame second = layout.getFrame(1);
        PixelStorage color = (PixelStorage) sheet.getLayer(LayerRoles.COLOR).getStorage();
        PixelStorage mask = (PixelStorage) sheet.getLayer(LayerRoles.TEAM_MASK).getStorage();

        Assertions.assertEquals(2, layout.getAnchorX());
        Assertions.assertEquals(1, first.getX());
        Assertions.assertEquals(2, first.getY());
        Assertions.assertEquals(3, first.getWidth(), "the mask widens the box");
        Assertions.assertEquals(2, first.getHeight());
        Assertions.assertEquals(OPAQUE_RED, color.getValue(first.getAtlasX(), first.getAtlasY()));
        Assertions.assertEquals(MASK_VALUE & 0xFF, mask.getValue(first.getAtlasX() + 2, first.getAtlasY() + 1));
        Assertions.assertEquals(0, second.getX());
        Assertions.assertEquals(1, second.getWidth());
        Assertions.assertTrue(first.hasSamePixels(layout.getFrame(2)));
        Assertions.assertFalse(first.hasSamePixels(second));
        Assertions.assertTrue(layout.getFrame(3).isEmpty(), "nothing visible");
        Assertions.assertEquals(5, layout.getValues(DEPTH).get(1));
    }

    @Test
    void build_should_keep_whole_frames_unless_trimmed() {
        SpriteSheet sheet = SpriteSheetBuilder.create(BOX_SIZE, BOX_SIZE, 0, 0).addFrame(createFrame(1, 1, 1, 1)).build();
        SpriteFrame frame = sheet.getLayout().getFrame(0);

        Assertions.assertEquals(0, frame.getX());
        Assertions.assertEquals(BOX_SIZE, frame.getWidth());
        Assertions.assertEquals(BOX_SIZE, sheet.getLayout().getAtlasWidth());
    }

    @Test
    void add_frame_should_reject_frames_of_another_size_or_other_roles() {
        SpriteSheetBuilder builder = SpriteSheetBuilder.create(BOX_SIZE, BOX_SIZE, 0, 0).addFrame(createFrame(0, 0, 0, 0));
        PixelStorage small = PixelStorage.ofRgba(1, 1, new int[1]);
        PixelStorage colors = PixelStorage.ofRgba(BOX_SIZE, BOX_SIZE, new int[BOX_SIZE * BOX_SIZE]);
        PixelStorage indices = PixelStorage.ofIndexed(BOX_SIZE, BOX_SIZE, new byte[BOX_SIZE * BOX_SIZE]);

        Assertions.assertThrows(IllegalArgumentException.class, () -> builder.addFrame(Map.of(LayerRoles.COLOR, small)));
        Assertions.assertThrows(IllegalArgumentException.class, () -> builder.addFrame(Map.of(LayerRoles.COLOR, colors)));
        Assertions.assertThrows(IllegalArgumentException.class, () -> builder.addFrame(Map.of(LayerRoles.SHADOW, indices)));
        Assertions.assertThrows(IllegalStateException.class, () -> SpriteSheetBuilder.create(BOX_SIZE, BOX_SIZE, 0, 0).build());
    }
}
