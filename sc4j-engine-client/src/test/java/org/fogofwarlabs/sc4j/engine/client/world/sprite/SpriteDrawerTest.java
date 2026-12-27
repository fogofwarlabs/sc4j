package org.fogofwarlabs.sc4j.engine.client.world.sprite;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.display.DetailSet;
import org.fogofwarlabs.sc4j.engine.client.projection.SquareProjection;
import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageGraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.render.material.DrawStage;
import org.fogofwarlabs.sc4j.engine.client.render.material.SpriteMaterial;
import org.fogofwarlabs.sc4j.engine.client.render.material.StandardMaterials;
import org.fogofwarlabs.sc4j.engine.client.render.residency.ResidentSheet;
import org.fogofwarlabs.sc4j.engine.client.render.sprite.SpriteDraw;
import org.fogofwarlabs.sc4j.engine.resource.graphics.*;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests that the sprite drawer draws every shadow before every body, flushes before its pool commits, leaves out quads outside the viewport,
 * refuses an indexed sheet without palette and falls back to the colour material, drawn as a texture, on a canvas without materials.
 */
final class SpriteDrawerTest {
    private static final int VIEW_SIZE = 16;
    private static final int OUTSIDE = 100;
    private static final int SPRITE_X = 4;
    private static final int SPRITE_Y = 6;
    private static final int OPAQUE_GRAY = 0xFF808080;

    /**
     * Records the sprites and textures drawn on it.
     */
    private static final class RecordingCanvas implements Canvas {
        private final boolean materials;
        private final @NotNull List<@NotNull String> drawings;

        private RecordingCanvas(boolean materials) {
            this.materials = materials;
            this.drawings  = new ArrayList<>();
        }

        @Override
        public boolean supportsMaterial(@NotNull SpriteMaterial material) {
            return this.materials;
        }

        @Override
        public void drawSprite(@NotNull SpriteDraw draw) {
            if (!this.materials) {
                Canvas.super.drawSprite(draw);

                return;
            }

            DrawStage stage = draw.findStage();

            this.drawings.add(draw.getMaterial().getName() + "@" + (stage != null ? stage.getName() : "all") + "@" + draw.getX());
        }

        @Override
        public void begin(int width, int height) {
            // Records only drawings.
        }

        @Override
        public int getWidth() {
            return VIEW_SIZE;
        }

        @Override
        public int getHeight() {
            return VIEW_SIZE;
        }

        @Override
        public void setClip(int x, int y, int width, int height) {
            // Records only drawings.
        }

        @Override
        public @NotNull CanvasState save() {
            return () -> {
                // Keeps no drawing state.
            };
        }

        @Override
        public void translate(float x, float y) {
            // Keeps no transform.
        }

        @Override
        public void scale(float x, float y) {
            // Keeps no transform.
        }

        @Override
        public void rotate(float radians) {
            // Keeps no transform.
        }

        @Override
        public void transform(@NotNull Affine2 transform) {
            // Keeps no transform.
        }

        @Override
        public float getOpacity() {
            return 1;
        }

        @Override
        public void setOpacity(float opacity) {
            // Keeps no opacity.
        }

        @Override
        public @NotNull BlendMode getBlendMode() {
            return BlendMode.ALPHA_COVERAGE;
        }

        @Override
        public @NotNull Texture uploadTexture(int width, int height, int @NotNull [] colors, @NotNull TextureSampling sampling) {
            throw Exceptions.newUnsupportedOperationException("The recording canvas uploads no textures.");
        }

        @Override
        public void drawTexture(@NotNull Texture texture, float x, float y, float width, float height, int color) {
            this.drawTexture(texture, x, y, width, height, 0, 0, 1, 1, color);
        }

        @Override
        public void drawTexture(@NotNull Texture texture, float x, float y, float width, float height,
                                float left, float top, float right, float bottom,
                                int color) {
            this.drawings.add("texture@" + x + "," + y + "," + width + "," + height);
        }

