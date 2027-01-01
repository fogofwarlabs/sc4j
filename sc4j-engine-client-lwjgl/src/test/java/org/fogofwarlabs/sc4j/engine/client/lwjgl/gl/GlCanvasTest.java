package org.fogofwarlabs.sc4j.engine.client.lwjgl.gl;

import org.fogofwarlabs.sc4j.base.work.WorkService;
import org.fogofwarlabs.sc4j.base.work.WorkSettings;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.HiddenWindowScenario;
import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.fogofwarlabs.sc4j.engine.client.render.material.*;
import org.fogofwarlabs.sc4j.engine.client.render.residency.MissAction;
import org.fogofwarlabs.sc4j.engine.client.render.residency.Residency;
import org.fogofwarlabs.sc4j.engine.client.render.residency.ResidencyPolicies;
import org.fogofwarlabs.sc4j.engine.client.render.residency.ResidencyPool;
import org.fogofwarlabs.sc4j.engine.client.render.sprite.PaletteTexture;
import org.fogofwarlabs.sc4j.engine.client.render.sprite.SpriteDraw;
import org.fogofwarlabs.sc4j.engine.client.render.upload.SheetTextures;
import org.fogofwarlabs.sc4j.engine.client.render.upload.UploadService;
import org.fogofwarlabs.sc4j.engine.client.render.upload.UploadSettings;
import org.fogofwarlabs.sc4j.engine.client.text.GlyphAtlas;
import org.fogofwarlabs.sc4j.engine.resource.graphics.*;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.lwjgl.opengl.GL11C.*;

/**
 * Tests the OpenGL canvas on a hidden window: target sizes, uploaded textures, render targets, drawing clips, distance field glyphs, texture array
 * layers, sprite materials and saved drawing states.
 */
final class GlCanvasTest {
    private static final int RED_ARGB = 0xFFFF0000;
    private static final int BLUE_ARGB = 0xFF0000FF;
    private static final int OPAQUE_WHITE = -1;

    private static final int TARGET_SIZE = 8;
    private static final int GLYPH_SIZE = 4;
    private static final int COORDINATE_SCALE = 2;

    private static final int DRAWING_CLIP_START = 2;
    private static final int DRAWING_CLIP_SIZE = 4;
    private static final int INNER_CLIP_SIZE = 3;
    private static final int SCISSOR_BOX_VALUES = 4;

    private static final float HALF = 0.5f;

    /**
     * The masked drawing: a pixel, a mask of weight {@code 128}, a team colour and the pixel plus half of the team colour as RGBA bytes.
     */
    private static final int MASKED_PIXEL_ARGB = 0xFF204060;
    private static final int HALF_WEIGHT_MASK_ARGB = 0xFF808080;
    private static final int TEAM_COLOR = 0x4080C0FF;
    private static final int @NotNull [] MASKED_RESULT_RGBA = {0x40, 0x80, 0xC0, 0xFF};
    private static final int RGBA_BYTES = 4;
    private static final int CHANNEL_MASK = 0xFF;
    /**
     * The largest difference of a channel from the expected one: the GPU rounds the weighted colour in floating point.
     */
    private static final int CHANNEL_TOLERANCE = 1;

    /**
     * The indexed drawing: the palette index of the right texel, red at it and at index {@code 0}, blue elsewhere, and red as RGBA bytes.
     */
    private static final int EDGE_INDEX = 200;
    private static final int @NotNull [] RED_RGBA = {0xFF, 0, 0, 0xFF};
    private static final @NotNull String POOL_NAME = "test";

    /**
     * Draws the colour layer with the team colour added through a team mask that a sheet may lack, read as a half weight then.
     */
    private static final class OptionalMaskMaterial implements SpriteMaterial {
        private static final @NotNull MaterialSlot COLOR_SLOT = new MaterialSlot(LayerRoles.COLOR, true, OPAQUE_WHITE);
        private static final @NotNull MaterialSlot MASK_SLOT = new MaterialSlot(LayerRoles.TEAM_MASK, false, HALF_WEIGHT_MASK_ARGB);

        @Override
        public @NotNull String getName() {
            return "optional-mask";
        }

        @Override
        public @NotNull List<@NotNull MaterialSlot> getSlots() {
            return List.of(COLOR_SLOT, MASK_SLOT);
        }

