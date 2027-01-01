package org.fogofwarlabs.sc4j.engine.client.lwjgl.gl;

import org.fogofwarlabs.sc4j.engine.client.lwjgl.HiddenWindowScenario;
import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Channel;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Swizzle;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.Arrays;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Tests the OpenGL graphics device on a hidden window: shader programs, render targets, passes, texture writes and levels, block formats,
 * fences, memory, capabilities and the window target.
 */
final class GlGraphicsDeviceTest {
    private static final @NotNull String NAME = "Test";
    private static final @NotNull String VERTEX_SHADER = """
                                                         #version 330 core
                                                         layout(location = 0) in vec2 position;
                                                         void main() {
                                                             gl_Position = vec4(position, 0.0, 1.0);
                                                         }
                                                         """;
    private static final @NotNull String FRAGMENT_SHADER = """
                                                           #version 330 core
                                                           uniform vec4 color;
                                                           uniform sampler2D image;
                                                           uniform sampler2DArray layers;
                                                           uniform samplerBuffer data;
                                                           layout(location = 0) out vec4 first;
                                                           layout(location = 1) out vec4 second;
                                                           void main() {
                                                               first = color * texture(image, vec2(0.5)) + texture(layers, vec3(0.5, 0.5, 0.0)) * 0.0
                                                                       + texelFetch(data, 0) * 0.0;
                                                               second = color;
                                                           }
                                                           """;
    private static final @NotNull String BROKEN_SHADER = """
                                                         #version 330 core
                                                         void main() {
                                                             undefinedFunction();
                                                         }
                                                         """;
    private static final @NotNull ShaderSource SOURCE = new ShaderSource(ShaderLanguage.GLSL_330, VERTEX_SHADER, FRAGMENT_SHADER);
    private static final @NotNull ShaderSource BROKEN_SOURCE = new ShaderSource(ShaderLanguage.GLSL_330, VERTEX_SHADER, BROKEN_SHADER);
    /**
     * A GLSL version that no OpenGL context compiles.
     */
    private static final int UNKNOWN_GLSL_VERSION = 999;

    private static final int TARGET_SIZE = 4;
    private static final int ARGB_PIXEL = 0x80112233;
    private static final int RGBA_BYTES = 4;
    private static final int RGBA_COMPONENTS = 4;
    private static final int LAYERS = 2;
    private static final int LEVELED_SIZE = 8;
    private static final int LEVELS = 4;
    private static final float @NotNull [] TRIANGLE = {-1, -1, 3, -1, -1, 3};

    @Test
    void create_shader_program_should_give_typed_uniform_handles_once_per_name() {
        HiddenWindowScenario.run((window, device) -> {
            try (ShaderProgram program = device.createShaderProgram(NAME, SOURCE)) {
                Assertions.assertSame(program.getVector4Uniform("color"), program.getVector4Uniform("color"));
                Assertions.assertEquals(NAME, program.getName());

                program.getFloatUniform("missing").set(1);
            }
        });
    }

    @Test
    void close_should_release_once_and_refuse_later_use() {
        HiddenWindowScenario.run((window, device) -> {
            ShaderProgram program = device.createShaderProgram(NAME, SOURCE);

            program.close();
            program.close();

            Assertions.assertThrows(IllegalStateException.class, () -> program.getIntUniform("image"));
        });
    }

    @Test
    void create_shader_program_should_reject_a_stage_that_does_not_compile() {
        HiddenWindowScenario.run((window, device) -> {
            IllegalStateException exception = Assertions.assertThrows(IllegalStateException.class, () -> {
                device.createShaderProgram(NAME, BROKEN_SOURCE);
            });

            Assertions.assertTrue(exception.getMessage().startsWith(NAME));
        });
    }

    @Test
    void create_shader_program_should_reject_a_language_the_context_does_not_compile() {
        HiddenWindowScenario.run((window, device) -> {
            ShaderSource source = new ShaderSource(ShaderLanguage.of(ShaderLanguage.GLSL, UNKNOWN_GLSL_VERSION), VERTEX_SHADER, FRAGMENT_SHADER);

            Assertions.assertThrows(IllegalArgumentException.class, () -> device.createShaderProgram(NAME, source));
        });
    }

