package org.fogofwarlabs.sc4j.engine.client.render.image;

import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Channel;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Swizzle;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.lang.foreign.MemorySegment;
import java.nio.ByteBuffer;
import java.util.Map;

/**
 * Tests that the software device creates shader programs only of the languages its capabilities list, stores block formats decoded, takes
 * writes of every level, applies the swizzle when drawing, signals its fences at once and counts its memory.
 */
final class ImageGraphicsDeviceTest {
    private static final int SIZE = 1;
    private static final @NotNull String NAME = "Test";
    private static final @NotNull String SOURCE_TEXT = "void main() {}";
    /**
     * A GLSL version the software device does not list.
     */
    private static final int UNLISTED_GLSL_VERSION = 450;

    private static final int BLOCK_SIZE = 4;
    private static final int LEVELS = 3;
    /**
     * A BC4 block of one red value {@code 0x40}: both endpoints {@code 0x40}, every index {@code 0}.
     */
    private static final byte @NotNull [] RED_BLOCK = {0x40, 0x40, 0, 0, 0, 0, 0, 0};

    @Test
    void create_shader_program_should_take_only_the_listed_languages() {
        ImageGraphicsDevice device = new ImageGraphicsDevice(SIZE, SIZE);
        ShaderSource listed = new ShaderSource(ShaderLanguage.GLSL_330, SOURCE_TEXT, SOURCE_TEXT);
        ShaderSource unlisted = new ShaderSource(ShaderLanguage.of(ShaderLanguage.GLSL, UNLISTED_GLSL_VERSION), SOURCE_TEXT, SOURCE_TEXT);

        try (ShaderProgram program = device.createShaderProgram(NAME, listed)) {
            Assertions.assertEquals(NAME, program.getName());
        }

        Assertions.assertTrue(device.getCapabilities().getShaderLanguages().contains(ShaderLanguage.GLSL_330));
        Assertions.assertThrows(IllegalArgumentException.class, () -> device.createShaderProgram(NAME, unlisted));
    }