        @Override
        public @NotNull List<@NotNull MaterialPass> getPasses() {
            return List.of(StandardPass.teamColor(TeamColorRule.ADD));
        }

        @Override
        public @NotNull RoleSet getRoles() {
            return RoleSet.of(LayerRoles.COLOR, LayerRoles.TEAM_MASK);
        }

        @Override
        public @Nullable SpriteMaterial findFallback() {
            return null;
        }
    }

    private static @NotNull Palette createEdgePalette() {
        int[] colors = new int[Palette.MAXIMUM_SIZE];

        Arrays.fill(colors, BLUE_ARGB);

        colors[0]          = RED_ARGB;
        colors[EDGE_INDEX] = RED_ARGB;

        return new Palette(colors);
    }

    private static void assertPixel(int @NotNull [] expected, @NotNull ByteBuffer pixel) {
        for (int channel = 0; channel < RGBA_BYTES; channel++) {
            Assertions.assertEquals(expected[channel], pixel.get(channel) & CHANNEL_MASK, CHANNEL_TOLERANCE, "channel " + channel);
        }
    }

    private static int @NotNull [] readScissorBox() {
        int[] box = new int[SCISSOR_BOX_VALUES];

        glGetIntegerv(GL_SCISSOR_BOX, box);

        return box;
    }


    @Test
    void begin_should_take_the_target_size() {
        HiddenWindowScenario.run((window, device) -> {
            try (DeviceCanvas canvas = device.createCanvas()) {
                canvas.begin(HiddenWindowScenario.SIZE, HiddenWindowScenario.SIZE);
                canvas.end();

                Assertions.assertEquals(HiddenWindowScenario.SIZE, canvas.getWidth());
            }
        });
    }

    @Test
    void upload_texture_should_keep_the_size_and_close_once() {
        HiddenWindowScenario.run((window, device) -> {
            try (DeviceCanvas canvas = device.createCanvas()) {
                Texture texture = canvas.uploadTexture(2, 1, new int[]{RED_ARGB, BLUE_ARGB}, TextureSampling.PICTURE);

                Assertions.assertEquals(2, texture.getWidth());
                Assertions.assertEquals(TexelFormat.RGBA8, texture.getFormat());

                texture.close();
                texture.close();
            }
        });
    }

    @Test
    void begin_should_keep_every_clip_inside_the_drawing_clip_when_drawing_to_a_target() {
        HiddenWindowScenario.run((window, device) -> {
            try (DeviceCanvas canvas = device.createCanvas();
                 Texture layer = device.createTexture(TARGET_SIZE, TARGET_SIZE, TexelFormat.RGBA8, TextureSampling.NEAREST);
                 RenderTarget target = device.createRenderTarget()) {
                target.setColorTarget(0, layer);
                canvas.begin(target, TARGET_SIZE, TARGET_SIZE, DRAWING_CLIP_START, DRAWING_CLIP_START, DRAWING_CLIP_SIZE, DRAWING_CLIP_SIZE);

                int drawingBottom = TARGET_SIZE - DRAWING_CLIP_START - DRAWING_CLIP_SIZE;

                Assertions.assertTrue(glIsEnabled(GL_SCISSOR_TEST));
                Assertions.assertArrayEquals(new int[]{DRAWING_CLIP_START, drawingBottom, DRAWING_CLIP_SIZE, DRAWING_CLIP_SIZE}, readScissorBox());

                canvas.setClip(0, 0, INNER_CLIP_SIZE, INNER_CLIP_SIZE);

                int innerSize = INNER_CLIP_SIZE - DRAWING_CLIP_START;

                Assertions.assertArrayEquals(new int[]{DRAWING_CLIP_START, TARGET_SIZE - INNER_CLIP_SIZE, innerSize, innerSize}, readScissorBox(),
                                             "a clip is limited to the drawing's clip");

                canvas.setClip(0, 0, -1, -1);

                Assertions.assertArrayEquals(new int[]{DRAWING_CLIP_START, drawingBottom, DRAWING_CLIP_SIZE, DRAWING_CLIP_SIZE}, readScissorBox(),
                                             "a lifted clip returns to the drawing's clip");

                canvas.end();
                canvas.begin(target, TARGET_SIZE, TARGET_SIZE);

                Assertions.assertFalse(glIsEnabled(GL_SCISSOR_TEST), "a drawing begun without a clip has none");

                canvas.end();

                Assertions.assertEquals(GL_NO_ERROR, glGetError());
            }
        });
    }