    @Test
    void render_target_should_draw_into_its_set_color_targets_in_index_order() {
        HiddenWindowScenario.run((window, device) -> {
            try (Texture first = device.createTexture(TARGET_SIZE, TARGET_SIZE, TexelFormat.RGBA8, TextureSampling.NEAREST);
                 Texture second = device.createTexture(TARGET_SIZE, TARGET_SIZE, TexelFormat.RGBA8, TextureSampling.NEAREST);
                 Texture third = device.createTexture(TARGET_SIZE, TARGET_SIZE, TexelFormat.R8, TextureSampling.NEAREST);
                 Texture other = device.createTexture(TARGET_SIZE + 1, TARGET_SIZE, TexelFormat.RGBA8, TextureSampling.NEAREST);
                 RenderTarget target = device.createRenderTarget();
                 RenderTarget otherTarget = device.createRenderTarget()) {
                target.setColorTarget(0, first);
                target.setColorTarget(2, third);

                Assertions.assertThrows(IllegalArgumentException.class, () -> target.setColorTarget(1, other), "one size per target");
                Assertions.assertEquals(TARGET_SIZE, target.getWidth());

                RenderPass pass = device.beginPass(target);

                Assertions.assertEquals(GL_FRAMEBUFFER_COMPLETE, glCheckFramebufferStatus(GL_FRAMEBUFFER));
                Assertions.assertEquals(GL_COLOR_ATTACHMENT0, glGetInteger(GL_DRAW_BUFFER0));
                Assertions.assertEquals(GL_NONE, glGetInteger(GL_DRAW_BUFFER1));
                Assertions.assertEquals(GL_COLOR_ATTACHMENT0 + 2, glGetInteger(GL_DRAW_BUFFER2));

                target.setColorTarget(1, second);

                Assertions.assertEquals(GL_COLOR_ATTACHMENT0 + 1, glGetInteger(GL_DRAW_BUFFER1), "a change while the pass draws applies at once");

                otherTarget.setColorTarget(0, other);

                Assertions.assertEquals(GL_COLOR_ATTACHMENT0 + 2, glGetInteger(GL_DRAW_BUFFER2), "the pass's target stays bound");

                pass.clear(1, 0, 0, 0, 1);
                pass.end();

                Assertions.assertEquals(GL_NO_ERROR, glGetError());
            }
        });
    }

