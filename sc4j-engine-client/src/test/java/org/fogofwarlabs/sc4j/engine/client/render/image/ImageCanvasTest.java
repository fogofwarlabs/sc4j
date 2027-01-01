package org.fogofwarlabs.sc4j.engine.client.render.image;

import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.fogofwarlabs.sc4j.engine.client.render.material.*;
import org.fogofwarlabs.sc4j.engine.client.render.sprite.PaletteTexture;
import org.fogofwarlabs.sc4j.engine.client.render.sprite.SpriteDraw;
import org.fogofwarlabs.sc4j.engine.client.render.upload.SheetTextures;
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

/**
 * Tests that the software canvas draws the standard sprite passes on the CPU, a team colour through a mask or an optional slot's default
 * colour, an indexed layer through a palette, a silhouette shadow under the body and a mirrored frame, draws the layers of a texture array,
 * draws into no window target but its own device's, blends in every mode and restores its saved drawing state.
 */
final class ImageCanvasTest {
    private static final int SIZE = 1;
    /**
     * The picture's pixel, packed {@code 0xAARRGGBB}.
     */
    private static final int PIXEL = 0xFF204060;
    /**
     * The mask's pixel: a weight of {@code 128} in every channel.
     */
    private static final int HALF_WEIGHT_MASK = 0xFF808080;
    private static final int TEAM_COLOR = 0x4080C0FF;
    /**
     * The pixel plus half of the team colour in each channel.
     */
    private static final int MASKED_PIXEL = 0xFF4080C0;
    /**
     * The present pixel, a drawn colour of half alpha packed {@code 0xRRGGBBAA} and the present pixel with half of the drawn colour added.
     */
    private static final int PRESENT_PIXEL = 0xFF204060;
    private static final int HALF_ALPHA_GREY = 0x40404080;
    private static final int ADDED_PIXEL = 0xFF406080;

    private static final float HALF = 0.5f;

    private static final int OPAQUE_WHITE = 0xFFFFFFFF;
    private static final int RED = 0xFFFF0000;
    private static final int BLUE = 0xFF0000FF;
    private static final int OPAQUE_BLACK = 0xFF000000;
    private static final int SHADOW_COLOR = 0x000000FF;
    /**
     * The palette index of the right texel of the indexed layer; blending it with index {@code 0} would give a blue index.
     */
    private static final int EDGE_INDEX = 200;

    /**
     * Draws the colour layer with the team colour added through a team mask that a sheet may lack, read as a half weight then.
     */
    private static final class OptionalMaskMaterial implements SpriteMaterial {
        private static final @NotNull MaterialSlot COLOR_SLOT = new MaterialSlot(LayerRoles.COLOR, true, OPAQUE_WHITE);
        private static final @NotNull MaterialSlot MASK_SLOT = new MaterialSlot(LayerRoles.TEAM_MASK, false, HALF_WEIGHT_MASK);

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

    /**
     * Creates a palette that is red at index {@code 0} and {@link #EDGE_INDEX} and blue at every other index.
     */
    private static @NotNull Palette createEdgePalette() {
        int[] colors = new int[Palette.MAXIMUM_SIZE];

        Arrays.fill(colors, BLUE);

        colors[0]          = RED;
        colors[EDGE_INDEX] = RED;

        return new Palette(colors);
    }

    private static @NotNull SheetTextures createTextures(int width, @NotNull Map<@NotNull LayerRole, @NotNull Texture> textures) {
        SpriteLayout layout = new SpriteLayout.Builder(width, 1, width, 1).addFrame(new SpriteFrame(0, 0, width, 1, 0, 0)).build();

        return new SheetTextures(layout, textures);
    }