    @Test
    void begin_should_keep_every_clip_inside_the_drawing_clip_when_drawing_to_the_window() {
        HiddenWindowScenario.run((window, device) -> {
            try (DeviceCanvas canvas = device.createCanvas()) {
                int size = HiddenWindowScenario.SIZE;
                int drawingBottom = size - DRAWING_CLIP_START - DRAWING_CLIP_SIZE;

                canvas.begin(size, size, DRAWING_CLIP_START, DRAWING_CLIP_START, DRAWING_CLIP_SIZE, DRAWING_CLIP_SIZE);

                Assertions.assertTrue(glIsEnabled(GL_SCISSOR_TEST));
                Assertions.assertArrayEquals(new int[]{DRAWING_CLIP_START, drawingBottom, DRAWING_CLIP_SIZE, DRAWING_CLIP_SIZE}, readScissorBox());

                canvas.setClip(0, 0, INNER_CLIP_SIZE, INNER_CLIP_SIZE);

                int innerSize = INNER_CLIP_SIZE - DRAWING_CLIP_START;

                Assertions.assertArrayEquals(new int[]{DRAWING_CLIP_START, size - INNER_CLIP_SIZE, innerSize, innerSize}, readScissorBox(),
                                             "a clip is limited to the drawing's clip");

                canvas.setClip(0, 0, -1, -1);

                Assertions.assertArrayEquals(new int[]{DRAWING_CLIP_START, drawingBottom, DRAWING_CLIP_SIZE, DRAWING_CLIP_SIZE}, readScissorBox(),
                                             "a lifted clip returns to the drawing's clip");

                canvas.end();
                canvas.begin(size, size);
                canvas.setClip(0, 0, -1, -1);

                Assertions.assertFalse(glIsEnabled(GL_SCISSOR_TEST), "a lifted clip of a drawing begun without a clip leaves none");

                canvas.end();

                Assertions.assertEquals(GL_NO_ERROR, glGetError());
            }
        });
    }

    @Test
    void canvas_draws_into_a_target_and_draws_the_target_and_glyphs_on_the_window() {
        HiddenWindowScenario.run((window, device) -> {
            try (DeviceCanvas canvas = device.createCanvas();
                 Texture layer = device.createTexture(TARGET_SIZE, TARGET_SIZE, TexelFormat.RGBA8, TextureSampling.NEAREST);
                 RenderTarget target = device.createRenderTarget();
                 GlyphAtlas atlas = new GlyphAtlas(device)) {
                GlyphAtlas.Slot slot = atlas.add(new byte[GLYPH_SIZE * GLYPH_SIZE], GLYPH_SIZE, GLYPH_SIZE);

                Assertions.assertNotNull(slot);

                target.setColorTarget(0, layer);
                canvas.begin(target, TARGET_SIZE * COORDINATE_SCALE, TARGET_SIZE * COORDINATE_SCALE);

                Assertions.assertEquals(1.0f / COORDINATE_SCALE, canvas.getPixelScaleX());

                canvas.fillRectangle(0, 0, TARGET_SIZE, TARGET_SIZE, OPAQUE_WHITE);
                canvas.end();

                atlas.upload();
                canvas.begin(HiddenWindowScenario.SIZE, HiddenWindowScenario.SIZE);
                canvas.drawTexture(layer, 0, 0, TARGET_SIZE, TARGET_SIZE, 0, 1, 1, 0, OPAQUE_WHITE);
                canvas.drawDistanceField(slot.getPage(), 0, 0, GLYPH_SIZE, GLYPH_SIZE, 0, 0, 1, 1, OPAQUE_WHITE, 1, 1);
                canvas.end();

                Assertions.assertEquals(GL_NO_ERROR, glGetError());
            }
        });
    }