    @Test
    void pass_should_clear_draw_and_copy_with_its_state() {
        HiddenWindowScenario.run((window, device) -> {
            ByteBuffer pixels = ByteBuffer.allocateDirect(TARGET_SIZE * TARGET_SIZE * RGBA_BYTES);

            try (Texture first = device.createTexture(TARGET_SIZE, TARGET_SIZE, TexelFormat.RGBA8, TextureSampling.NEAREST);
                 Texture second = device.createTexture(TARGET_SIZE, TARGET_SIZE, TexelFormat.RGBA8, TextureSampling.NEAREST);
                 Texture copy = device.createTexture(TARGET_SIZE, TARGET_SIZE, TexelFormat.RGBA8, TextureSampling.LINEAR);
                 TextureArray layers = device.createTextureArray(TARGET_SIZE, TARGET_SIZE, LAYERS, TexelFormat.RGBA8, TextureSampling.LINEAR);
                 TextureBuffer data = device.createTextureBuffer(TexelFormat.RGBA32F);
                 RenderTarget target = device.createRenderTarget();
                 ShaderProgram program = device.createShaderProgram(NAME, SOURCE);
                 VertexBuffer vertices = device.createVertexBuffer(VertexLayout.of(2), VertexBufferUsage.STREAM)) {
                layers.writeLayer(1, ByteBuffer.allocate((int) TexelFormat.RGBA8.getDataSize(TARGET_SIZE, TARGET_SIZE)));
                data.write(ByteBuffer.allocate(RGBA_COMPONENTS * Float.BYTES));
                vertices.replace(FloatBuffer.wrap(TRIANGLE));

                program.getVector4Uniform("color").set(1, 1, 1, 1);
                program.getIntUniform("image").set(0);
                program.getIntUniform("layers").set(1);
                program.getIntUniform("data").set(2);

                target.setColorTarget(0, first);
                target.setColorTarget(1, second);

                RenderPass pass = device.beginPass(target);

                pass.clear(0, 0, 0, 0, 1);
                pass.setScissor(0, 0, TARGET_SIZE / 2, TARGET_SIZE / 2);
                pass.setBlendMode(BlendMode.ALPHA);
                pass.setColorMask(1, ColorMask.RED | ColorMask.ALPHA);
                pass.setProgram(program);
                pass.setTexture(0, copy);
                pass.setTexture(1, layers);
                pass.setTexture(2, data);
                pass.draw(vertices, 0, vertices.getCapacity());

                Assertions.assertThrows(IndexOutOfBoundsException.class, () -> pass.draw(vertices, 1, vertices.getCapacity()));

                pass.clearScissor();
                pass.copyToTexture(0, 0, 0, copy, 0, 0, TARGET_SIZE, TARGET_SIZE);
                pass.end();
                target.readPixels(1, 0, 0, TARGET_SIZE, TARGET_SIZE, pixels);

                Assertions.assertEquals(GL_NO_ERROR, glGetError());
                Assertions.assertEquals(1, data.getTexelCount());
                Assertions.assertThrows(IllegalStateException.class, pass::end, "an ended pass");
            }
        });
    }

    @Test
    void read_pixels_should_refuse_a_rectangle_outside_the_target_and_a_small_receiver() {
        HiddenWindowScenario.run((window, device) -> {
            RenderTarget target = device.getWindowTarget();
            ByteBuffer pixels = ByteBuffer.allocate(RGBA_BYTES);

            Assertions.assertThrows(IndexOutOfBoundsException.class, () -> target.readPixels(0, 1, 0, Integer.MAX_VALUE, 1, pixels));
            Assertions.assertThrows(IndexOutOfBoundsException.class, () -> target.readPixels(0, 0, 1, 1, Integer.MAX_VALUE, pixels));
            Assertions.assertThrows(IllegalArgumentException.class, () -> target.readPixels(0, 0, 0, 2, 1, pixels));
        });
    }

    @Test
    void texture_should_take_writes_inside_it_and_refuse_others() {
        HiddenWindowScenario.run((window, device) -> {
            try (Texture texture = device.createTexture(TARGET_SIZE, TARGET_SIZE, TexelFormat.RGBA8, TextureSampling.PICTURE)) {
                texture.write(1, 1, 2, 2, ByteBuffer.allocate((int) TexelFormat.RGBA8.getDataSize(2, 2)));
                texture.writeArgbRows(1, 2, new int[TARGET_SIZE * TARGET_SIZE]);
                texture.setSampling(TextureSampling.LINEAR);

                Assertions.assertEquals(TextureSampling.LINEAR, texture.getSampling());
                Assertions.assertThrows(IndexOutOfBoundsException.class, () -> texture.write(TARGET_SIZE, 0, 1, 1, ByteBuffer.allocate(RGBA_BYTES)));
                Assertions.assertThrows(IllegalArgumentException.class, () -> texture.write(0, 0, 2, 2, ByteBuffer.allocate(RGBA_BYTES)));
                Assertions.assertEquals(GL_NO_ERROR, glGetError());
            }
        });
    }