        @Override
        public void fillRectangle(float x, float y, float width, float height, int color) {
            // Records only sprites and textures.
        }

        @Override
        public void drawRectangle(float x, float y, float width, float height, float thickness, int color) {
            // Records only sprites and textures.
        }

        @Override
        public void drawLine(float sourceX, float sourceY, float destinationX, float destinationY, float thickness, int color) {
            // Records only sprites and textures.
        }

        @Override
        public void end() {
            // Records only drawings.
        }
    }

    private CanvasPoolScenario residency;
    private ViewTransform viewport;

    private @NotNull DetailSet<ResidentSheet> createSheets(boolean indexed) {
        SpriteLayout layout = SpriteLayout.builder(2, 2, 2, 2).setAnchor(1, 1).addFrame(new SpriteFrame(0, 0, 2, 2, 0, 0)).build();
        PixelStorage color = indexed ? PixelStorage.ofIndexed(2, 2, new byte[4]) : PixelStorage.ofRgba(2, 2, new int[]{OPAQUE_GRAY, 0, 0, 0});
        PixelStorage shadow = PixelStorage.ofAlpha(2, 2, new byte[4]);
        List<SheetLayer> layers = List.of(SheetLayer.of(LayerRoles.COLOR, color), SheetLayer.of(LayerRoles.SHADOW, shadow));

        return VisualSprites.trackSheets(this.residency.getPool(), DetailSet.of(new SpriteSheet(layout, layers)));
    }

    @BeforeEach
    void open() {
        this.residency = new CanvasPoolScenario(new ImageGraphicsDevice(1, 1));
        this.viewport  = new ViewTransform(new SquareProjection());

        this.viewport.set(VIEW_SIZE, VIEW_SIZE, 0, 0, 1);
    }

    @AfterEach
    void close() {
        this.residency.close();
    }

    @Test
    void flush_stages_should_draw_every_shadow_before_every_body() {
        RecordingCanvas canvas = new RecordingCanvas(true);
        SpriteDrawer drawer = new SpriteDrawer(canvas);
        SpriteMaterial material = StandardMaterials.shadowed(StandardMaterials.COLOR);
        DetailSet<ResidentSheet> sheets = this.createSheets(false);
        SpriteDraw draw = new SpriteDraw();
        String name = material.getName();

        drawer.attach(this.residency.getPool());

        Assertions.assertTrue(drawer.draw(sheets, 0, material, SPRITE_X, SPRITE_Y, this.viewport, draw));
        Assertions.assertTrue(drawer.draw(sheets, 0, material, SPRITE_Y, SPRITE_Y, this.viewport, draw));
        Assertions.assertTrue(drawer.draw(sheets, 0, material, OUTSIDE, OUTSIDE, this.viewport, draw), "outside the viewport");
        Assertions.assertTrue(canvas.drawings.isEmpty(), "recorded until the flush");

        drawer.flushStages();

        Assertions.assertEquals(List.of(name + "@shadow@4.0", name + "@shadow@6.0", name + "@body@4.0", name + "@body@6.0"), canvas.drawings);

        canvas.drawings.clear();
        drawer.flushStages();

        Assertions.assertTrue(canvas.drawings.isEmpty(), "a flush forgets the draws");
    }

    @Test
    void attach_should_flush_the_recorded_draws_before_the_pool_commits_another_sheet() {
        RecordingCanvas canvas = new RecordingCanvas(true);
        SpriteDrawer drawer = new SpriteDrawer(canvas);
        SpriteMaterial material = StandardMaterials.shadowed(StandardMaterials.COLOR);
        DetailSet<ResidentSheet> first = this.createSheets(false);
        DetailSet<ResidentSheet> second = this.createSheets(false);
        SpriteDraw draw = new SpriteDraw();
        String name = material.getName();
        List<String> firstDrawings = List.of(name + "@shadow@4.0", name + "@body@4.0");

        drawer.attach(this.residency.getPool());

        Assertions.assertTrue(drawer.draw(first, 0, material, SPRITE_X, SPRITE_Y, this.viewport, draw));
        Assertions.assertTrue(canvas.drawings.isEmpty(), "recorded until the flush");
        Assertions.assertTrue(drawer.draw(second, 0, material, SPRITE_Y, SPRITE_Y, this.viewport, draw));
        Assertions.assertEquals(firstDrawings, canvas.drawings, "the commit of the second sheet flushes the first sprite");

        drawer.flushStages();

        Assertions.assertEquals(List.of(firstDrawings.get(0), firstDrawings.get(1), name + "@shadow@6.0", name + "@body@6.0"), canvas.drawings);
    }

