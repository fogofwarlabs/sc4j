package org.fogofwarlabs.sc4j.engine.resource.texel;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteOrder;
import java.util.Arrays;

/**
 * Decodes block-compressed texels on the CPU, each format to its decoded format ({@link #getDecodedFormat}): {@link TexelFormat#BC1},
 * {@link TexelFormat#BC2}, {@link TexelFormat#BC3} and {@link TexelFormat#BC7} to {@link TexelFormat#RGBA8} texels with straight alpha,
 * {@link TexelFormat#BC4} to {@link TexelFormat#R8} and {@link TexelFormat#BC5} to {@link TexelFormat#RG8}. The engine decodes blocks for
 * devices that do not store a format and for readers of pixels; it has no encoder.
 * <p>
 * A colour block holds two RGB565 end colours and a two-bit selector per texel. Four-colour blocks add the colours at one and two thirds
 * between the end colours; a {@link TexelFormat#BC1} block whose first end colour is not greater than the second has the colour halfway
 * between them and transparent black instead. {@link TexelFormat#BC2} adds a four-bit alpha per texel and {@link TexelFormat#BC3} a value
 * block for alpha; the colour blocks of both always have four colours. A value block holds two end values and a three-bit selector per texel:
 * six values between them when the first is greater, else four values between them, {@code 0} and {@code 255}. {@link TexelFormat#BC4} is
 * one value block for red and {@link TexelFormat#BC5} one for red and one for green. Mixed channels of these formats round down.
 * <p>
 * A {@link TexelFormat#BC7} block names its mode in its lowest bits and holds one to three subsets of texels, each with two end colours, and
 * a weight between them per texel; a block without a mode decodes to transparent black.
 */
