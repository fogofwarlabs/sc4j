package org.fogofwarlabs.sc4j.engine.resource.texel;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.lang.foreign.MemorySegment;
import java.util.Arrays;

/**
 * Tests the block decoder against blocks computed by hand from the block format rules: four-colour and three-colour colour blocks, explicit
 * alpha, both value block modes, red and red-green value blocks, the block modes of BC7 with their partitions, p-bits, rotation and index
 * selection, partial blocks and rectangles.
 */
final class TexelDecoderTest {
    private static final int RED = 0xFFFF0000;
    private static final int GREEN = 0xFF00FF00;
    private static final int BLUE = 0xFF0000FF;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int BC7_BLOCK_BYTES = 16;
    /**
     * The texels of the second subset of each partition of two subsets, one bit per texel, row-major from the lowest bit.
     */
    private static final int @NotNull [] TWO_SUBSET_MASKS = {
            0xCCCC, 0x8888, 0xEEEE, 0xECC8, 0xC880, 0xFEEC, 0xFEC8, 0xEC80, 0xC800, 0xFFEC, 0xFE80, 0xE800, 0xFFE8, 0xFF00, 0xFFF0, 0xF000,
            0xF710, 0x008E, 0x7100, 0x08CE, 0x008C, 0x7310, 0x3100, 0x8CCE, 0x088C, 0x3110, 0x6666, 0x366C, 0x17E8, 0x0FF0, 0x718E, 0x399C,
            0xAAAA, 0xF0F0, 0x5A5A, 0x33CC, 0x3C3C, 0x55AA, 0x9696, 0xA55A, 0x73CE, 0x13C8, 0x324C, 0x3BDC, 0x6996, 0xC33C, 0x9966, 0x0660,
            0x0272, 0x04E4, 0x4E40, 0x2720, 0xC936, 0x936C, 0x39C6, 0x639C, 0x9336, 0x9CC6, 0x817E, 0xE718, 0xCCF0, 0x0FCC, 0x7744, 0xEE22
    };

    /**
     * Writes the bits of a BC7 block, lowest bit first.
     */
    private static final class BlockBits {
        private final byte @NotNull [] bytes;

        private int position;

        private BlockBits() {
            this.bytes = new byte[BC7_BLOCK_BYTES];

            this.position = 0;
        }

        private @NotNull BlockBits write(int value, int count) {
            for (int bit = 0; bit < count; bit++, this.position++) {
                if ((value >>> bit & 1) != 0) {
                    this.bytes[this.position / Byte.SIZE] |= (byte) (1 << this.position % Byte.SIZE);
                }
            }

            return this;
        }

        private @NotNull BlockBits repeat(int value, int count, int times) {
            for (int time = 0; time < times; time++) {
                this.write(value, count);
            }

            return this;
        }

        private @NotNull MemorySegment toSegment() {
            Assertions.assertEquals(BC7_BLOCK_BYTES * Byte.SIZE, this.position, "the bits of a block");

            return MemorySegment.ofArray(this.bytes);
        }
    }

    private static @NotNull MemorySegment toSegment(int @NotNull ... values) {
        byte[] bytes = new byte[values.length];

        for (int index = 0; index < values.length; index++) {
            bytes[index] = (byte) values[index];
        }

        return MemorySegment.ofArray(bytes);
    }

    private static int @NotNull [] decodeArgb(@NotNull TexelFormat format, int width, int height, @NotNull MemorySegment blocks) {
        int[] pixels = new int[width * height];

        TexelDecoder.decodeArgb(format, width, height, blocks, 0, 0, width, height, pixels, 0);

        return pixels;
    }

    @Test
    void bc1_four_colour_block_mixes_thirds_of_the_end_colours() {
        MemorySegment blocks = toSegment(0x00, 0xF8, 0x1F, 0x00, 0xE4, 0x00, 0x00, 0x00);
        int[] pixels = decodeArgb(TexelFormat.BC1, 4, 4, blocks);

        Assertions.assertEquals(RED, pixels[0]);
        Assertions.assertEquals(BLUE, pixels[1]);
        Assertions.assertEquals(0xFFAA0055, pixels[2]);
        Assertions.assertEquals(0xFF5500AA, pixels[3]);
        Assertions.assertEquals(RED, pixels[15]);
    }