    @Test
    void draw_should_draw_a_detail_sheet_at_the_size_of_its_sheet() {
        RecordingCanvas canvas = new RecordingCanvas(false);
        SpriteDrawer drawer = new SpriteDrawer(canvas, List.of(DrawStage.BODY));
        SpriteLayout layout = SpriteLayout.builder(2, 2, 2, 2).setAnchor(1, 1).addFrame(new SpriteFrame(0, 0, 2, 2, 0, 0)).build();
        SpriteLayout detailLayout = SpriteLayout.builder(4, 4, 4, 4)
                                                .setAnchor(2, 2)
                                                .setUnitsPerPixel(2)
                                                .addFrame(new SpriteFrame(0, 0, 4, 4, 0, 0))
                                                .build();
        SpriteSheet sheet = new SpriteSheet(layout, List.of(SheetLayer.of(LayerRoles.COLOR, PixelStorage.ofRgba(2, 2, new int[4]))));
        SpriteSheet detail = new SpriteSheet(detailLayout, List.of(SheetLayer.of(LayerRoles.COLOR, PixelStorage.ofRgba(4, 4, new int[16]))));
        DetailSet<ResidentSheet> sheets = VisualSprites.trackSheets(this.residency.getPool(), new DetailSet<>(sheet, List.of(detail), new int[]{2}));
        SpriteDraw draw = new SpriteDraw();

        this.viewport.set(VIEW_SIZE, VIEW_SIZE, 0, 0, 2);

        Assertions.assertTrue(drawer.draw(sheets, 0, StandardMaterials.COLOR, SPRITE_X, SPRITE_Y, this.viewport, draw));
        Assertions.assertSame(detailLayout, draw.getTextures().getLayout());
        Assertions.assertEquals(List.of("texture@6.0,10.0,4.0,4.0"), canvas.drawings);
    }

    @Test
    void draw_should_refuse_an_indexed_sheet_without_palette() {
        RecordingCanvas canvas = new RecordingCanvas(true);
        SpriteDrawer drawer = new SpriteDrawer(canvas, List.of(DrawStage.BODY));

        Assertions.assertFalse(drawer.draw(this.createSheets(true), 0, StandardMaterials.COLOR, SPRITE_X, SPRITE_Y, this.viewport, new SpriteDraw()));
        Assertions.assertTrue(canvas.drawings.isEmpty());
    }

    @Test
    void draw_should_fall_back_to_the_colour_texture_on_a_canvas_without_materials() {
        RecordingCanvas canvas = new RecordingCanvas(false);
        SpriteDrawer drawer = new SpriteDrawer(canvas, List.of(DrawStage.BODY));
        SpriteDraw draw = new SpriteDraw();

        Assertions.assertTrue(drawer.draw(this.createSheets(false), 0, StandardMaterials.shadowed(StandardMaterials.COLOR), SPRITE_X, SPRITE_Y,
                                          this.viewport, draw));
        Assertions.assertEquals(List.of("texture@3.0,5.0,2.0,2.0"), canvas.drawings);
        Assertions.assertSame(StandardMaterials.COLOR, draw.getMaterial());
        Assertions.assertThrows(IllegalArgumentException.class, () -> new SpriteDrawer(canvas, List.of()));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new SpriteDrawer(canvas, List.of(DrawStage.BODY, DrawStage.BODY)));
    }
}
