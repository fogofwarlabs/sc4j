package org.fogofwarlabs.sc4j.engine.resource.graphics;

import org.fogofwarlabs.sc4j.engine.resource.texel.ByteContent;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

/**
 * Tests the texel order of pixel storages read as ARGB, their CPU readers and the level size checks of block storages.
 */
final class LayerStorageTest {
    private static final int OPAQUE = 0xFF000000;

    @Test
    void read_argb_should_read_rgba_bytes_in_memory_order() throws IOException {
        byte[] bytes = {0x11, 0x22, 0x33, 0x44, 0x55, 0x66, 0x77, (byte) 0x88};
        PixelStorage storage = PixelStorage.of(PixelFormat.RGBA_8888, 2, 1, List.of(ByteContent.copyOf(bytes)));
        int[] pixels = new int[2];

        storage.readArgb(0, 0, 0, 2, 1, pixels, 0);

        Assertions.assertArrayEquals(new int[]{0x44112233, 0x88556677}, pixels);
        Assertions.assertEquals(0x88556677, storage.getValue(1, 0));
    }

    @Test
    void read_argb_should_give_the_colours_of_rgba_pixels_and_eight_bit_values_as_opaque_red() throws IOException {
        int[] colors = {0x80102030, 0xFF405060, 0, 0x01020304};
        PixelStorage rgba = PixelStorage.ofRgba(2, 2, colors);
        PixelStorage alpha = PixelStorage.ofAlpha(2, 1, new byte[]{0x12, (byte) 0xF0});
        int[] pixels = new int[2];
        int[] values = new int[2];

        rgba.readArgb(0, 0, 1, 2, 1, pixels, 0);
        alpha.readArgb(0, 0, 0, 2, 1, values, 0);
        alpha.copyValues(0, 0, 2, 1, new int[2], 0);

        Assertions.assertArrayEquals(new int[]{0, 0x01020304}, pixels);
        Assertions.assertArrayEquals(new int[]{OPAQUE | 0x12 << 16, OPAQUE | 0xF0 << 16}, values);
        Assertions.assertEquals(0xF0, alpha.getValue(1, 0));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> rgba.readArgb(0, 1, 1, 2, 1, pixels, 0));
    }

    @Test
    void of_should_reject_levels_of_another_size() {
        ByteContent block = ByteContent.copyOf(new byte[8]);

        Assertions.assertEquals(16, BlockStorage.of(TexelFormat.BC1, 5, 3, List.of(ByteContent.copyOf(new byte[16]))).getByteSize(),
                                "two blocks for five texels");
        Assertions.assertEquals(3, BlockStorage.of(TexelFormat.BC1, 4, 4, List.of(block, block, block)).getLevelCount());
        Assertions.assertThrows(IllegalArgumentException.class, () -> BlockStorage.of(TexelFormat.BC1, 8, 4, List.of(block)));
        Assertions.assertThrows(IllegalArgumentException.class, () -> BlockStorage.of(TexelFormat.BC1, 4, 4, List.of()));
        Assertions.assertThrows(IllegalArgumentException.class, () -> BlockStorage.of(TexelFormat.RGBA8, 1, 1, List.of(block)));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> PixelStorage.of(PixelFormat.ALPHA_8, 2, 2, List.of(ByteContent.copyOf(new byte[3]))));
    }
}