    @Test
    void bc1_three_colour_block_has_the_halfway_colour_and_transparent_black() {
        MemorySegment blocks = toSegment(0x1F, 0x00, 0x00, 0xF8, 0x0E, 0x00, 0x00, 0x00);
        int[] pixels = decodeArgb(TexelFormat.BC1, 4, 4, blocks);

        Assertions.assertEquals(0xFF7F007F, pixels[0]);
        Assertions.assertEquals(0, pixels[1]);
        Assertions.assertEquals(BLUE, pixels[2]);
    }

    @Test
    void bc2_block_has_explicit_alpha_and_always_four_colours() {
        MemorySegment blocks = toSegment(0x8F, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
                                         0x00, 0x00, 0xFF, 0xFF, 0x1E, 0x00, 0x00, 0x00);
        int[] pixels = decodeArgb(TexelFormat.BC2, 4, 4, blocks);

        Assertions.assertEquals(0xFF555555, pixels[0]);
        Assertions.assertEquals(0x88AAAAAA, pixels[1]);
        Assertions.assertEquals(0x00FFFFFF, pixels[2]);
    }

    @Test
    void bc3_blocks_interpolate_eight_or_six_alphas() {
        MemorySegment blocks = toSegment(200, 100, 0x88, 0x0E, 0x00, 0x00, 0x00, 0x00, 0x00, 0xF8, 0x00, 0xF8, 0x00, 0x00, 0x00, 0x00,
                                         50, 150, 0xF2, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0xF8, 0x00, 0xF8, 0x00, 0x00, 0x00, 0x00);
        int[] pixels = decodeArgb(TexelFormat.BC3, 8, 4, blocks);

        Assertions.assertEquals(0xC8FF0000, pixels[0]);
        Assertions.assertEquals(0x64FF0000, pixels[1]);
        Assertions.assertEquals(0xB9FF0000, pixels[2]);
        Assertions.assertEquals(0x72FF0000, pixels[3]);
        Assertions.assertEquals(0x46FF0000, pixels[4]);
        Assertions.assertEquals(0x00FF0000, pixels[5]);
        Assertions.assertEquals(0xFFFF0000, pixels[6]);
    }

