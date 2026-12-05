package org.fogofwarlabs.sc4j.engine.client.text;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.DeviceCanvas;
import org.fogofwarlabs.sc4j.engine.client.render.TextureFormat;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageGraphicsDevice;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.util.Arrays;

/**
 * Tests the distance field glyph atlas on the software graphics device: the shelf placement, the page texture and drawing a placed glyph.
 */
final class GlyphAtlasTest {
    private static final int TALL = 10;
    private static final int SHORT = 5;
    private static final int MARGIN = 2;
    private static final int WINDOW_SIZE = 16;
    private static final int RED = 0xFF0000FF;
    private static final int OPAQUE_RED_ARGB = 0xFFFF0000;

    @Test
    void add_should_fill_shelves_and_open_one_below_for_taller_glyphs() {
        ImageGraphicsDevice device = new ImageGraphicsDevice(WINDOW_SIZE, WINDOW_SIZE);

        try (GlyphAtlas atlas = new GlyphAtlas(device)) {
            GlyphAtlas.Slot first = atlas.add(new byte[TALL * TALL], TALL, TALL);
            GlyphAtlas.Slot second = atlas.add(new byte[SHORT * SHORT], SHORT, SHORT);
            GlyphAtlas.Slot third = atlas.add(new byte[TALL * (TALL + 1)], TALL, TALL + 1);

            Assertions.assertNotNull(first);
            Assertions.assertNotNull(second);
            Assertions.assertNotNull(third);
            Assertions.assertEquals(0, first.getX());
            Assertions.assertEquals(0, first.getY());
            Assertions.assertEquals(TALL, second.getX());
            Assertions.assertEquals(0, second.getY());
            Assertions.assertEquals(0, third.getX());
            Assertions.assertEquals(TALL + MARGIN, third.getY());
            Assertions.assertSame(first.getPage(), third.getPage());
            Assertions.assertEquals(TextureFormat.R8, first.getPage().getFormat());
            Assertions.assertEquals(GlyphAtlas.PAGE_SIZE, first.getPage().getWidth());
            Assertions.assertNull(atlas.add(new byte[GlyphAtlas.PAGE_SIZE], GlyphAtlas.PAGE_SIZE, 1));

            atlas.upload();
        }
    }

    @Test
    void uploaded_glyph_draws_its_inside_in_the_glyph_color() {
        ImageGraphicsDevice device = new ImageGraphicsDevice(WINDOW_SIZE, WINDOW_SIZE);
        byte[] field = new byte[SHORT * SHORT];

        Arrays.fill(field, (byte) Canvas.DISTANCE_FIELD_EDGE);

        try (GlyphAtlas atlas = new GlyphAtlas(device);
             DeviceCanvas canvas = device.createCanvas()) {
            GlyphAtlas.Slot slot = atlas.add(field, SHORT, SHORT);

            Assertions.assertNotNull(slot);

            float scale = 1.0f / GlyphAtlas.PAGE_SIZE;

            atlas.upload();
            canvas.begin(WINDOW_SIZE, WINDOW_SIZE);
            canvas.drawDistanceField(slot.getPage(), 0, 0, SHORT, SHORT,
                                     slot.getX() * scale, slot.getY() * scale, (slot.getX() + SHORT) * scale, (slot.getY() + SHORT) * scale,
                                     RED, 0, 0);
            canvas.end();
        }

        BufferedImage window = device.getWindowImage();

        Assertions.assertEquals(OPAQUE_RED_ARGB, window.getRGB(1, 1));
    }
}
