package org.fogofwarlabs.sc4j.engine.resource.graphics;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

/**
 * Tests the straight mask mix of team colours, the composition of a frame in a team colour and the scalar layers read in colour texels.
 */
final class TeamColorComposerTest {
    private static final int RED_TEAM = 0xFF0000;
    private static final int HALF_MASK = 128;

    @Test
    void mix_should_blend_the_team_colour_by_the_mask() {
        Assertions.assertEquals(0x123456, TeamColorComposer.mix(0xFF123456, RED_TEAM, 0));
        Assertions.assertEquals(RED_TEAM, TeamColorComposer.mix(0x123456, RED_TEAM, 255));
        Assertions.assertEquals(0x902030, TeamColorComposer.mix(0x204060, RED_TEAM, HALF_MASK));
    }

    @Test
    void compose_argb_should_mix_the_masked_pixels_of_a_frame_and_clear_transparent_ones() throws IOException {
        SpriteLayout layout = SpriteLayout.builder(2, 1, 3, 1)
                                          .addFrame(new SpriteFrame(0, 0, 1, 1, 0, 0))
                                          .addFrame(new SpriteFrame(0, 0, 2, 1, 1, 0))
                                          .build();
        PixelStorage color = PixelStorage.ofRgba(3, 1, new int[]{0xFF000000, 0x80204060, 0x00FFFFFF});
        PixelStorage mask = PixelStorage.ofAlpha(3, 1, new byte[]{0, (byte) HALF_MASK, (byte) 255});
        SpriteSheet sheet = new SpriteSheet(layout, List.of(SheetLayer.of(LayerRoles.COLOR, color), SheetLayer.of(LayerRoles.TEAM_MASK, mask)));
        int[] pixels = new int[3];

        TeamColorComposer.composeArgb(sheet, 1, RED_TEAM << 8 | 0xFF, pixels, 1);

        Assertions.assertArrayEquals(new int[]{0, 0x80902030, 0}, pixels);
    }

    @Test
    void compose_argb_should_refuse_a_colour_layer_of_palette_indices() {
        SpriteLayout layout = SpriteLayout.builder(1, 1, 1, 1).addFrame(new SpriteFrame(0, 0, 1, 1, 0, 0)).build();
        SpriteSheet sheet = new SpriteSheet(layout, List.of(SheetLayer.of(LayerRoles.COLOR, PixelStorage.ofIndexed(1, 1, new byte[]{1}))));

        Assertions.assertThrows(IllegalArgumentException.class, () -> TeamColorComposer.composeArgb(sheet, 0, RED_TEAM << 8 | 0xFF, new int[1], 0));
    }

    @Test
    void compose_argb_should_sample_a_mask_of_another_resolution_at_the_nearest_texel() throws IOException {
        SpriteLayout layout = SpriteLayout.builder(2, 2, 4, 2).addFrame(new SpriteFrame(0, 0, 2, 2, 1, 0)).build();
        int[] colors = new int[8];

        Arrays.fill(colors, 0xFF204060);

        PixelStorage color = PixelStorage.ofRgba(4, 2, colors);
        PixelStorage mask = PixelStorage.ofAlpha(2, 1, new byte[]{0, (byte) HALF_MASK});
        SpriteSheet sheet = new SpriteSheet(layout, List.of(SheetLayer.of(LayerRoles.COLOR, color), SheetLayer.of(LayerRoles.TEAM_MASK, mask)));
        int[] pixels = new int[5];

        TeamColorComposer.composeArgb(sheet, 0, RED_TEAM << 8 | 0xFF, pixels, 1);

        Assertions.assertArrayEquals(new int[]{0, 0xFF204060, 0xFF902030, 0xFF204060, 0xFF902030}, pixels);
    }
}