    @Test
    void draw_sprite_should_add_the_team_colour_weighted_by_the_mask() {
        ImageCanvas canvas = new ImageCanvas(SIZE, SIZE);
        Texture texture = canvas.uploadTexture(SIZE, SIZE, new int[]{PIXEL}, TextureSampling.PICTURE);
        Texture mask = canvas.uploadTexture(SIZE, SIZE, new int[]{HALF_WEIGHT_MASK}, TextureSampling.PICTURE);
        SpriteMaterial material = StandardMaterials.teamColor(TeamColorRule.ADD);
        SpriteDraw draw = new SpriteDraw();

        draw.setTextures(createTextures(SIZE, Map.of(LayerRoles.COLOR, texture, LayerRoles.TEAM_MASK, mask)));
        draw.setMaterial(material);
        draw.setTeamColor(TEAM_COLOR);
        canvas.begin(SIZE, SIZE);
        canvas.drawSprite(draw);
        canvas.end();

        Assertions.assertTrue(canvas.supportsMaterial(material));
        Assertions.assertEquals(MASKED_PIXEL, canvas.getImage().getRGB(0, 0));
    }

    @Test
    void draw_sprite_should_read_the_default_colour_of_an_optional_slot_whose_layer_is_missing() {
        ImageCanvas canvas = new ImageCanvas(SIZE, SIZE);
        Texture texture = canvas.uploadTexture(SIZE, SIZE, new int[]{PIXEL}, TextureSampling.PICTURE);
        SpriteDraw draw = new SpriteDraw();

        draw.setTextures(createTextures(SIZE, Map.of(LayerRoles.COLOR, texture)));
        draw.setMaterial(new OptionalMaskMaterial());
        draw.setTeamColor(TEAM_COLOR);
        canvas.begin(SIZE, SIZE);
        canvas.drawSprite(draw);
        canvas.end();

        Assertions.assertEquals(MASKED_PIXEL, canvas.getImage().getRGB(0, 0));
    }

    @Test
    void draw_sprite_should_draw_an_indexed_layer_at_half_size_in_a_palette_colour() {
        ImageGraphicsDevice device = new ImageGraphicsDevice(1, 1);
        ImageCanvas canvas = device.createCanvas();

        try (CanvasPoolScenario residency = new CanvasPoolScenario(device)) {
            PaletteTexture palette = residency.getPool().track(PaletteTexture.source(createEdgePalette())).acquire();
            Texture indices = device.createTexture(2, 1, TexelFormat.R8, TextureSampling.PICTURE);
            SpriteDraw draw = new SpriteDraw();

            Assertions.assertNotNull(palette);

            indices.write(0, 0, 2, 1, ByteBuffer.wrap(new byte[]{0, (byte) EDGE_INDEX}));
            draw.setTextures(createTextures(2, Map.of(LayerRoles.COLOR, indices)));
            draw.setPalette(palette);
            draw.setDestinationSize(1, 1);
            canvas.begin(1, 1);
            canvas.drawSprite(draw);
            canvas.end();

            Assertions.assertEquals(RED, canvas.getImage().getRGB(0, 0));
        }
    }

    @Test
    void draw_sprite_should_draw_the_silhouette_shadow_under_the_body_at_its_offset() {
        ImageCanvas canvas = new ImageCanvas(2, 1);
        Texture texture = canvas.uploadTexture(1, 1, new int[]{RED}, TextureSampling.PICTURE);
        SpriteDraw draw = new SpriteDraw();

        draw.setTextures(createTextures(1, Map.of(LayerRoles.COLOR, texture)));
        draw.setMaterial(StandardMaterials.silhouetteShadowed(StandardMaterials.COLOR));
        draw.setShadow(SHADOW_COLOR, 1, 0);
        canvas.begin(2, 1);
        canvas.drawSprite(draw);
        canvas.end();

        Assertions.assertEquals(RED, canvas.getImage().getRGB(0, 0));
        Assertions.assertEquals(OPAQUE_BLACK, canvas.getImage().getRGB(1, 0));
    }

    @Test
    void draw_sprite_should_mirror_a_flipped_frame_about_the_anchor() {
        ImageCanvas canvas = new ImageCanvas(2, 1);
        Texture texture = canvas.uploadTexture(2, 1, new int[]{RED, BLUE}, TextureSampling.PICTURE);
        SpriteDraw draw = new SpriteDraw();

        draw.setTextures(createTextures(2, Map.of(LayerRoles.COLOR, texture)));
        draw.setPosition(2, 0);
        draw.setFlipped(true);
        canvas.begin(2, 1);
        canvas.drawSprite(draw);
        canvas.end();

        Assertions.assertEquals(BLUE, canvas.getImage().getRGB(0, 0));
        Assertions.assertEquals(RED, canvas.getImage().getRGB(1, 0));
    }

