package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.BoxStyle;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.ColorBoxStyle;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests that the frames and lines of skins lie on whole pixels of the surface and are at least one pixel thick at every pixel scale.
 */
final class FieldSkinUtilsTest {
    private static final int COLOR = 0x6080A0FF;
    private static final int NO_COLOR = 0;
    private static final float TOLERANCE = 0.01f;

    private static final float @NotNull [] PIXEL_SCALES = {0.3f, 0.5f, 0.75f, 1, 1.25f, 1.5f, 2};
    private static final int POSITION_COUNT = 12;
    private static final int WIDTH = 40;
    private static final int HEIGHT = 20;

    /**
     * Creates a canvas of a pixel scale that notes the edges of each filled rectangle in pixels: left, top, right, bottom.
     */
    private static @NotNull Canvas createCanvas(float pixelScale, @NotNull List<float @NotNull []> fills) {
        return (Canvas) Proxy.newProxyInstance(Canvas.class.getClassLoader(), new Class<?>[]{Canvas.class}, (proxy, method, arguments) -> {
            switch (method.getName()) {
                case "getPixelScaleX", "getPixelScaleY" -> {
                    return pixelScale;
                }
                case "fillRectangle" -> {
                    float left = (float) arguments[0] * pixelScale;
                    float top = (float) arguments[1] * pixelScale;

                    fills.add(new float[]{left, top, left + (float) arguments[2] * pixelScale, top + (float) arguments[3] * pixelScale});

                    return null;
                }
                default -> throw new UnsupportedOperationException(method.getName());
            }
        });
    }

    private static void checkOnPixels(float @NotNull [] fill, @NotNull String message) {
        for (float edge : fill) {
            Assertions.assertEquals(Math.round(edge), edge, TOLERANCE, message);
        }

        Assertions.assertTrue(fill[2] - fill[0] > 1 - TOLERANCE && fill[3] - fill[1] > 1 - TOLERANCE, message);
    }

    @Test
    void draw_frame_should_draw_four_equally_thick_sides_on_whole_pixels_at_every_scale() {
        for (float pixelScale : PIXEL_SCALES) {
            for (int position = 0; position < POSITION_COUNT; position++) {
                List<float[]> fills = new ArrayList<>();
                String message = "scale " + pixelScale + ", position " + position;

                FieldSkinUtils.drawFrame(createCanvas(pixelScale, fills), position, position, WIDTH, HEIGHT, 1, COLOR);

                Assertions.assertEquals(4, fills.size(), message);

                for (float[] fill : fills) {
                    checkOnPixels(fill, message);
                }

                float[] top = fills.get(0);
                float[] bottom = fills.get(1);
                float[] left = fills.get(2);
                float[] right = fills.get(3);

                Assertions.assertEquals(top[3] - top[1], bottom[3] - bottom[1], TOLERANCE, message);
                Assertions.assertEquals(left[2] - left[0], right[2] - right[0], TOLERANCE, message);
                Assertions.assertEquals(position * pixelScale, top[1], 0.5f + TOLERANCE, message);
                Assertions.assertEquals((position + HEIGHT) * pixelScale, bottom[3], 0.5f + TOLERANCE, message);
                Assertions.assertEquals(position * pixelScale, left[0], 0.5f + TOLERANCE, message);
                Assertions.assertEquals((position + WIDTH) * pixelScale, right[2], 0.5f + TOLERANCE, message);
            }
        }
    }

    @Test
    void draw_line_should_draw_at_least_one_whole_pixel_at_every_scale() {
        for (float pixelScale : PIXEL_SCALES) {
            for (int position = 0; position < POSITION_COUNT; position++) {
                List<float[]> fills = new ArrayList<>();
                String message = "scale " + pixelScale + ", position " + position;

                FieldSkinUtils.drawLine(createCanvas(pixelScale, fills), 0, position, WIDTH, 1, COLOR);

                Assertions.assertEquals(1, fills.size(), message);
                checkOnPixels(fills.getFirst(), message);
                Assertions.assertTrue(fills.getFirst()[1] > -TOLERANCE, message + ": the line stays on the surface");
            }
        }
    }

    @Test
    void the_outline_of_a_box_is_at_least_one_whole_pixel_thick_at_every_scale() {
        BoxStyle outline = new ColorBoxStyle(NO_COLOR, COLOR, 1);

        for (float pixelScale : PIXEL_SCALES) {
            List<float[]> fills = new ArrayList<>();

            outline.draw(createCanvas(pixelScale, fills), 1, 1, WIDTH, HEIGHT);

            Assertions.assertEquals(4, fills.size(), "scale " + pixelScale);

            for (float[] fill : fills) {
                checkOnPixels(fill, "scale " + pixelScale);
            }
        }
    }

    @Test
    void frames_and_lines_without_a_thickness_or_a_size_draw_nothing() {
        List<float[]> fills = new ArrayList<>();
        Canvas canvas = createCanvas(1, fills);

        FieldSkinUtils.drawFrame(canvas, 0, 0, WIDTH, HEIGHT, 0, COLOR);
        FieldSkinUtils.drawFrame(canvas, 0, 0, 0, HEIGHT, 1, COLOR);
        FieldSkinUtils.drawLine(canvas, 0, 0, WIDTH, 0, COLOR);

        Assertions.assertEquals(0, fills.size());
    }
}
