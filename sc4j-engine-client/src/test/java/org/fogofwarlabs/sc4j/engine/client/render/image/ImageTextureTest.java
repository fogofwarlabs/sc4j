package org.fogofwarlabs.sc4j.engine.client.render.image;

import org.fogofwarlabs.sc4j.engine.client.render.TextureSampling;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * Tests that the software texture stores packed {@code 0xAARRGGBB} pixels of whole rows and refuses pixels that do not cover them, and that
 * it takes block texels only on block boundaries.
 */
final class ImageTextureTest {
    private static final int SIZE = 4;
    private static final int PIXEL = 0x80112233;
    private static final int OTHER_PIXEL = 0xFF445566;
    private static final int BLOCK_SIZE = 8;

    @Test
    void write_argb_rows_should_store_only_the_given_rows() {
        ImageGraphicsDevice device = new ImageGraphicsDevice(SIZE, SIZE);
        int[] argb = new int[SIZE * SIZE];

        Arrays.fill(argb, PIXEL);

        try (ImageTexture texture = device.createTexture(SIZE, SIZE, TexelFormat.RGBA8, TextureSampling.NEAREST)) {
            texture.writeArgb(new int[SIZE * SIZE]);
            texture.writeArgbRows(1, 2, argb);

            Assertions.assertEquals(0, texture.getImage().getRGB(0, 0));
            Assertions.assertEquals(PIXEL, texture.getImage().getRGB(SIZE - 1, 1));
            Assertions.assertEquals(PIXEL, texture.getImage().getRGB(0, 2));
            Assertions.assertEquals(0, texture.getImage().getRGB(0, SIZE - 1));
        }
    }

    @Test
    void write_argb_should_replace_every_texel() {
        ImageGraphicsDevice device = new ImageGraphicsDevice(SIZE, SIZE);
        int[] argb = new int[SIZE * SIZE];

        Arrays.fill(argb, OTHER_PIXEL);

        try (ImageTexture texture = device.createTexture(SIZE, SIZE, TexelFormat.RGBA8, TextureSampling.NEAREST)) {
            texture.writeArgb(argb);

            Assertions.assertEquals(OTHER_PIXEL, texture.getImage().getRGB(0, 0));
            Assertions.assertEquals(OTHER_PIXEL, texture.getImage().getRGB(SIZE - 1, SIZE - 1));
            Assertions.assertThrows(IllegalArgumentException.class, () -> texture.writeArgbRows(0, SIZE - 1, new int[SIZE]));
        }

        try (ImageTexture texture = device.createTexture(SIZE, SIZE, TexelFormat.R8, TextureSampling.NEAREST)) {
            Assertions.assertThrows(IllegalArgumentException.class, () -> texture.writeArgb(argb));
        }
    }

    @Test
    void write_should_take_block_texels_only_on_block_boundaries() {
        ImageGraphicsDevice device = new ImageGraphicsDevice(SIZE, SIZE);
        ByteBuffer blocks = ByteBuffer.allocate((int) TexelFormat.BC1.getDataSize(SIZE, SIZE));

        try (ImageTexture texture = device.createTexture(BLOCK_SIZE, BLOCK_SIZE, TexelFormat.BC1, TextureSampling.NEAREST)) {
            texture.write(SIZE, 0, SIZE, SIZE, blocks);

            Assertions.assertThrows(IllegalArgumentException.class, () -> texture.write(2, 0, SIZE, SIZE, blocks));
            Assertions.assertThrows(IllegalArgumentException.class, () -> texture.write(0, 0, 2, SIZE, blocks));
        }
    }
}