    @Test
    void create_layout_should_store_block_formats_decoded_and_refuse_float_texels() {
        ImageGraphicsDevice device = new ImageGraphicsDevice(SIZE, SIZE);
        Map<TexelFormat, TexelFormat> stored = Map.of(TexelFormat.RGBA8, TexelFormat.RGBA8, TexelFormat.R8, TexelFormat.R8,
                                                      TexelFormat.RG8, TexelFormat.RG8, TexelFormat.BC1, TexelFormat.RGBA8,
                                                      TexelFormat.BC2, TexelFormat.RGBA8, TexelFormat.BC3, TexelFormat.RGBA8,
                                                      TexelFormat.BC4, TexelFormat.R8, TexelFormat.BC5, TexelFormat.RG8,
                                                      TexelFormat.BC7, TexelFormat.RGBA8);

        for (Map.Entry<TexelFormat, TexelFormat> entry : stored.entrySet()) {
            try (ImageTexture texture = device.createTexture(SIZE, SIZE, entry.getKey(), TextureSampling.NEAREST)) {
                Assertions.assertEquals(entry.getKey(), texture.getFormat());
                Assertions.assertEquals(entry.getValue(), texture.getLayout().getStoredFormat(), entry.getKey().name());
            }
        }

        Assertions.assertFalse(device.getCapabilities().canRunShaders());
        Assertions.assertThrows(IllegalArgumentException.class, () -> device.createTexture(SIZE, SIZE, TexelFormat.RGBA32F, TextureSampling.NEAREST));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> device.createTexture(new StandardTextureLayout(TextureSpec.of(SIZE, SIZE, TexelFormat.BC1), TexelFormat.BC1),
                                                           TextureSampling.NEAREST));
    }

    @Test
    void block_texels_should_be_written_decoded_and_drawn_through_the_swizzle() {
        ImageGraphicsDevice device = new ImageGraphicsDevice(SIZE, SIZE);
        Swizzle swizzle = Swizzle.of(Channel.ONE, Channel.ONE, Channel.ONE, Channel.RED);
        TextureLayout layout = device.createLayout(TextureSpec.of(BLOCK_SIZE, BLOCK_SIZE, TexelFormat.BC4).withSwizzle(swizzle));

        try (ImageTexture plain = device.createTexture(BLOCK_SIZE, BLOCK_SIZE, TexelFormat.BC4, TextureSampling.NEAREST);
             ImageTexture swizzled = device.createTexture(layout, TextureSampling.NEAREST)) {
            plain.write(0, 0, BLOCK_SIZE, BLOCK_SIZE, ByteBuffer.wrap(RED_BLOCK));
            swizzled.write(0, 0, BLOCK_SIZE, BLOCK_SIZE, ByteBuffer.wrap(RED_BLOCK));

            Assertions.assertTrue(layout.isConverted());
            Assertions.assertEquals(0xFF404040, plain.getImage(-1).getRGB(0, 0));
            Assertions.assertEquals(0x40FFFFFF, swizzled.getImage(-1).getRGB(BLOCK_SIZE - 1, BLOCK_SIZE - 1));
            Assertions.assertThrows(IllegalArgumentException.class, () -> plain.write(0, 0, BLOCK_SIZE, BLOCK_SIZE, ByteBuffer.allocate(1)));
        }
    }

    @Test
    void write_level_should_take_every_level_of_its_size_and_refuse_others() {
        ImageGraphicsDevice device = new ImageGraphicsDevice(SIZE, SIZE);
        TextureSpec spec = TextureSpec.of(BLOCK_SIZE, BLOCK_SIZE, TexelFormat.RGBA8).withLevels(LEVELS);

        try (ImageTexture texture = device.createTexture(device.createLayout(spec), TextureSampling.NEAREST.withMipFilter(MipFilter.LINEAR));
             TextureArray array = device.createTextureArray(BLOCK_SIZE, BLOCK_SIZE, 2, TexelFormat.BC3, TextureSampling.NEAREST)) {
            for (int level = 0; level < LEVELS; level++) {
                int size = spec.getLevelWidth(level);

                texture.writeLevel(level, 0, 0, size, size, MemorySegment.ofArray(new byte[(int) TexelFormat.RGBA8.getDataSize(size, size)]));
            }

            array.writeLayer(1, ByteBuffer.allocate((int) TexelFormat.BC3.getDataSize(BLOCK_SIZE, BLOCK_SIZE)));

            Assertions.assertEquals(MipFilter.LINEAR, texture.getSampling().getMipFilter());
            Assertions.assertEquals(TexelFormat.RGBA8, array.getLayout().getStoredFormat());
            Assertions.assertThrows(IndexOutOfBoundsException.class, () -> texture.writeLevel(LEVELS, 0, 0, 1, 1, MemorySegment.ofArray(new byte[1])));
            Assertions.assertThrows(IndexOutOfBoundsException.class,
                                    () -> texture.writeLevel(1, 0, 0, BLOCK_SIZE, 1, MemorySegment.ofArray(new byte[BLOCK_SIZE * 4])));
            Assertions.assertThrows(IllegalArgumentException.class, () -> texture.writeLevel(0, 0, 0, 1, 1, MemorySegment.ofArray(new byte[1])));
            Assertions.assertThrows(IndexOutOfBoundsException.class, () -> array.writeLayer(2, ByteBuffer.allocate(BLOCK_SIZE * BLOCK_SIZE)));
        }
    }

    @Test
    void fence_should_be_signaled_and_memory_should_count_the_open_resources() {
        ImageGraphicsDevice device = new ImageGraphicsDevice(SIZE, SIZE);
        TextureSpec spec = TextureSpec.of(BLOCK_SIZE, BLOCK_SIZE, TexelFormat.RGBA8).withLevels(LEVELS);

        try (ImageTexture texture = device.createTexture(device.createLayout(spec), TextureSampling.NEAREST);
             TextureArray array = device.createTextureArray(BLOCK_SIZE, BLOCK_SIZE, 2, TexelFormat.R8, TextureSampling.NEAREST);
             TextureBuffer buffer = device.createTextureBuffer(TexelFormat.RGBA32F);
             GpuFence fence = device.insertFence()) {
            buffer.write(ByteBuffer.allocate(Float.BYTES * 4));

            Assertions.assertTrue(fence.isSignaled());
            Assertions.assertEquals((BLOCK_SIZE * BLOCK_SIZE + 2 * 2 + 1) * 4, device.getMemory().getTextureBytes());
            Assertions.assertEquals(BLOCK_SIZE * BLOCK_SIZE * 2, device.getMemory().getArrayBytes());
            Assertions.assertEquals(Float.BYTES * 4, device.getMemory().getBufferBytes());
            Assertions.assertNotNull(texture.getLayout());
            Assertions.assertNotNull(array.getLayout());
        }

        Assertions.assertEquals(0, device.getMemory().getTextureBytes());
        Assertions.assertEquals(0, device.getMemory().getArrayBytes());
        Assertions.assertEquals(0, device.getMemory().getBufferBytes());
    }
}