public final class TexelDecoder {
    private static final @NotNull ValueLayout.OfShort SHORT_LITTLE_ENDIAN = ValueLayout.JAVA_SHORT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);
    private static final @NotNull ValueLayout.OfInt INT_LITTLE_ENDIAN = ValueLayout.JAVA_INT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);
    private static final @NotNull ValueLayout.OfLong LONG_LITTLE_ENDIAN = ValueLayout.JAVA_LONG_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);

    private static final int BLOCK_TEXELS = TexelFormat.BLOCK_DIMENSION * TexelFormat.BLOCK_DIMENSION;
    /**
     * The offset of the second half of a sixteen-byte block: the colour block after an alpha block, or the green value block.
     */
    private static final int SECOND_HALF_OFFSET = 8;
    private static final int SECOND_COLOR_OFFSET = 2;
    private static final int COLOR_SELECTORS_OFFSET = 4;

    private static final int COLOR_PALETTE_SIZE = 4;
    private static final int COLOR_SELECTOR_BITS = 2;
    private static final int COLOR_SELECTOR_MASK = 0x3;
    private static final int THIRD_COLOR = 2;
    private static final int FOURTH_COLOR = 3;
    private static final int THIRDS = 3;
    private static final int HALVES = 2;

    private static final int RGB565_RED_SHIFT = 11;
    private static final int RGB565_GREEN_SHIFT = 5;
    private static final int FIVE_BIT_MASK = 0x1F;
    private static final int SIX_BIT_MASK = 0x3F;
    private static final int FIVE_BIT_WIDEN_SHIFT = 3;
    private static final int FIVE_BIT_REPLICATE_SHIFT = 2;
    private static final int SIX_BIT_WIDEN_SHIFT = 2;
    private static final int SIX_BIT_REPLICATE_SHIFT = 4;

    private static final int EXPLICIT_ALPHA_BITS = 4;
    private static final int EXPLICIT_ALPHA_MASK = 0xF;
    /**
     * Widens a four-bit alpha to eight bits: {@code 0xF} becomes {@code 0xFF}.
     */
    private static final int EXPLICIT_ALPHA_SCALE = 0x11;

    private static final int VALUE_PALETTE_SIZE = 8;
    private static final int VALUE_SELECTORS_SHIFT = 16;
    private static final int VALUE_SELECTOR_BITS = 3;
    private static final int VALUE_SELECTOR_MASK = 0x7;
    /**
     * The divisor of the six values between the end values of a block whose first end value is greater.
     */
    private static final int EIGHT_VALUE_STEPS = 7;
    /**
     * The divisor of the four values between the end values of a block whose first end value is not greater.
     */
    private static final int SIX_VALUE_STEPS = 5;
    private static final int ZERO_VALUE_INDEX = 6;
    private static final int FULL_VALUE_INDEX = 7;

    private static final int ALPHA_SHIFT = 24;
    private static final int RED_SHIFT = 16;
    private static final int GREEN_SHIFT = 8;
    private static final int CHANNEL_MASK = 0xFF;
    private static final int RGB_MASK = 0xFFFFFF;
    private static final int OPAQUE = 0xFF000000;
    private static final int GREEN_AND_ALPHA_MASK = 0xFF00FF00;
    private static final int GREEN_OFFSET = 1;

    /**
     * The number of {@link TexelFormat#BC7} modes; a block whose first byte is {@code 0} has none.
     */
    private static final int MODES = 8;
    private static final int MODE_CHANNELS = 4;
    private static final int MODE_COLOR_CHANNELS = 3;
    private static final int MODE_ALPHA_CHANNEL = 3;
    private static final int MODE_ENDPOINTS = 2;
    private static final int MODE_MAXIMUM_SUBSETS = 3;
    private static final int TWO_SUBSETS = 2;
    /**
     * The total weight of the interpolation between two end values, and its rounding and shift.
     */
    private static final int WEIGHT_TOTAL = 64;
    private static final int WEIGHT_ROUNDING = 32;
    private static final int WEIGHT_SHIFT = 6;
    private static final int TWO_BIT_INDEX = 2;
    private static final int THREE_BIT_INDEX = 3;
    private static final int ALPHA_TO_RED = 1;
    private static final int ALPHA_TO_GREEN = 2;
    private static final int ALPHA_TO_BLUE = 3;

    /**
     * The properties of the eight {@link TexelFormat#BC7} modes, indexed by mode: subsets, partition bits, rotation bits, index selection bits,
     * colour bits per channel, alpha bits, a p-bit per end point, a p-bit shared by the end points of a subset, and the bits of the first and
     * second index.
     */
    private static final int @NotNull [] MODE_SUBSETS = {3, 2, 3, 2, 1, 1, 1, 2};
    private static final int @NotNull [] MODE_PARTITION_BITS = {4, 6, 6, 6, 0, 0, 0, 6};
    private static final int @NotNull [] MODE_ROTATION_BITS = {0, 0, 0, 0, 2, 2, 0, 0};
    private static final int @NotNull [] MODE_INDEX_SELECTION_BITS = {0, 0, 0, 0, 1, 0, 0, 0};
    private static final int @NotNull [] MODE_COLOR_BITS = {4, 6, 5, 7, 5, 7, 7, 5};
    private static final int @NotNull [] MODE_ALPHA_BITS = {0, 0, 0, 0, 6, 8, 7, 5};
    private static final boolean @NotNull [] MODE_ENDPOINT_P_BITS = {true, false, false, true, false, false, true, true};
    private static final boolean @NotNull [] MODE_SHARED_P_BITS = {false, true, false, false, false, false, false, false};
    private static final int @NotNull [] MODE_INDEX_BITS = {3, 3, 2, 2, 2, 2, 4, 2};
    private static final int @NotNull [] MODE_SECONDARY_INDEX_BITS = {0, 0, 0, 0, 3, 2, 0, 0};

    private static final int @NotNull [] TWO_BIT_WEIGHTS = {0, 21, 43, 64};
    private static final int @NotNull [] THREE_BIT_WEIGHTS = {0, 9, 18, 27, 37, 46, 55, 64};
    private static final int @NotNull [] FOUR_BIT_WEIGHTS = {0, 4, 9, 13, 17, 21, 26, 30, 34, 38, 43, 47, 51, 55, 60, 64};

    /**
     * The subset of each texel, row-major, of the 64 partitions of two subsets.
     */
    private static final @NotNull String @NotNull [] TWO_SUBSET_PARTITIONS = {
            "0011001100110011", "0001000100010001", "0111011101110111", "0001001100110111",
            "0000000100010011", "0011011101111111", "0001001101111111", "0000000100110111",
            "0000000000010011", "0011011111111111", "0000000101111111", "0000000000010111",
            "0001011111111111", "0000000011111111", "0000111111111111", "0000000000001111",
            "0000100011101111", "0111000100000000", "0000000010001110", "0111001100010000",
            "0011000100000000", "0000100011001110", "0000000010001100", "0111001100110001",
            "0011000100010000", "0000100010001100", "0110011001100110", "0011011001101100",
            "0001011111101000", "0000111111110000", "0111000110001110", "0011100110011100",
            "0101010101010101", "0000111100001111", "0101101001011010", "0011001111001100",
            "0011110000111100", "0101010110101010", "0110100101101001", "0101101010100101",
            "0111001111001110", "0001001111001000", "0011001001001100", "0011101111011100",
            "0110100110010110", "0011110011000011", "0110011010011001", "0000011001100000",
            "0100111001000000", "0010011100100000", "0000001001110010", "0000010011100100",
            "0110110010010011", "0011011011001001", "0110001110011100", "0011100111000110",
            "0110110011001001", "0110001100111001", "0111111010000001", "0001100011100111",
            "0000111100110011", "0011001111110000", "0010001011101110", "0100010001110111"
    };
    /**
     * The subset of each texel, row-major, of the 64 partitions of three subsets.
     */
    private static final @NotNull String @NotNull [] THREE_SUBSET_PARTITIONS = {
            "0011001102212222", "0001001122112221", "0000200122112211", "0222002200110111",
            "0000000011221122", "0011001100220022", "0022002211111111", "0011001122112211",
            "0000000011112222", "0000111111112222", "0000111122222222", "0012001200120012",
            "0112011201120112", "0122012201220122", "0011011211221222", "0011200122002220",
            "0001001101121122", "0111001120012200", "0000112211221122", "0022002200221111",
            "0111011102220222", "0001000122212221", "0000001101220122", "0000110022102210",
            "0122012200110000", "0012001211222222", "0110122112210110", "0000011012211221",
            "0022110211020022", "0110011020022222", "0011012201220011", "0000200022112221",
            "0000000211221222", "0222002200120011", "0011001200220222", "0120012001200120",
            "0000111122220000", "0120120120120120", "0120201212010120", "0011220011220011",
            "0011112222000011", "0101010122222222", "0000000021212121", "0022112200221122",
            "0022001100220011", "0220122102201221", "0101222222220101", "0000212121212121",
            "0101010101012222", "0222011102220111", "0002111200021112", "0000211221122112",
            "0222011101110222", "0002111211120002", "0110011001102222", "0000000021122112",
            "0110011022222222", "0022001100110022", "0022112211220022", "0000000000002112",
            "0002000100020001", "0222122202221222", "0101222222222222", "0111201122012220"
    };
    /**
     * The anchor texel of the second subset of each partition of two subsets.
     */
    private static final int @NotNull [] TWO_SUBSET_ANCHORS = {
            15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15,
            15, 2, 8, 2, 2, 8, 8, 15, 2, 8, 2, 2, 8, 8, 2, 2,
            15, 15, 6, 8, 2, 8, 15, 15, 2, 8, 2, 2, 2, 15, 15, 6,
            6, 2, 6, 8, 15, 15, 2, 2, 15, 15, 15, 15, 15, 2, 2, 15
    };
    /**
     * The anchor texel of the second subset of each partition of three subsets.
     */
    private static final int @NotNull [] THREE_SUBSET_SECOND_ANCHORS = {
            3, 3, 15, 15, 8, 3, 15, 15, 8, 8, 6, 6, 6, 5, 3, 3,
            3, 3, 8, 15, 3, 3, 6, 10, 5, 8, 8, 6, 8, 5, 15, 15,
            8, 15, 3, 5, 6, 10, 8, 15, 15, 3, 15, 5, 15, 15, 15, 15,
            3, 15, 5, 5, 5, 8, 5, 10, 5, 10, 8, 13, 15, 12, 3, 3
    };
    /**
     * The anchor texel of the third subset of each partition of three subsets.
     */
    private static final int @NotNull [] THREE_SUBSET_THIRD_ANCHORS = {
            15, 8, 8, 3, 15, 15, 3, 8, 15, 15, 15, 15, 15, 15, 15, 8,
            15, 8, 15, 3, 15, 8, 15, 8, 3, 15, 6, 10, 15, 15, 10, 8,
            15, 3, 15, 10, 10, 8, 9, 10, 6, 15, 8, 15, 3, 6, 6, 8,
            15, 3, 15, 15, 15, 15, 15, 15, 15, 15, 15, 15, 3, 15, 15, 8
    };
    /**
     * The subset of each texel of each partition, indexed by the subset count minus one, then by {@code partition * 16 + texel}.
     */
    private static final byte @NotNull [] @NotNull [] PARTITION_SUBSETS = {
            new byte[BLOCK_TEXELS], toSubsets(TWO_SUBSET_PARTITIONS), toSubsets(THREE_SUBSET_PARTITIONS)
    };

    /**
     * Decodes the blocks of one format, one block at a time, into packed {@code 0xAARRGGBB} texels.
     */
    private static final class BlockDecoder {
        private final @NotNull TexelFormat format;

        private final int @NotNull [] colors;
        private final int @NotNull [] values;
        private final int @NotNull [] texels;

        private final int @NotNull [] endpoints;
        private final int @NotNull [] primaryIndices;
        private final int @NotNull [] secondaryIndices;

        private long lowBits;
        private long highBits;
        private int bitPosition;

        private BlockDecoder(@NotNull TexelFormat format) {
            this.format = format;

            this.colors = new int[COLOR_PALETTE_SIZE];
            this.values = new int[VALUE_PALETTE_SIZE];
            this.texels = new int[BLOCK_TEXELS];

            this.endpoints        = new int[MODE_MAXIMUM_SUBSETS * MODE_ENDPOINTS * MODE_CHANNELS];
            this.primaryIndices   = new int[BLOCK_TEXELS];
            this.secondaryIndices = new int[BLOCK_TEXELS];

            this.lowBits     = 0;
            this.highBits    = 0;
            this.bitPosition = 0;
        }

        /**
         * Decodes one block into the texels, row-major. {@link TexelFormat#BC4} and {@link TexelFormat#BC5} texels are opaque, with their red
         * and green and the other colour channels {@code 0}.
         *
         * @param blocks the blocks
         * @param block  the offset of the block
         */
        private void decode(@NotNull MemorySegment blocks, long block) {
            switch (this.format) {
                case BC1 -> this.decodeColors(blocks, block);
                case BC2 -> {
                    this.decodeColors(blocks, block + SECOND_HALF_OFFSET);

                    long alphaBits = blocks.get(LONG_LITTLE_ENDIAN, block);

                    for (int texel = 0; texel < BLOCK_TEXELS; texel++) {
                        int alpha = (int) (alphaBits >>> texel * EXPLICIT_ALPHA_BITS) & EXPLICIT_ALPHA_MASK;

                        this.texels[texel] = this.texels[texel] & RGB_MASK | alpha * EXPLICIT_ALPHA_SCALE << ALPHA_SHIFT;
                    }
                }
                case BC3 -> {
                    this.decodeColors(blocks, block + SECOND_HALF_OFFSET);
                    this.decodeValues(blocks, block, ALPHA_SHIFT);
                }
                case BC4 -> {
                    Arrays.fill(this.texels, OPAQUE);
                    this.decodeValues(blocks, block, RED_SHIFT);
                }
                case BC5 -> {
                    Arrays.fill(this.texels, OPAQUE);
                    this.decodeValues(blocks, block, RED_SHIFT);
                    this.decodeValues(blocks, block + SECOND_HALF_OFFSET, GREEN_SHIFT);
                }
                case BC7 -> this.decodeModes(blocks, block);
                default -> throw Exceptions.newIllegalArgumentException("{0} texels are not decoded.", this.format);
            }
        }

        private void decodeColors(@NotNull MemorySegment blocks, long colorBlock) {
            int firstColor = Short.toUnsignedInt(blocks.get(SHORT_LITTLE_ENDIAN, colorBlock));
            int secondColor = Short.toUnsignedInt(blocks.get(SHORT_LITTLE_ENDIAN, colorBlock + SECOND_COLOR_OFFSET));
            int colorSelectors = blocks.get(INT_LITTLE_ENDIAN, colorBlock + COLOR_SELECTORS_OFFSET);

            this.colors[0] = OPAQUE | expandRgb565(firstColor);
            this.colors[1] = OPAQUE | expandRgb565(secondColor);

            if (this.format != TexelFormat.BC1 || firstColor > secondColor) {
                this.colors[THIRD_COLOR]  = OPAQUE | mixRgb(this.colors[0], this.colors[1], 2, 1, THIRDS);
                this.colors[FOURTH_COLOR] = OPAQUE | mixRgb(this.colors[0], this.colors[1], 1, 2, THIRDS);
            } else {
                this.colors[THIRD_COLOR]  = OPAQUE | mixRgb(this.colors[0], this.colors[1], 1, 1, HALVES);
                this.colors[FOURTH_COLOR] = 0;
            }

            for (int texel = 0; texel < BLOCK_TEXELS; texel++) {
                this.texels[texel] = this.colors[colorSelectors >>> texel * COLOR_SELECTOR_BITS & COLOR_SELECTOR_MASK];
            }
        }

        /**
         * Decodes a value block into one channel of the texels.
         *
         * @param blocks     the blocks
         * @param valueBlock the offset of the value block
         * @param shift      the shift of the channel in a packed texel
         */
        private void decodeValues(@NotNull MemorySegment blocks, long valueBlock, int shift) {
            long valueBits = blocks.get(LONG_LITTLE_ENDIAN, valueBlock);

            this.values[0] = (int) valueBits & CHANNEL_MASK;
            this.values[1] = (int) (valueBits >>> Byte.SIZE) & CHANNEL_MASK;

            if (this.values[0] > this.values[1]) {
                for (int step = 1; step < EIGHT_VALUE_STEPS; step++) {
                    this.values[step + 1] = ((EIGHT_VALUE_STEPS - step) * this.values[0] + step * this.values[1]) / EIGHT_VALUE_STEPS;
                }
            } else {
                for (int step = 1; step < SIX_VALUE_STEPS; step++) {
                    this.values[step + 1] = ((SIX_VALUE_STEPS - step) * this.values[0] + step * this.values[1]) / SIX_VALUE_STEPS;
                }

                this.values[ZERO_VALUE_INDEX] = 0;
                this.values[FULL_VALUE_INDEX] = CHANNEL_MASK;
            }

            long selectors = valueBits >>> VALUE_SELECTORS_SHIFT;
            int keptChannels = ~(CHANNEL_MASK << shift);

            for (int texel = 0; texel < BLOCK_TEXELS; texel++) {
                int value = this.values[(int) (selectors >>> texel * VALUE_SELECTOR_BITS) & VALUE_SELECTOR_MASK];

                this.texels[texel] = this.texels[texel] & keptChannels | value << shift;
            }
        }

        /**
         * Decodes a {@link TexelFormat#BC7} block: reads its mode, partition, rotation, index selection, end points, p-bits and indices,
         * widens the end points to eight bits and interpolates every texel between the end points of its subset.
         *
         * @param blocks the blocks
         * @param block  the offset of the block
         */
        private void decodeModes(@NotNull MemorySegment blocks, long block) {
            this.lowBits  = blocks.get(LONG_LITTLE_ENDIAN, block);
            this.highBits = blocks.get(LONG_LITTLE_ENDIAN, block + SECOND_HALF_OFFSET);

            int mode = Integer.numberOfTrailingZeros((int) this.lowBits & CHANNEL_MASK);

            if (mode >= MODES) {
                Arrays.fill(this.texels, 0);

                return;
            }

            this.bitPosition = mode + 1;

            int subsets = MODE_SUBSETS[mode];
            int partition = this.readBits(MODE_PARTITION_BITS[mode]);
            int rotation = this.readBits(MODE_ROTATION_BITS[mode]);
            int indexSelection = this.readBits(MODE_INDEX_SELECTION_BITS[mode]);
            int colorBits = MODE_COLOR_BITS[mode];
            int alphaBits = MODE_ALPHA_BITS[mode];
            int endpointCount = subsets * MODE_ENDPOINTS;

            for (int channel = 0; channel < MODE_COLOR_CHANNELS; channel++) {
                for (int endpoint = 0; endpoint < endpointCount; endpoint++) {
                    this.endpoints[endpoint * MODE_CHANNELS + channel] = this.readBits(colorBits);
                }
            }

            for (int endpoint = 0; endpoint < endpointCount; endpoint++) {
                this.endpoints[endpoint * MODE_CHANNELS + MODE_ALPHA_CHANNEL] = alphaBits > 0 ? this.readBits(alphaBits) : CHANNEL_MASK;
            }

            if (MODE_ENDPOINT_P_BITS[mode]) {
                for (int endpoint = 0; endpoint < endpointCount; endpoint++) {
                    this.addPBit(endpoint, this.readBits(1), alphaBits);
                }
            } else if (MODE_SHARED_P_BITS[mode]) {
                for (int subset = 0; subset < subsets; subset++) {
                    int pBit = this.readBits(1);

                    this.addPBit(subset * MODE_ENDPOINTS, pBit, alphaBits);
                    this.addPBit(subset * MODE_ENDPOINTS + 1, pBit, alphaBits);
                }
            }

            int pBitCount = MODE_ENDPOINT_P_BITS[mode] || MODE_SHARED_P_BITS[mode] ? 1 : 0;

            for (int endpoint = 0; endpoint < endpointCount; endpoint++) {
                int base = endpoint * MODE_CHANNELS;

                for (int channel = 0; channel < MODE_COLOR_CHANNELS; channel++) {
                    this.endpoints[base + channel] = widen(this.endpoints[base + channel], colorBits + pBitCount);
                }

                if (alphaBits > 0) {
                    this.endpoints[base + MODE_ALPHA_CHANNEL] = widen(this.endpoints[base + MODE_ALPHA_CHANNEL], alphaBits + pBitCount);
                }
            }

            byte[] partitionSubsets = PARTITION_SUBSETS[subsets - 1];
            int partitionStart = partition * BLOCK_TEXELS;
            int indexBits = MODE_INDEX_BITS[mode];
            int secondaryIndexBits = MODE_SECONDARY_INDEX_BITS[mode];

            for (int texel = 0; texel < BLOCK_TEXELS; texel++) {
                boolean anchor = isAnchor(subsets, partition, partitionSubsets[partitionStart + texel], texel);

                this.primaryIndices[texel] = this.readBits(anchor ? indexBits - 1 : indexBits);
            }

            for (int texel = 0; texel < BLOCK_TEXELS && secondaryIndexBits > 0; texel++) {
                this.secondaryIndices[texel] = this.readBits(texel == 0 ? secondaryIndexBits - 1 : secondaryIndexBits);
            }

            boolean colorFromSecondary = indexSelection != 0;
            boolean alphaFromSecondary = secondaryIndexBits > 0 && indexSelection == 0;
            int[] colorIndices = colorFromSecondary ? this.secondaryIndices : this.primaryIndices;
            int[] alphaIndices = alphaFromSecondary ? this.secondaryIndices : this.primaryIndices;
            int[] colorWeights = getWeights(colorFromSecondary ? secondaryIndexBits : indexBits);
            int[] alphaWeights = getWeights(alphaFromSecondary ? secondaryIndexBits : indexBits);

            for (int texel = 0; texel < BLOCK_TEXELS; texel++) {
                int first = partitionSubsets[partitionStart + texel] * MODE_ENDPOINTS * MODE_CHANNELS;
                int second = first + MODE_CHANNELS;
                int colorWeight = colorWeights[colorIndices[texel]];
                int alphaWeight = alphaWeights[alphaIndices[texel]];
                int red = interpolate(this.endpoints[first], this.endpoints[second], colorWeight);
                int green = interpolate(this.endpoints[first + 1], this.endpoints[second + 1], colorWeight);
                int blue = interpolate(this.endpoints[first + 2], this.endpoints[second + 2], colorWeight);
                int alpha = interpolate(this.endpoints[first + MODE_ALPHA_CHANNEL], this.endpoints[second + MODE_ALPHA_CHANNEL], alphaWeight);

                this.texels[texel] = switch (rotation) {
                    case ALPHA_TO_RED -> red << ALPHA_SHIFT | alpha << RED_SHIFT | green << GREEN_SHIFT | blue;
                    case ALPHA_TO_GREEN -> green << ALPHA_SHIFT | red << RED_SHIFT | alpha << GREEN_SHIFT | blue;
                    case ALPHA_TO_BLUE -> blue << ALPHA_SHIFT | red << RED_SHIFT | green << GREEN_SHIFT | alpha;
                    default -> alpha << ALPHA_SHIFT | red << RED_SHIFT | green << GREEN_SHIFT | blue;
                };
            }
        }

        private void addPBit(int endpoint, int pBit, int alphaBits) {
            int base = endpoint * MODE_CHANNELS;

            for (int channel = 0; channel < MODE_COLOR_CHANNELS; channel++) {
                this.endpoints[base + channel] = this.endpoints[base + channel] << 1 | pBit;
            }

            if (alphaBits > 0) {
                this.endpoints[base + MODE_ALPHA_CHANNEL] = this.endpoints[base + MODE_ALPHA_CHANNEL] << 1 | pBit;
            }
        }

        /**
         * Reads the next bits of a {@link TexelFormat#BC7} block, lowest bit first.
         *
         * @param count the number of bits, at most eight
         * @return the bits
         */
        private int readBits(int count) {
            int position = this.bitPosition;
            long bits;

            if (position < Long.SIZE) {
                bits = this.lowBits >>> position;

                if (position + count > Long.SIZE) {
                    bits |= this.highBits << Long.SIZE - position;
                }
            } else {
                bits = this.highBits >>> position - Long.SIZE;
            }

            this.bitPosition = position + count;

            return (int) bits & (1 << count) - 1;
        }
    }

    /**
     * Returns the format a block-compressed format decodes to.
     *
     * @param format the block-compressed format
     * @return {@code R8} for {@code BC4}, {@code RG8} for {@code BC5}, {@link TexelFormat#RGBA8} for the other block formats
     * @throws IllegalArgumentException if the format is not block-compressed
     */
    public static @NotNull TexelFormat getDecodedFormat(@NotNull TexelFormat format) {
        if (!format.isCompressed()) {
            throw Exceptions.newIllegalArgumentException("{0} texels are not decoded.", format);
        }

        return switch (format) {
            case BC4 -> TexelFormat.R8;
            case BC5 -> TexelFormat.RG8;
            default -> TexelFormat.RGBA8;
        };
    }

    /**
     * Decodes a whole picture to texels of its decoded format ({@link #getDecodedFormat}).
     *
     * @param format      the block-compressed format
     * @param width       the width of the picture in texels
     * @param height      the height of the picture in texels
     * @param blocks      the blocks of the picture, {@link TexelFormat#getDataSize} bytes from its start
     * @param destination receives the decoded texels from its start, tightly packed, rows top first
     * @throws IllegalArgumentException if the format is not block-compressed, a dimension is negative or a segment is too small
     */
    public static void decode(@NotNull TexelFormat format, int width, int height, @NotNull MemorySegment blocks, @NotNull MemorySegment destination) {
        checkBlocks(format, width, height, blocks);

        TexelFormat decodedFormat = getDecodedFormat(format);
        long required = decodedFormat.getDataSize(width, height);

        if (destination.byteSize() < required) {
            throw Exceptions.newIllegalArgumentException("{0} by {1} texels need {2} bytes, not {3}.", width, height, required,
                                                         destination.byteSize());
        }

        BlockDecoder decoder = new BlockDecoder(format);
        int unitBytes = decodedFormat.getUnitBytes();
        int blocksAcross = (width + TexelFormat.BLOCK_DIMENSION - 1) / TexelFormat.BLOCK_DIMENSION;
        int blocksDown = (height + TexelFormat.BLOCK_DIMENSION - 1) / TexelFormat.BLOCK_DIMENSION;

        for (int blockRow = 0; blockRow < blocksDown; blockRow++) {
            for (int blockColumn = 0; blockColumn < blocksAcross; blockColumn++) {
                decoder.decode(blocks, ((long) blockRow * blocksAcross + blockColumn) * format.getUnitBytes());

                int top = blockRow * TexelFormat.BLOCK_DIMENSION;
                int left = blockColumn * TexelFormat.BLOCK_DIMENSION;
                int bottom = Math.min(top + TexelFormat.BLOCK_DIMENSION, height);
                int right = Math.min(left + TexelFormat.BLOCK_DIMENSION, width);

                for (int y = top; y < bottom; y++) {
                    for (int x = left; x < right; x++) {
                        int argb = decoder.texels[(y - top) * TexelFormat.BLOCK_DIMENSION + x - left];
                        long offset = ((long) y * width + x) * unitBytes;

                        switch (decodedFormat) {
                            case R8 -> destination.set(ValueLayout.JAVA_BYTE, offset, (byte) (argb >>> RED_SHIFT));
                            case RG8 -> {
                                destination.set(ValueLayout.JAVA_BYTE, offset, (byte) (argb >>> RED_SHIFT));
                                destination.set(ValueLayout.JAVA_BYTE, offset + GREEN_OFFSET, (byte) (argb >>> GREEN_SHIFT));
                            }
                            default -> {
                                int rgba = argb & GREEN_AND_ALPHA_MASK | argb >>> RED_SHIFT & CHANNEL_MASK | (argb & CHANNEL_MASK) << RED_SHIFT;

                                destination.set(INT_LITTLE_ENDIAN, offset, rgba);
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * Decodes a rectangle of a picture to packed {@code 0xAARRGGBB} pixels with straight alpha. {@link TexelFormat#BC4} and
     * {@link TexelFormat#BC5} pixels are opaque, with their red and green and the other colour channels {@code 0}.
     *
     * @param format       the block-compressed format
     * @param width        the width of the picture in texels
     * @param height       the height of the picture in texels
     * @param blocks       the blocks of the picture, {@link TexelFormat#getDataSize} bytes from its start
     * @param x            the left texel of the rectangle
     * @param y            the top texel of the rectangle
     * @param regionWidth  the width of the rectangle in texels
     * @param regionHeight the height of the rectangle in texels
     * @param destination  receives the rectangle's pixels row-major, top row first, {@code regionWidth} per row
     * @param offset       the index of the first pixel in the destination
     * @throws IllegalArgumentException  if the format is not block-compressed, a dimension is negative or the blocks are too few
     * @throws IndexOutOfBoundsException if the rectangle is not inside the picture or the destination has too little room
     */
    public static void decodeArgb(@NotNull TexelFormat format, int width, int height, @NotNull MemorySegment blocks,
                                  int x, int y, int regionWidth, int regionHeight,
                                  int @NotNull [] destination, int offset) {
        checkBlocks(format, width, height, blocks);

        if (x < 0 || y < 0 || regionWidth < 0 || regionHeight < 0 || x + regionWidth > width || y + regionHeight > height) {
            throw Exceptions.newIndexOutOfBoundsException("The rectangle {0}, {1}, {2} by {3} is outside the picture.",
                                                          x, y, regionWidth, regionHeight);
        }

        if (offset < 0 || (long) offset + (long) regionWidth * regionHeight > destination.length) {
            throw Exceptions.newIndexOutOfBoundsException("{0} pixels from {1} do not fit {2}.", (long) regionWidth * regionHeight, offset,
                                                          destination.length);
        }

        if (regionWidth == 0 || regionHeight == 0) {
            return;
        }

        BlockDecoder decoder = new BlockDecoder(format);
        int blocksAcross = (width + TexelFormat.BLOCK_DIMENSION - 1) / TexelFormat.BLOCK_DIMENSION;
        int firstRow = y / TexelFormat.BLOCK_DIMENSION;
        int lastRow = (y + regionHeight - 1) / TexelFormat.BLOCK_DIMENSION;
        int firstColumn = x / TexelFormat.BLOCK_DIMENSION;
        int lastColumn = (x + regionWidth - 1) / TexelFormat.BLOCK_DIMENSION;

        for (int blockRow = firstRow; blockRow <= lastRow; blockRow++) {
            for (int blockColumn = firstColumn; blockColumn <= lastColumn; blockColumn++) {
                decoder.decode(blocks, ((long) blockRow * blocksAcross + blockColumn) * format.getUnitBytes());

                int top = blockRow * TexelFormat.BLOCK_DIMENSION;
                int left = blockColumn * TexelFormat.BLOCK_DIMENSION;
                int bottom = Math.min(top + TexelFormat.BLOCK_DIMENSION, y + regionHeight);
                int right = Math.min(left + TexelFormat.BLOCK_DIMENSION, x + regionWidth);

                for (int texelY = Math.max(top, y); texelY < bottom; texelY++) {
                    int destinationRow = offset + (texelY - y) * regionWidth - x;
                    int texelRow = (texelY - top) * TexelFormat.BLOCK_DIMENSION - left;

                    for (int texelX = Math.max(left, x); texelX < right; texelX++) {
                        destination[destinationRow + texelX] = decoder.texels[texelRow + texelX];
                    }
                }
            }
        }
    }

    private static void checkBlocks(@NotNull TexelFormat format, int width, int height, @NotNull MemorySegment blocks) {
        if (!format.isCompressed()) {
            throw Exceptions.newIllegalArgumentException("{0} texels are not decoded.", format);
        }

        long required = format.getDataSize(width, height);

        if (blocks.byteSize() < required) {
            throw Exceptions.newIllegalArgumentException("{0} blocks of {1} by {2} texels need {3} bytes, not {4}.", format, width, height, required,
                                                         blocks.byteSize());
        }
    }

    private static byte @NotNull [] toSubsets(@NotNull String @NotNull [] partitions) {
        byte[] subsets = new byte[partitions.length * BLOCK_TEXELS];

        for (int partition = 0; partition < partitions.length; partition++) {
            for (int texel = 0; texel < BLOCK_TEXELS; texel++) {
                subsets[partition * BLOCK_TEXELS + texel] = (byte) (partitions[partition].charAt(texel) - '0');
            }
        }

        return subsets;
    }

    /**
     * Checks whether a texel is the anchor of its subset, whose first index has one bit less.
     *
     * @param subsets   the number of subsets of the block
     * @param partition the partition of the block
     * @param subset    the subset of the texel
     * @param texel     the texel
     * @return {@code true} if the texel is the anchor of its subset, {@code false} otherwise
     */
    private static boolean isAnchor(int subsets, int partition, int subset, int texel) {
        return switch (subset) {
            case 0 -> texel == 0;
            case 1 -> texel == (subsets == TWO_SUBSETS ? TWO_SUBSET_ANCHORS[partition] : THREE_SUBSET_SECOND_ANCHORS[partition]);
            default -> texel == THREE_SUBSET_THIRD_ANCHORS[partition];
        };
    }

    private static int @NotNull [] getWeights(int indexBits) {
        return switch (indexBits) {
            case TWO_BIT_INDEX -> TWO_BIT_WEIGHTS;
            case THREE_BIT_INDEX -> THREE_BIT_WEIGHTS;
            default -> FOUR_BIT_WEIGHTS;
        };
    }

    /**
     * Widens a value to eight bits by repeating its highest bits below it.
     *
     * @param value the value
     * @param bits  the bits of the value, from five to eight
     * @return the eight-bit value
     */
    private static int widen(int value, int bits) {
        return (value << Byte.SIZE - bits | value >>> 2 * bits - Byte.SIZE) & CHANNEL_MASK;
    }

    private static int interpolate(int first, int second, int weight) {
        return ((WEIGHT_TOTAL - weight) * first + weight * second + WEIGHT_ROUNDING) >>> WEIGHT_SHIFT;
    }

    private static int expandRgb565(int color) {
        int red = color >>> RGB565_RED_SHIFT & FIVE_BIT_MASK;
        int green = color >>> RGB565_GREEN_SHIFT & SIX_BIT_MASK;
        int blue = color & FIVE_BIT_MASK;

        return (red << FIVE_BIT_WIDEN_SHIFT | red >>> FIVE_BIT_REPLICATE_SHIFT) << RED_SHIFT |
               (green << SIX_BIT_WIDEN_SHIFT | green >>> SIX_BIT_REPLICATE_SHIFT) << GREEN_SHIFT |
               (blue << FIVE_BIT_WIDEN_SHIFT | blue >>> FIVE_BIT_REPLICATE_SHIFT);
    }

    private static int mixRgb(int first, int second, int firstWeight, int secondWeight, int divisor) {
        int result = 0;

        for (int shift = 0; shift <= RED_SHIFT; shift += Byte.SIZE) {
            result |= ((first >>> shift & CHANNEL_MASK) * firstWeight + (second >>> shift & CHANNEL_MASK) * secondWeight) / divisor << shift;
        }

        return result;
    }


    private TexelDecoder() {
    }
}