    @Test
    void decode_should_write_rgba_bytes_of_partial_blocks() {
        MemorySegment blocks = toSegment(0x00, 0xF8, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0xE0, 0x07, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
                                         0x1F, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0xFF, 0xFF, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00);
        byte[] rgba = new byte[5 * 5 * 4];

        TexelDecoder.decode(TexelFormat.BC1, 5, 5, blocks, MemorySegment.ofArray(rgba));

        Assertions.assertArrayEquals(new byte[]{(byte) 0xFF, 0, 0, (byte) 0xFF}, Arrays.copyOfRange(rgba, 0, 4));
        Assertions.assertArrayEquals(new byte[]{0, (byte) 0xFF, 0, (byte) 0xFF}, Arrays.copyOfRange(rgba, 4 * 4, 5 * 4));
        Assertions.assertArrayEquals(new byte[]{0, 0, (byte) 0xFF, (byte) 0xFF}, Arrays.copyOfRange(rgba, 4 * 5 * 4, 4 * 5 * 4 + 4));
        Assertions.assertArrayEquals(new byte[]{(byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF},
                                     Arrays.copyOfRange(rgba, rgba.length - 4, rgba.length));
    }

    @Test
    void decode_argb_should_write_a_rectangle_across_blocks() {
        MemorySegment blocks = toSegment(0x00, 0xF8, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0xE0, 0x07, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
                                         0x1F, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0xFF, 0xFF, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00);
        int[] pixels = new int[1 + 2 * 2];

        TexelDecoder.decodeArgb(TexelFormat.BC1, 5, 5, blocks, 3, 3, 2, 2, pixels, 1);

        Assertions.assertArrayEquals(new int[]{0, RED, GREEN, BLUE, WHITE}, pixels);
    }

    @Test
    void bc4_and_bc5_value_blocks_decode_to_red_and_green_bytes() {
        MemorySegment red = toSegment(200, 100, 0x88, 0x0E, 0x00, 0x00, 0x00, 0x00);
        MemorySegment redGreen = toSegment(200, 100, 0x88, 0x0E, 0x00, 0x00, 0x00, 0x00, 50, 150, 0x3E, 0x00, 0x00, 0x00, 0x00, 0x00);
        byte[] reds = new byte[4 * 4];
        byte[] redGreens = new byte[4 * 4 * 2];

        TexelDecoder.decode(TexelFormat.BC4, 4, 4, red, MemorySegment.ofArray(reds));
        TexelDecoder.decode(TexelFormat.BC5, 4, 4, redGreen, MemorySegment.ofArray(redGreens));

        Assertions.assertEquals(TexelFormat.R8, TexelDecoder.getDecodedFormat(TexelFormat.BC4));
        Assertions.assertEquals(TexelFormat.RG8, TexelDecoder.getDecodedFormat(TexelFormat.BC5));
        Assertions.assertArrayEquals(new byte[]{(byte) 200, 100, (byte) 185, 114, (byte) 200}, Arrays.copyOf(reds, 5));
        Assertions.assertArrayEquals(new byte[]{(byte) 200, 0, 100, (byte) 255, (byte) 185, 50}, Arrays.copyOf(redGreens, 6));
        Assertions.assertEquals(0xFF64FF00, decodeArgb(TexelFormat.BC5, 4, 4, redGreen)[1]);
        Assertions.assertEquals(0xFFC80000, decodeArgb(TexelFormat.BC4, 4, 4, red)[0]);
    }

    @Test
    void bc7_mode_6_block_interpolates_one_subset_with_four_bit_indices_and_p_bits() {
        BlockBits bits = new BlockBits().write(1 << 6, 7)
                                        .write(0, 7).write(127, 7)
                                        .write(0, 7).write(0, 7)
                                        .write(0, 7).write(0, 7)
                                        .write(127, 7).write(127, 7)
                                        .write(0, 1).write(1, 1)
                                        .write(0, 3).write(15, 4).write(8, 4).repeat(0, 4, 13);
        int[] pixels = decodeArgb(TexelFormat.BC7, 4, 4, bits.toSegment());

        Assertions.assertEquals(0xFE000000, pixels[0]);
        Assertions.assertEquals(0xFFFF0101, pixels[1]);
        Assertions.assertEquals(0xFF870101, pixels[2]);
    }

    @Test
    void bc7_mode_1_block_colours_each_subset_of_its_partition() {
        BlockBits bits = new BlockBits().write(0b10, 2).write(13, 6)
                                        .write(63, 6).write(63, 6).write(0, 6).write(0, 6)
                                        .write(0, 6).write(0, 6).write(63, 6).write(63, 6)
                                        .repeat(0, 6, 4)
                                        .write(1, 1).write(1, 1)
                                        .write(0, 2).repeat(0, 3, 14).write(0, 2);
        int[] pixels = decodeArgb(TexelFormat.BC7, 4, 4, bits.toSegment());

        Assertions.assertEquals(0xFFFF0202, pixels[0]);
        Assertions.assertEquals(0xFFFF0202, pixels[7]);
        Assertions.assertEquals(0xFF02FF02, pixels[8]);
        Assertions.assertEquals(0xFF02FF02, pixels[15]);
    }

    @Test
    void bc7_two_subset_partitions_follow_the_partition_table() {
        for (int partition = 0; partition < TWO_SUBSET_MASKS.length; partition++) {
            BlockBits bits = new BlockBits().write(0b10, 2).write(partition, 6)
                                            .repeat(0, 6, 2).repeat(63, 6, 2)
                                            .repeat(0, 6, 2).repeat(63, 6, 2)
                                            .repeat(0, 6, 2).repeat(63, 6, 2)
                                            .write(0, 1).write(1, 1)
                                            .repeat(0, 1, 46);
            int[] pixels = decodeArgb(TexelFormat.BC7, 4, 4, bits.toSegment());

            for (int texel = 0; texel < pixels.length; texel++) {
                int expected = (TWO_SUBSET_MASKS[partition] >>> texel & 1) != 0 ? WHITE : 0xFF000000;

                Assertions.assertEquals(expected, pixels[texel], "partition " + partition + ", texel " + texel);
            }
        }
    }

    @Test
    void bc7_mode_2_block_reads_shorter_indices_at_the_anchors_of_three_subsets() {
        String[] partitions = {"0011001102212222", "0111201122012220"};
        int[] partitionNumbers = {0, 63};
        int[][] anchors = {{0, 3, 15}, {0, 3, 8}};
        int[] colors = {0xFF540000, 0xFF005400, 0xFF000054};

        for (int index = 0; index < partitions.length; index++) {
            BlockBits bits = new BlockBits().write(0b100, 3).write(partitionNumbers[index], 6)
                                            .write(0, 5).write(31, 5).repeat(0, 5, 4)
                                            .repeat(0, 5, 2).write(0, 5).write(31, 5).repeat(0, 5, 2)
                                            .repeat(0, 5, 4).write(0, 5).write(31, 5);

            for (int texel = 0; texel < 16; texel++) {
                int subset = partitions[index].charAt(texel) - '0';

                bits.write(1, anchors[index][subset] == texel ? 1 : 2);
            }

            int[] pixels = decodeArgb(TexelFormat.BC7, 4, 4, bits.toSegment());

            for (int texel = 0; texel < pixels.length; texel++) {
                Assertions.assertEquals(colors[partitions[index].charAt(texel) - '0'], pixels[texel], "texel " + texel);
            }
        }
    }

    @Test
    void bc7_mode_5_block_rotates_alpha_into_red() {
        BlockBits bits = new BlockBits().write(1 << 5, 6).write(1, 2)
                                        .write(127, 7).write(127, 7).repeat(0, 7, 4)
                                        .write(0x40, 8).write(0x40, 8)
                                        .repeat(0, 1, 31).repeat(0, 1, 31);
        int[] pixels = decodeArgb(TexelFormat.BC7, 4, 4, bits.toSegment());

        Assertions.assertEquals(0xFF400000, pixels[0]);
    }

    @Test
    void bc7_mode_4_block_with_index_selection_reads_colour_from_the_second_indices() {
        BlockBits bits = new BlockBits().write(1 << 4, 5).write(0, 2).write(1, 1)
                                        .write(0, 5).write(31, 5).repeat(0, 5, 4)
                                        .write(0, 6).write(63, 6)
                                        .write(0, 1).write(1, 2).repeat(0, 2, 14)
                                        .write(0, 2).write(7, 3).repeat(0, 3, 14);
        int[] pixels = decodeArgb(TexelFormat.BC7, 4, 4, bits.toSegment());

        Assertions.assertEquals(0, pixels[0]);
        Assertions.assertEquals(0x54FF0000, pixels[1]);
    }

    @Test
    void bc7_block_without_a_mode_is_transparent_black() {
        byte[] rgba = new byte[4 * 4 * 4];

        Arrays.fill(rgba, (byte) 1);
        TexelDecoder.decode(TexelFormat.BC7, 4, 4, MemorySegment.ofArray(new byte[BC7_BLOCK_BYTES]), MemorySegment.ofArray(rgba));

        Assertions.assertArrayEquals(new byte[4 * 4 * 4], rgba);
    }

    @Test
    void decoder_should_refuse_other_formats_short_blocks_and_outside_rectangles() {
        MemorySegment blocks = toSegment(0, 0, 0, 0, 0, 0, 0, 0);
        MemorySegment destination = MemorySegment.ofArray(new byte[4 * 4 * 4]);

        Assertions.assertThrows(IllegalArgumentException.class, () -> TexelDecoder.decode(TexelFormat.RGBA8, 4, 4, blocks, destination));
        Assertions.assertThrows(IllegalArgumentException.class, () -> TexelDecoder.getDecodedFormat(TexelFormat.R8));
        Assertions.assertThrows(IllegalArgumentException.class, () -> TexelDecoder.decode(TexelFormat.BC3, 4, 4, blocks, destination));
        Assertions.assertThrows(IllegalArgumentException.class, () -> TexelDecoder.decode(TexelFormat.BC1, 8, 4, blocks, destination));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> TexelDecoder.decode(TexelFormat.BC1, 4, 4, blocks, MemorySegment.ofArray(new byte[3])));
        Assertions.assertThrows(IndexOutOfBoundsException.class,
                                () -> TexelDecoder.decodeArgb(TexelFormat.BC1, 4, 4, blocks, 3, 0, 2, 1, new int[2], 0));
        Assertions.assertThrows(IndexOutOfBoundsException.class,
                                () -> TexelDecoder.decodeArgb(TexelFormat.BC1, 4, 4, blocks, 0, 0, 2, 2, new int[3], 0));
    }
}