    @Test
    void write_argb_rows_should_store_the_channels_of_packed_argb_pixels() {
        HiddenWindowScenario.run((window, device) -> {
            try (Texture texture = device.createTexture(TARGET_SIZE, TARGET_SIZE, TexelFormat.RGBA8, TextureSampling.NEAREST);
                 RenderTarget target = device.createRenderTarget()) {
                int[] argb = new int[TARGET_SIZE * TARGET_SIZE];
                ByteBuffer pixels = ByteBuffer.allocate(TARGET_SIZE * TARGET_SIZE * RGBA_BYTES);

                Arrays.fill(argb, ARGB_PIXEL);
                texture.writeArgbRows(1, 2, argb);
                target.setColorTarget(0, texture);
                target.readPixels(0, 0, 1, 1, 1, pixels);

                Assertions.assertArrayEquals(new byte[]{0x11, 0x22, 0x33, (byte) 0x80}, Arrays.copyOf(pixels.array(), RGBA_BYTES));
                Assertions.assertEquals(GL_NO_ERROR, glGetError());
            }
        });
    }

    @Test
    void texture_levels_should_take_writes_of_their_own_sizes() {
        HiddenWindowScenario.run((window, device) -> {
            Swizzle swizzle = Swizzle.of(Channel.ONE, Channel.ONE, Channel.ONE, Channel.RED);
            TextureSpec spec = TextureSpec.of(LEVELED_SIZE, LEVELED_SIZE, TexelFormat.R8).withLevels(LEVELS).withSwizzle(swizzle);
            TextureSampling sampling = TextureSampling.LINEAR.withMipFilter(MipFilter.LINEAR);

            try (Texture texture = device.createTexture(device.createLayout(spec), sampling);
                 TextureArray array = device.createTextureArray(device.createLayout(spec.withLayers(LAYERS)), sampling)) {
                for (int level = 0; level < LEVELS; level++) {
                    int size = spec.getLevelWidth(level);
                    MemorySegment texels = MemorySegment.ofArray(new byte[size * size]);

                    texture.writeLevel(level, 0, 0, size, size, texels);
                    array.writeLayerLevel(1, level, texels);
                }

                Assertions.assertEquals(sampling, texture.getSampling());
                MemorySegment row = MemorySegment.ofArray(new byte[LEVELED_SIZE]);

                Assertions.assertThrows(IndexOutOfBoundsException.class, () -> texture.writeLevel(LEVELS, 0, 0, 1, 1, row));
                Assertions.assertThrows(IndexOutOfBoundsException.class, () -> texture.writeLevel(1, 0, 0, LEVELED_SIZE, 1, row));
                Assertions.assertThrows(IllegalArgumentException.class, () -> array.writeLayerLevel(0, 0, MemorySegment.ofArray(new byte[1])));
                Assertions.assertEquals(GL_NO_ERROR, glGetError());
            }
        });
    }

    @Test
    void block_textures_should_store_native_formats_as_given_and_others_decoded() {
        HiddenWindowScenario.run((window, device) -> {
            GraphicsCapabilities capabilities = device.getCapabilities();

            for (TexelFormat format : new TexelFormat[]{TexelFormat.BC1, TexelFormat.BC3, TexelFormat.BC4, TexelFormat.BC5, TexelFormat.BC7}) {
                TextureLayout layout = device.createLayout(TextureSpec.of(LEVELED_SIZE, LEVELED_SIZE, format).withLevels(2));

                try (Texture texture = device.createTexture(layout, TextureSampling.NEAREST)) {
                    ByteBuffer blocks = ByteBuffer.allocate((int) format.getDataSize(LEVELED_SIZE / 2, LEVELED_SIZE / 2));

                    Assertions.assertEquals(capabilities.isNative(format), !layout.isConverted(), format.name());
                    Assertions.assertEquals(format, texture.getFormat());

                    texture.write(0, 0, LEVELED_SIZE / 2, LEVELED_SIZE / 2, blocks);
                    try (Arena arena = Arena.ofConfined()) {
                        texture.writeLevel(1, 0, 0, LEVELED_SIZE / 2, LEVELED_SIZE / 2, layout.convert(1, MemorySegment.ofBuffer(blocks), arena));
                    }
                }
            }

            Assertions.assertTrue(capabilities.isNative(TexelFormat.BC4));
            Assertions.assertTrue(capabilities.isNative(TexelFormat.BC5));
            Assertions.assertEquals(GL_NO_ERROR, glGetError());
        });
    }