    @Test
    void draw_texture_layer_should_draw_the_texels_written_to_the_layer() {
        HiddenWindowScenario.run((window, device) -> {
            try (DeviceCanvas canvas = device.createCanvas();
                 Texture layer = device.createTexture(1, 1, TexelFormat.RGBA8, TextureSampling.NEAREST);
                 RenderTarget target = device.createRenderTarget();
                 TextureArray array = device.createTextureArray(1, 1, 2, TexelFormat.RGBA8, TextureSampling.NEAREST)) {
                ByteBuffer pixel = ByteBuffer.allocate(RGBA_BYTES);

                array.writeLayer(0, ByteBuffer.allocateDirect(RGBA_BYTES).put(new byte[]{0, 0, (byte) CHANNEL_MASK, (byte) CHANNEL_MASK}).flip());
                array.writeLayer(1, ByteBuffer.allocateDirect(RGBA_BYTES).put(new byte[]{(byte) CHANNEL_MASK, 0, 0, (byte) CHANNEL_MASK}).flip());
                target.setColorTarget(0, layer);
                canvas.begin(target, 1, 1);
                canvas.drawTextureLayer(array, 1, 0, 0, 1, 1, OPAQUE_WHITE);
                canvas.end();
                target.readPixels(0, 0, 0, 1, 1, pixel);

                assertPixel(RED_RGBA, pixel);

                Assertions.assertEquals(GL_NO_ERROR, glGetError());
            }
        });
    }

    @Test
    void draw_sprite_should_add_the_team_colour_weighted_by_the_mask() {
        HiddenWindowScenario.run((window, device) -> {
            try (DeviceCanvas canvas = device.createCanvas();
                 Texture layer = device.createTexture(1, 1, TexelFormat.RGBA8, TextureSampling.NEAREST);
                 RenderTarget target = device.createRenderTarget();
                 Texture texture = canvas.uploadTexture(1, 1, new int[]{MASKED_PIXEL_ARGB}, TextureSampling.PICTURE);
                 Texture mask = canvas.uploadTexture(1, 1, new int[]{HALF_WEIGHT_MASK_ARGB}, TextureSampling.PICTURE)) {
                ByteBuffer pixel = ByteBuffer.allocate(RGBA_BYTES);
                SpriteLayout layout = new SpriteLayout.Builder(1, 1, 1, 1).addFrame(new SpriteFrame(0, 0, 1, 1, 0, 0)).build();
                SpriteMaterial material = StandardMaterials.teamColor(TeamColorRule.ADD);
                SpriteDraw draw = new SpriteDraw();

                draw.setTextures(new SheetTextures(layout, Map.of(LayerRoles.COLOR, texture, LayerRoles.TEAM_MASK, mask)));
                draw.setMaterial(material);
                draw.setTeamColor(TEAM_COLOR);
                target.setColorTarget(0, layer);
                canvas.begin(target, 1, 1);
                canvas.drawSprite(draw);
                canvas.end();
                target.readPixels(0, 0, 0, 1, 1, pixel);

                Assertions.assertTrue(canvas.supportsMaterial(material));

                assertPixel(MASKED_RESULT_RGBA, pixel);

                Assertions.assertEquals(GL_NO_ERROR, glGetError());
            }
        });
    }

    @Test
    void draw_sprite_should_read_the_default_colour_of_an_optional_slot_whose_layer_is_missing() {
        HiddenWindowScenario.run((window, device) -> {
            try (DeviceCanvas canvas = device.createCanvas();
                 Texture layer = device.createTexture(1, 1, TexelFormat.RGBA8, TextureSampling.NEAREST);
                 RenderTarget target = device.createRenderTarget();
                 Texture texture = canvas.uploadTexture(1, 1, new int[]{MASKED_PIXEL_ARGB}, TextureSampling.PICTURE)) {
                ByteBuffer pixel = ByteBuffer.allocate(RGBA_BYTES);
                SpriteLayout layout = new SpriteLayout.Builder(1, 1, 1, 1).addFrame(new SpriteFrame(0, 0, 1, 1, 0, 0)).build();
                SpriteDraw draw = new SpriteDraw();

                draw.setTextures(new SheetTextures(layout, Map.of(LayerRoles.COLOR, texture)));
                draw.setMaterial(new OptionalMaskMaterial());
                draw.setTeamColor(TEAM_COLOR);
                target.setColorTarget(0, layer);
                canvas.begin(target, 1, 1);
                canvas.drawSprite(draw);
                canvas.end();
                target.readPixels(0, 0, 0, 1, 1, pixel);

                assertPixel(MASKED_RESULT_RGBA, pixel);

                Assertions.assertEquals(GL_NO_ERROR, glGetError());
            }
        });
    }

