package org.fogofwarlabs.sc4j.engine.client.render;

import org.fogofwarlabs.sc4j.engine.resource.texel.TexelDecoder;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.util.EnumSet;
import java.util.Set;

/**
 * Tests the texture spec's levels and the standard layout's fallback: native formats as given, block formats decoded when only the decoded
 * format is native, and the device's limits.
 */
final class StandardTextureLayoutTest {
    private static final int SIZE = 8;
    private static final int MAXIMUM_SIZE = 64;
    private static final int MAXIMUM_LAYERS = 4;
    /**
     * A BC1 block of opaque pure red: both endpoints {@code 0xF800}, every index {@code 0}.
     */
    private static final byte @NotNull [] RED_BLOCK = {0x00, (byte) 0xF8, 0x00, (byte) 0xF8, 0, 0, 0, 0};

    private static @NotNull GraphicsCapabilities createCapabilities(@NotNull Set<TexelFormat> formats) {
        return new GraphicsCapabilities("Test", MAXIMUM_SIZE, MAXIMUM_LAYERS, MAXIMUM_SIZE, MAXIMUM_SIZE, 1, 0, formats, Set.of(), false);
    }

    @Test
    void spec_should_halve_its_levels_down_to_one_texel() {
        TextureSpec spec = TextureSpec.of(SIZE, 2, TexelFormat.RGBA8).withLevels(4).withLayers(2);

        Assertions.assertEquals(4, spec.getLevelCount());
        Assertions.assertEquals(1, spec.getLevelWidth(3));
        Assertions.assertEquals(1, spec.getLevelHeight(2));
        Assertions.assertEquals(spec, TextureSpec.of(SIZE, 2, TexelFormat.RGBA8).withLayers(2).withLevels(4));
        Assertions.assertThrows(IllegalArgumentException.class, () -> spec.withLevels(5));
        Assertions.assertThrows(IllegalArgumentException.class, () -> spec.withLayers(0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> TextureSpec.of(0, 1, TexelFormat.RGBA8));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> spec.getLevelWidth(4));
    }

    @Test
    void layout_should_keep_native_formats_and_decode_others_to_their_decoded_format() {
        GraphicsCapabilities blocks = createCapabilities(EnumSet.of(TexelFormat.RGBA8, TexelFormat.BC1));
        GraphicsCapabilities plain = createCapabilities(EnumSet.of(TexelFormat.RGBA8, TexelFormat.R8));
        TextureSpec spec = TextureSpec.of(SIZE, SIZE, TexelFormat.BC1).withLevels(2);

        TextureLayout kept = StandardTextureLayout.of(spec, blocks);
        TextureLayout decoded = StandardTextureLayout.of(spec, plain);

        Assertions.assertFalse(kept.isConverted());
        Assertions.assertEquals(TexelFormat.BC1.getDataSize(SIZE / 2, SIZE / 2), kept.getStoredSize(1));
        Assertions.assertTrue(decoded.isConverted());
        Assertions.assertEquals(TexelFormat.RGBA8, decoded.getStoredFormat());
        Assertions.assertEquals(TexelFormat.BC1, decoded.getRequestedFormat());
        Assertions.assertEquals(TexelFormat.RGBA8.getDataSize(SIZE, SIZE), decoded.getStoredSize(0));
        Assertions.assertEquals(TexelFormat.R8, StandardTextureLayout.of(TextureSpec.of(SIZE, SIZE, TexelFormat.BC4), plain).getStoredFormat());
        Assertions.assertThrows(IllegalArgumentException.class, () -> StandardTextureLayout.of(TextureSpec.of(SIZE, SIZE, TexelFormat.BC5), plain));
        Assertions.assertThrows(IllegalArgumentException.class, () -> StandardTextureLayout.of(TextureSpec.of(SIZE, SIZE, TexelFormat.RG8), plain));
    }

    @Test
    void convert_should_give_the_decoded_texels_or_the_texels_themselves() {
        GraphicsCapabilities plain = createCapabilities(EnumSet.of(TexelFormat.RGBA8));
        TextureLayout decoded = StandardTextureLayout.of(TextureSpec.of(4, 4, TexelFormat.BC1), plain);
        TextureLayout kept = StandardTextureLayout.of(TextureSpec.of(4, 4, TexelFormat.RGBA8), plain);
        MemorySegment block = MemorySegment.ofArray(RED_BLOCK);
        MemorySegment texels = MemorySegment.ofArray(new byte[(int) TexelFormat.RGBA8.getDataSize(4, 4)]);

        try (Arena arena = Arena.ofConfined()) {
            MemorySegment converted = decoded.convert(0, block, arena);
            MemorySegment expected = arena.allocate(TexelFormat.RGBA8.getDataSize(4, 4));

            TexelDecoder.decode(TexelFormat.BC1, 4, 4, block, expected);

            Assertions.assertEquals(-1, converted.mismatch(expected));
            Assertions.assertEquals((byte) 0xFF, converted.get(ValueLayout.JAVA_BYTE, 0));
            Assertions.assertSame(texels, kept.convert(0, texels, arena));
        }
    }

    @Test
    void layout_should_refuse_specs_above_the_device_limits() {
        GraphicsCapabilities plain = createCapabilities(EnumSet.of(TexelFormat.RGBA8));

        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> StandardTextureLayout.of(TextureSpec.of(MAXIMUM_SIZE + 1, 1, TexelFormat.RGBA8), plain));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> StandardTextureLayout.of(TextureSpec.of(1, 1, TexelFormat.RGBA8).withLayers(MAXIMUM_LAYERS + 1), plain));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new StandardTextureLayout(TextureSpec.of(1, 1, TexelFormat.BC1), TexelFormat.R8));
    }

    @Test
    void sampling_should_keep_its_mip_filter() {
        TextureSampling sampling = TextureSampling.LINEAR.withMipFilter(MipFilter.NEAREST);

        Assertions.assertEquals(MipFilter.NONE, TextureSampling.LINEAR.getMipFilter());
        Assertions.assertEquals(MipFilter.NEAREST, sampling.getMipFilter());
        Assertions.assertNotEquals(TextureSampling.LINEAR, sampling);
        Assertions.assertEquals(TextureSampling.LINEAR, sampling.withMipFilter(MipFilter.NONE));
    }
}