    @Test
    void draw_texture_layer_should_draw_the_texels_written_to_the_layer_in_the_colour() {
        ImageCanvas canvas = new ImageCanvas(2, 1);
        byte[] red = {(byte) 0xFF, 0, 0, (byte) 0xFF};
        byte[] blue = {0, 0, (byte) 0xFF, (byte) 0xFF};

        try (TextureArray array = canvas.getDevice().createTextureArray(1, 1, 2, TexelFormat.RGBA8, TextureSampling.NEAREST)) {
            array.writeLayer(0, ByteBuffer.wrap(red));
            array.writeLayer(1, ByteBuffer.wrap(blue));
            canvas.begin(2, 1);
            canvas.drawTextureLayer(array, 1, 0, 0, 1, 1, OPAQUE_WHITE);
            canvas.drawTextureLayer(array, 0, 1, 0, 1, 1, OPAQUE_WHITE);
            canvas.end();

            Assertions.assertEquals(BLUE, canvas.getImage().getRGB(0, 0));
            Assertions.assertEquals(RED, canvas.getImage().getRGB(1, 0));
            Assertions.assertThrows(IndexOutOfBoundsException.class, () -> canvas.drawTextureLayer(array, 2, 0, 0, 1, 1, OPAQUE_WHITE));
        }
    }

    @Test
    void begin_should_refuse_the_window_target_of_another_device() {
        ImageCanvas canvas = new ImageCanvas(SIZE, SIZE);
        RenderTarget otherWindow = new ImageGraphicsDevice(SIZE, SIZE).getWindowTarget();

        Assertions.assertThrows(IllegalArgumentException.class, () -> canvas.begin(otherWindow, SIZE, SIZE));
        Assertions.assertDoesNotThrow(() -> canvas.begin(canvas.getDevice().getWindowTarget(), SIZE, SIZE));

        canvas.end();
    }

    @Test
    void additive_blending_should_add_the_drawn_colour_weighted_by_its_alpha_and_keep_the_alpha() {
        ImageCanvas canvas = new ImageCanvas(SIZE, SIZE);
        Texture present = canvas.uploadTexture(SIZE, SIZE, new int[]{PRESENT_PIXEL}, TextureSampling.PICTURE);

        canvas.begin(SIZE, SIZE);
        canvas.drawTexture(present, 0, 0, SIZE, SIZE, OPAQUE_WHITE);
        canvas.setBlendMode(BlendMode.ADDITIVE);
        canvas.fillRectangle(0, 0, SIZE, SIZE, HALF_ALPHA_GREY);
        canvas.end();

        Assertions.assertEquals(ADDED_PIXEL, canvas.getImage().getRGB(0, 0));
    }

    @Test
    void closing_a_saved_state_should_restore_the_opacity_and_blend_mode_and_close_the_later_states() {
        ImageCanvas canvas = new ImageCanvas(SIZE, SIZE);

        canvas.begin(SIZE, SIZE);

        CanvasState outer = canvas.save();

        canvas.setOpacity(HALF);
        canvas.setBlendMode(BlendMode.MULTIPLY);
        canvas.translate(SIZE, SIZE);

        CanvasState inner = canvas.save();

        canvas.setBlendMode(BlendMode.ADDITIVE);
        outer.close();

        Assertions.assertEquals(1, canvas.getOpacity());
        Assertions.assertEquals(BlendMode.ALPHA_COVERAGE, canvas.getBlendMode());

        canvas.setOpacity(HALF);
        inner.close();

        Assertions.assertEquals(HALF, canvas.getOpacity(), "a state closed with an earlier one restores nothing");
        Assertions.assertThrows(IllegalArgumentException.class, () -> canvas.setOpacity(2));

        CanvasState ended = canvas.save();

        canvas.end();
        canvas.begin(SIZE, SIZE);

        Assertions.assertEquals(1, canvas.getOpacity(), "every drawing starts at full opacity");

        canvas.setBlendMode(BlendMode.PREMULTIPLIED);
        ended.close();

        Assertions.assertEquals(BlendMode.PREMULTIPLIED, canvas.getBlendMode(), "a state of an ended drawing restores nothing");

        canvas.end();
    }
}