    @Test
    void draw_sprite_should_draw_an_indexed_layer_at_half_size_in_a_palette_colour() {
        HiddenWindowScenario.run((window, device) -> {
            try (WorkService work = WorkService.create(WorkSettings.createDefault());
                 UploadService uploads = UploadService.open(device, work.getRoot(), UploadSettings.createDefault());
                 Residency residency = new Residency(uploads);
                 DeviceCanvas canvas = device.createCanvas();
                 Texture layer = device.createTexture(1, 1, TexelFormat.RGBA8, TextureSampling.NEAREST);
                 RenderTarget target = device.createRenderTarget();
                 Texture indices = device.createTexture(2, 1, TexelFormat.R8, TextureSampling.PICTURE)) {
                ResidencyPool pool = residency.createPool(POOL_NAME, ResidencyPolicies.residentAtOpen());
                PaletteTexture palette = pool.track(PaletteTexture.source(createEdgePalette())).acquire(MissAction.WAIT);
                ByteBuffer texels = ByteBuffer.allocateDirect(2).put(0, (byte) 0).put(1, (byte) EDGE_INDEX);
                ByteBuffer pixel = ByteBuffer.allocate(RGBA_BYTES);
                SpriteLayout layout = new SpriteLayout.Builder(2, 1, 2, 1).addFrame(new SpriteFrame(0, 0, 2, 1, 0, 0)).build();
                SpriteDraw draw = new SpriteDraw();

                Assertions.assertNotNull(palette);

                indices.write(0, 0, 2, 1, texels);
                draw.setTextures(new SheetTextures(layout, Map.of(LayerRoles.COLOR, indices)));
                draw.setPalette(palette);
                draw.setDestinationSize(1, 1);
                target.setColorTarget(0, layer);
                canvas.begin(target, 1, 1);
                canvas.drawSprite(draw);
                canvas.end();
                target.readPixels(0, 0, 0, 1, 1, pixel);

                assertPixel(RED_RGBA, pixel);

                Assertions.assertEquals(GL_NO_ERROR, glGetError());
            }
        });
    }

    @Test
    void closing_a_saved_state_should_restore_the_clip_opacity_and_blend_mode_and_a_clip_should_follow_the_transform() {
        HiddenWindowScenario.run((window, device) -> {
            try (DeviceCanvas canvas = device.createCanvas();
                 Texture layer = device.createTexture(TARGET_SIZE, TARGET_SIZE, TexelFormat.RGBA8, TextureSampling.NEAREST);
                 RenderTarget target = device.createRenderTarget()) {
                target.setColorTarget(0, layer);
                canvas.begin(target, TARGET_SIZE, TARGET_SIZE);

                CanvasState state = canvas.save();

                canvas.translate(DRAWING_CLIP_START, DRAWING_CLIP_START);
                canvas.setClip(0, 0, INNER_CLIP_SIZE, INNER_CLIP_SIZE);

                int innerBottom = TARGET_SIZE - DRAWING_CLIP_START - INNER_CLIP_SIZE;

                Assertions.assertArrayEquals(new int[]{DRAWING_CLIP_START, innerBottom, INNER_CLIP_SIZE, INNER_CLIP_SIZE}, readScissorBox(),
                                             "the clip passes through the transform");

                canvas.setOpacity(HALF);
                canvas.setBlendMode(BlendMode.ADDITIVE);
                canvas.fillRectangle(0, 0, 1, 1, OPAQUE_WHITE);
                state.close();

                Assertions.assertFalse(glIsEnabled(GL_SCISSOR_TEST), "the drawing had no clip at the save");
                Assertions.assertEquals(1, canvas.getOpacity());
                Assertions.assertEquals(BlendMode.ALPHA_COVERAGE, canvas.getBlendMode());

                canvas.end();

                Assertions.assertEquals(GL_NO_ERROR, glGetError());
            }
        });
    }
}