    @Test
    void fence_and_memory_should_follow_the_commands_and_resources() {
        HiddenWindowScenario.run((window, device) -> {
            GraphicsMemory before = device.getMemory();

            try (Texture texture = device.createTexture(TARGET_SIZE, TARGET_SIZE, TexelFormat.RGBA8, TextureSampling.NEAREST);
                 TextureBuffer data = device.createTextureBuffer(TexelFormat.RGBA32F)) {
                data.write(ByteBuffer.allocate(RGBA_COMPONENTS * Float.BYTES));

                Assertions.assertEquals(before.getTextureBytes() + texture.getLayout().getStoredSize(0), device.getMemory().getTextureBytes());
                Assertions.assertEquals(before.getBufferBytes() + RGBA_COMPONENTS * Float.BYTES, device.getMemory().getBufferBytes());
            }

            GpuFence fence = device.insertFence();

            glFinish();

            Assertions.assertTrue(fence.isSignaled());
            Assertions.assertEquals(before.getTextureBytes(), device.getMemory().getTextureBytes());
            Assertions.assertEquals(before.getBufferBytes(), device.getMemory().getBufferBytes());

            fence.close();

            Assertions.assertThrows(IllegalStateException.class, fence::isSignaled);
        });
    }

    @Test
    void shared_context_device_should_count_its_data_in_the_window_device_memory() {
        HiddenWindowScenario.run((window, device) -> {
            GlGraphicsDevice shared = new GlGraphicsDevice(device);
            GraphicsMemory before = device.getMemory();

            try (Texture texture = shared.createTexture(TARGET_SIZE, TARGET_SIZE, TexelFormat.RGBA8, TextureSampling.NEAREST)) {
                Assertions.assertEquals(before.getTextureBytes() + texture.getLayout().getStoredSize(), device.getMemory().getTextureBytes());
                Assertions.assertEquals(device.getMemory().getTextureBytes(), shared.getMemory().getTextureBytes());
            }

            Assertions.assertEquals(before.getTextureBytes(), device.getMemory().getTextureBytes());
        });
    }

    @Test
    void native_formats_should_follow_the_compression_extensions() {
        Assertions.assertFalse(GlFormatUtils.findNativeFormats(false, false).contains(TexelFormat.BC1));
        Assertions.assertTrue(GlFormatUtils.findNativeFormats(false, false).contains(TexelFormat.BC5));
        Assertions.assertTrue(GlFormatUtils.findNativeFormats(true, false).contains(TexelFormat.BC3));
        Assertions.assertFalse(GlFormatUtils.findNativeFormats(true, false).contains(TexelFormat.BC7));
        Assertions.assertTrue(GlFormatUtils.findNativeFormats(false, true).contains(TexelFormat.BC7));
    }

    @Test
    void capabilities_and_window_target_should_describe_the_context() {
        HiddenWindowScenario.run((window, device) -> {
            GraphicsCapabilities capabilities = device.getCapabilities();
            RenderTarget windowTarget = device.getWindowTarget();
            ByteBuffer pixels = ByteBuffer.allocate(HiddenWindowScenario.SIZE * HiddenWindowScenario.SIZE * RGBA_BYTES);

            windowTarget.readPixels(0, 0, 0, HiddenWindowScenario.SIZE, HiddenWindowScenario.SIZE, pixels);

            Assertions.assertTrue(capabilities.getMaximumTextureSize() > 0);
            Assertions.assertTrue(capabilities.getMaximumColorTargets() > 1);
            Assertions.assertTrue(capabilities.isNative(TexelFormat.RGBA8));
            Assertions.assertTrue(capabilities.getShaderLanguages().contains(ShaderLanguage.GLSL_330));
            Assertions.assertTrue(windowTarget.isWindow());
            Assertions.assertEquals(window.getFramebufferWidth(), windowTarget.getWidth());
            Assertions.assertThrows(UnsupportedOperationException.class, () -> windowTarget.setColorTarget(0, null));
        });
    }
}
