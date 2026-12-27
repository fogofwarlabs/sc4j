package org.fogofwarlabs.sc4j.engine.resource.texel;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the sizes and properties of texel formats, with sizes that are not multiples of the block dimension.
 */
final class TexelFormatTest {
    @Test
    void get_data_size_should_cover_partial_blocks() {
        Assertions.assertEquals(8, TexelFormat.BC1.getDataSize(1, 1));
        Assertions.assertEquals(2 * 2 * 16, TexelFormat.BC3.getDataSize(5, 8));
        Assertions.assertEquals(16, TexelFormat.BC2.getDataSize(4, 4));
        Assertions.assertEquals(3 * 2 * 4, TexelFormat.RGBA8.getDataSize(3, 2));
        Assertions.assertEquals(3 * 2, TexelFormat.R8.getDataSize(3, 2));
        Assertions.assertEquals(0, TexelFormat.BC1.getDataSize(0, 4));
        Assertions.assertEquals(65_536L * 65_536L * 4, TexelFormat.RGBA8.getDataSize(65_536, 65_536));
        Assertions.assertThrows(IllegalArgumentException.class, () -> TexelFormat.RG8.getDataSize(-1, 1));
    }

    @Test
    void get_level_size_should_halve_the_size_per_level_down_to_one_texel() {
        Assertions.assertEquals(16, TexelFormat.BC1.getLevelSize(8, 4, 0));
        Assertions.assertEquals(8, TexelFormat.BC1.getLevelSize(8, 4, 1));
        Assertions.assertEquals(8, TexelFormat.BC1.getLevelSize(8, 4, 3));
        Assertions.assertEquals(2 * 4, TexelFormat.RGBA8.getLevelSize(5, 3, 1));
        Assertions.assertEquals(2, TexelFormat.getLevelExtent(5, 1));
        Assertions.assertEquals(1, TexelFormat.getLevelExtent(5, 3));
        Assertions.assertEquals(1, TexelFormat.getLevelExtent(1, 40));
        Assertions.assertThrows(IllegalArgumentException.class, () -> TexelFormat.getLevelExtent(4, -1));
    }

    @Test
    void is_block_aligned_should_take_whole_blocks_and_rectangles_ending_at_the_edge() {
        Assertions.assertTrue(TexelFormat.BC1.isBlockAligned(4, 0, 4, 8, 16, 16));
        Assertions.assertTrue(TexelFormat.BC1.isBlockAligned(12, 12, 2, 2, 14, 14));
        Assertions.assertFalse(TexelFormat.BC1.isBlockAligned(2, 0, 4, 4, 16, 16));
        Assertions.assertFalse(TexelFormat.BC7.isBlockAligned(0, 0, 2, 4, 16, 16));
        Assertions.assertTrue(TexelFormat.RGBA8.isBlockAligned(1, 3, 2, 2, 16, 16));
    }

    @Test
    void formats_tell_their_channels_alpha_and_blocks() {
        Assertions.assertEquals(1, TexelFormat.R8.getChannelCount());
        Assertions.assertEquals(2, TexelFormat.RG8.getChannelCount());
        Assertions.assertEquals(4, TexelFormat.BC1.getChannelCount());
        Assertions.assertFalse(TexelFormat.R8.hasAlpha());
        Assertions.assertTrue(TexelFormat.RGBA32F.hasAlpha());
        Assertions.assertTrue(TexelFormat.BC3.isCompressed());
        Assertions.assertFalse(TexelFormat.RGBA8.isCompressed());
        Assertions.assertEquals(16, TexelFormat.RGBA32F.getUnitBytes());
        Assertions.assertEquals(8, TexelFormat.BC1.getUnitBytes());
        Assertions.assertEquals(1, TexelFormat.BC4.getChannelCount());
        Assertions.assertEquals(2, TexelFormat.BC5.getChannelCount());
        Assertions.assertFalse(TexelFormat.BC5.hasAlpha());
        Assertions.assertTrue(TexelFormat.BC7.hasAlpha());
        Assertions.assertEquals(8, TexelFormat.BC4.getDataSize(3, 3));
        Assertions.assertEquals(16, TexelFormat.BC7.getDataSize(3, 3));
    }
}
