package org.fogofwarlabs.sc4j.engine.client.text;

import org.fogofwarlabs.sc4j.engine.client.display.DisplayScale;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageGraphicsDevice;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelStorage;
import org.fogofwarlabs.sc4j.engine.resource.text.FontFace;
import org.fogofwarlabs.sc4j.engine.resource.text.FontGlyph;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.awt.image.BufferedImage;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Tests how {@link BitmapFont} uploads its coverage and measures and draws advances, colour codes, kerning, scale, pixel snapping and detail
 * faces.
 */
final class BitmapFontTest {
    private static final int LINE_HEIGHT = 8;
    private static final int IMAGE_WIDTH = 8;
    private static final int IMAGE_HEIGHT = 4;
    private static final int GLYPH_SIZE = 4;
    private static final int ADVANCE = 5;
    private static final int SPACE_ADVANCE = 2;
    private static final int GREEN_CODE = 0x01;
    private static final int RED = 0xFF0000FF;
    private static final int GREEN = 0x00FF00FF;
    private static final int TEXT_LEFT = 4;
    private static final int TEXT_TOP = 6;
    private static final int RESTORE_CODE = 0x02;
    private static final int KERNING = 1;
    private static final float SCALE = 2;
    private static final float FRACTIONAL_LEFT = 4.4f;
    private static final float FRACTIONAL_TOP = 6.6f;
    private static final float HALF_PIXEL_LEFT = 37.5f;
    private static final float HALF_PIXEL_TOP = 12.5f;
    private static final float FRACTIONAL_PIXEL_SCALE = 1.25f;
    /**
     * The framebuffer pixels per canvas unit down of a surface whose rounded logical height gives it another scale than across.
     */
    private static final float UNEVEN_PIXEL_SCALE_Y = 1.2508143f;
    /**
     * The largest distance of a framebuffer coordinate from a whole pixel that counts as whole, for float rounding.
     */
    private static final float WHOLE_PIXEL_TOLERANCE = 1e-3f;
    private static final float HALF_PIXEL = 0.5f + WHOLE_PIXEL_TOLERANCE;
    /**
     * The arguments of a recorded glyph quad: left, top, width, height.
     */
    private static final int QUAD_VALUES = 4;
    private static final int DETAIL_MULTIPLE = 2;
    private static final int CANVAS_UNITS = 32;
    private static final int OPAQUE_RED_ARGB = 0xFFFF0000;
    private static final int OPAQUE_BLACK_ARGB = 0xFF000000;

    private static final @NotNull TextColorHook GREEN_CODE_HOOK = new TextColorHook() {
        /**
         * @param codePoint the character
         * @return {@code true} if the character is a colour code, {@code false} otherwise
         */
        @Override
        public boolean isColorCode(int codePoint) {
            return codePoint == GREEN_CODE;
        }

        /**
         * Finds the pen colour after a colour code.
         *
         * @param codePoint     the colour code, one {@link #isColorCode} accepts
         * @param lineColor     the packed {@code 0xRRGGBBAA} colour the line started in
         * @param currentColor  the packed colour of the pen before the code
         * @param previousColor the packed colour of the pen before the last code, the line's colour before the first code
         * @return the packed colour of the following characters
         */
        @Override
        public int getColor(int codePoint, int lineColor, int currentColor, int previousColor) {
            return GREEN;
        }
    };

    /**
     * Records the glyph quads a font draws, without a window, at fixed framebuffer pixels per canvas unit.
     */
    private static final class RecordingCanvas {
        private final @NotNull List<float[]> quads;
        private final @NotNull List<Integer> colors;

        private final @NotNull ImageGraphicsDevice device;
        private final @NotNull Canvas canvas;

        private RecordingCanvas(float pixelScaleX, float pixelScaleY) {
            this.quads  = new ArrayList<>();
            this.colors = new ArrayList<>();

            this.device = new ImageGraphicsDevice(CANVAS_UNITS, CANVAS_UNITS);
            this.canvas = (Canvas) Proxy.newProxyInstance(Canvas.class.getClassLoader(), new Class<?>[]{Canvas.class}, (proxy, method, arguments) -> {
                if (method.getName().equals("getPixelScaleX")) {
                    return pixelScaleX;
                }

                if (method.getName().equals("getPixelScaleY")) {
                    return pixelScaleY;
                }

                if (method.isDefault()) {
                    return InvocationHandler.invokeDefault(proxy, method, arguments);
                }

                if (method.getName().equals("drawTexture")) {
                    float[] quad = new float[QUAD_VALUES];

                    for (int index = 0; index < QUAD_VALUES; index++) {
                        quad[index] = (Float) arguments[index + 1];
                    }

                    this.quads.add(quad);
                    this.colors.add((Integer) arguments[arguments.length - 1]);
                }

                return null;
            });
        }
    }

    private static @NotNull FontFace createFace() {
        byte[] alphas = new byte[IMAGE_WIDTH * IMAGE_HEIGHT];

        Arrays.fill(alphas, (byte) -1);

        return new FontFace(LINE_HEIGHT, PixelStorage.ofAlpha(IMAGE_WIDTH, IMAGE_HEIGHT, alphas),
                            List.of(new FontGlyph(' ', SPACE_ADVANCE, 0, 0, 0, 0, 0, 0),
                                    new FontGlyph('A', ADVANCE, 0, 0, GLYPH_SIZE, GLYPH_SIZE, 0, 0),
                                    new FontGlyph('B', ADVANCE, 0, 0, GLYPH_SIZE, GLYPH_SIZE, GLYPH_SIZE, 0)));
    }

    /**
     * Creates the detail face of {@link #createFace} at twice the size.
     *
     * @return the created {@link FontFace} instance
     */
    private static @NotNull FontFace createDetailFace() {
        int width = IMAGE_WIDTH * DETAIL_MULTIPLE;
        int height = IMAGE_HEIGHT * DETAIL_MULTIPLE;
        int glyphSize = GLYPH_SIZE * DETAIL_MULTIPLE;
        byte[] alphas = new byte[width * height];

        return new FontFace(LINE_HEIGHT * DETAIL_MULTIPLE, PixelStorage.ofAlpha(width, height, alphas),
                            List.of(new FontGlyph('A', ADVANCE * DETAIL_MULTIPLE, 0, 0, glyphSize, glyphSize, 0, 0)));
    }

    /**
     * Asserts that each glyph quad of {@code "AB A"} starts on a whole framebuffer pixel, at most half a pixel from its exact pen position.
     *
     * @param recording   the canvas the line was drawn on
     * @param pixelScaleX the framebuffer pixels per canvas unit across
     * @param pixelScaleY the framebuffer pixels per canvas unit down
     */
    private static void assertWholePixels(@NotNull RecordingCanvas recording, float pixelScaleX, float pixelScaleY) {
        float[] exactLefts = {HALF_PIXEL_LEFT, HALF_PIXEL_LEFT + ADVANCE, HALF_PIXEL_LEFT + ADVANCE + ADVANCE + SPACE_ADVANCE};
        float exactTop = HALF_PIXEL_TOP * pixelScaleY;

        Assertions.assertEquals(exactLefts.length, recording.quads.size());

        for (int index = 0; index < exactLefts.length; index++) {
            float[] quad = recording.quads.get(index);
            float pixelLeft = quad[0] * pixelScaleX;
            float pixelTop = quad[1] * pixelScaleY;
            String glyph = "glyph " + index;

            Assertions.assertEquals(Math.round(pixelLeft), pixelLeft, WHOLE_PIXEL_TOLERANCE, glyph + " starts on a whole pixel across");
            Assertions.assertEquals(Math.round(pixelTop), pixelTop, WHOLE_PIXEL_TOLERANCE, glyph + " starts on a whole pixel down");
            Assertions.assertTrue(Math.abs(pixelLeft - exactLefts[index] * pixelScaleX) <= HALF_PIXEL, glyph + " moves at most half a pixel across");
            Assertions.assertTrue(Math.abs(pixelTop - exactTop) <= HALF_PIXEL, glyph + " moves at most half a pixel down");
            Assertions.assertEquals(GLYPH_SIZE, quad[2], glyph + " keeps its width");
            Assertions.assertEquals(GLYPH_SIZE, quad[3], glyph + " keeps its height");
        }
    }


    @Test
    void draw_should_draw_coverage_white_and_indexed_shades_fully_covered_in_the_pen_color() {
        byte[] alphas = new byte[IMAGE_WIDTH * IMAGE_HEIGHT];
        byte[] shades = new byte[IMAGE_WIDTH * IMAGE_HEIGHT];
        List<FontGlyph> glyphs = List.of(new FontGlyph('A', ADVANCE, 0, 0, GLYPH_SIZE, GLYPH_SIZE, 0, 0),
                                         new FontGlyph('B', ADVANCE, 0, 0, GLYPH_SIZE, GLYPH_SIZE, GLYPH_SIZE, 0));

        Arrays.fill(alphas, 0, GLYPH_SIZE, (byte) -1);
        Arrays.fill(shades, 0, GLYPH_SIZE, (byte) 1);

        FontFace coverageFace = new FontFace(LINE_HEIGHT, PixelStorage.ofAlpha(IMAGE_WIDTH, IMAGE_HEIGHT, alphas), glyphs);
        FontFace indexedFace = new FontFace(LINE_HEIGHT, PixelStorage.ofIndexed(IMAGE_WIDTH, IMAGE_HEIGHT, shades), glyphs);

        try (ImageCanvas canvas = new ImageCanvas(CANVAS_UNITS, CANVAS_UNITS);
             BitmapFont coverage = new BitmapFont(canvas.getDevice(), coverageFace, TextColorHook.NONE);
             BitmapFont indexed = new BitmapFont(canvas.getDevice(), indexedFace, TextColorHook.NONE)) {
            canvas.begin(CANVAS_UNITS, CANVAS_UNITS);
            coverage.draw(canvas, "A", 0, 0, RED);
            indexed.draw(canvas, "A", 0, GLYPH_SIZE, RED);
            canvas.end();

            BufferedImage window = canvas.getDevice().getWindowImage();

            Assertions.assertEquals(OPAQUE_RED_ARGB, window.getRGB(0, 0), "full coverage in the pen colour");
            Assertions.assertEquals(OPAQUE_BLACK_ARGB, window.getRGB(0, 1), "no coverage over the cleared window");
            Assertions.assertEquals(OPAQUE_RED_ARGB, window.getRGB(0, GLYPH_SIZE), "a shade other than 0 fully covered");
            Assertions.assertEquals(OPAQUE_BLACK_ARGB, window.getRGB(0, GLYPH_SIZE + 1), "shade 0");
        }
    }

    @Test
    void find_drawn_multiple_should_pick_the_detail_face_for_the_pixels_per_unit() {
        ImageCanvas canvas = new ImageCanvas(CANVAS_UNITS * DETAIL_MULTIPLE, CANVAS_UNITS * DETAIL_MULTIPLE);
        List<FontFace> details = List.of(createDetailFace());

        try (BitmapFont font = new BitmapFont(canvas.getDevice(), createFace(), details, BitmapFont.NO_KERNING, TextStyle.DEFAULT)) {
            Assertions.assertArrayEquals(new int[]{DETAIL_MULTIPLE}, font.getDetailMultiples());

            canvas.begin(CANVAS_UNITS * DETAIL_MULTIPLE, CANVAS_UNITS * DETAIL_MULTIPLE);
            Assertions.assertEquals(1, font.findDrawnMultiple(canvas, TextStyle.DEFAULT), "one pixel per unit draws the font's own face");
            Assertions.assertEquals(DETAIL_MULTIPLE, font.findDrawnMultiple(canvas, new TextStyle.Builder().setScale(1.5f).build()));
            canvas.end();

            canvas.begin(UiSurface.of(CANVAS_UNITS * DETAIL_MULTIPLE, CANVAS_UNITS * DETAIL_MULTIPLE, DisplayScale.of(DETAIL_MULTIPLE, 1)));
            Assertions.assertEquals(DETAIL_MULTIPLE, font.findDrawnMultiple(canvas, TextStyle.DEFAULT), "two pixels per unit draw the detail face");
            canvas.end();
        }
    }

    @Test
    void constructor_should_reject_a_detail_face_that_is_no_whole_multiple() {
        ImageCanvas canvas = new ImageCanvas(CANVAS_UNITS, CANVAS_UNITS);
        PixelStorage pixels = PixelStorage.ofAlpha(IMAGE_WIDTH, IMAGE_HEIGHT, new byte[IMAGE_WIDTH * IMAGE_HEIGHT]);
        FontFace odd = new FontFace(LINE_HEIGHT + 1, pixels, List.of());

        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new BitmapFont(canvas.getDevice(), createFace(), List.of(odd), BitmapFont.NO_KERNING, TextStyle.DEFAULT));
    }

    @Test
    void measure_should_add_advances_and_skip_color_codes_and_missing_glyphs() {
        try (ImageCanvas canvas = new ImageCanvas(CANVAS_UNITS, CANVAS_UNITS);
             BitmapFont font = new BitmapFont(canvas.getDevice(), createFace(), GREEN_CODE_HOOK)) {
            Assertions.assertEquals(LINE_HEIGHT, font.getLineHeight());
            Assertions.assertEquals(ADVANCE + SPACE_ADVANCE + ADVANCE, font.measure("A \u0001B"));
            Assertions.assertEquals(ADVANCE, font.measure("A?"));
        }
    }

    @Test
    void draw_should_draw_glyphs_in_the_pen_color_after_color_codes() {
        RecordingCanvas recording = new RecordingCanvas(1, 1);

        try (BitmapFont font = new BitmapFont(recording.device, createFace(), GREEN_CODE_HOOK)) {
            float pen = font.draw(recording.canvas, "A\u0001B", TEXT_LEFT, TEXT_TOP, RED);

            Assertions.assertEquals(TEXT_LEFT + ADVANCE + ADVANCE, pen);
            Assertions.assertEquals(List.of(RED, GREEN), recording.colors);
        }
    }

    @Test
    void draw_should_switch_back_after_a_restore_code_of_the_color_table() {
        TextColorTable table = new TextColorTable.Builder().setColor(GREEN_CODE, GREEN).setRestoreCode(RESTORE_CODE).build();
        TextStyle style = new TextStyle.Builder().setColors(table).build();
        RecordingCanvas recording = new RecordingCanvas(1, 1);

        try (BitmapFont font = new BitmapFont(recording.device, createFace(), BitmapFont.NO_KERNING, style)) {
            font.draw(recording.canvas, "AB", TEXT_LEFT, TEXT_TOP, RED);

            Assertions.assertEquals(List.of(GREEN, RED), recording.colors);
        }
    }

    @Test
    void measure_and_draw_should_apply_the_kerning_and_scale_of_the_style() {
        RecordingCanvas recording = new RecordingCanvas(1, 1);

        try (BitmapFont font = new BitmapFont(recording.device, createFace(), KERNING, TextStyle.DEFAULT)) {
            Assertions.assertEquals(KERNING, font.getKerning());

            TextStyle scaled = new TextStyle.Builder().setScale(SCALE).build();
            TextStyle unkerned = new TextStyle.Builder(scaled).setKerning(false).build();

            Assertions.assertEquals(ADVANCE + KERNING + SPACE_ADVANCE + ADVANCE + KERNING, font.measure("A B"));
            Assertions.assertEquals((ADVANCE + KERNING + SPACE_ADVANCE + ADVANCE + KERNING) * SCALE, font.measure("A B", scaled));
            Assertions.assertEquals((ADVANCE + SPACE_ADVANCE + ADVANCE) * SCALE, font.measure("A B", unkerned));

            float pen = font.draw(recording.canvas, "A B", TEXT_LEFT, TEXT_TOP, RED, scaled);

            Assertions.assertEquals(TEXT_LEFT + font.measure("A B", scaled), pen);
            Assertions.assertEquals(2, recording.quads.size());
            Assertions.assertArrayEquals(new float[]{TEXT_LEFT, TEXT_TOP, GLYPH_SIZE * SCALE, GLYPH_SIZE * SCALE}, recording.quads.get(0));

            float secondLeft = TEXT_LEFT + (ADVANCE + KERNING + SPACE_ADVANCE) * SCALE;

            Assertions.assertArrayEquals(new float[]{secondLeft, TEXT_TOP, GLYPH_SIZE * SCALE, GLYPH_SIZE * SCALE}, recording.quads.get(1));
            Assertions.assertEquals(List.of(RED, RED), recording.colors);
        }
    }

    @Test
    void draw_should_place_glyphs_on_whole_pixels_when_pixel_snapped() {
        RecordingCanvas recording = new RecordingCanvas(1, 1);

        try (BitmapFont font = new BitmapFont(recording.device, createFace(), BitmapFont.NO_KERNING, TextStyle.DEFAULT)) {
            TextStyle snapped = new TextStyle.Builder().setPixelSnapped(true).build();

            float exactPen = font.draw(recording.canvas, "AB", FRACTIONAL_LEFT, FRACTIONAL_TOP, RED);
            float snappedPen = font.draw(recording.canvas, "AB", FRACTIONAL_LEFT, FRACTIONAL_TOP, RED, snapped);

            Assertions.assertEquals(exactPen, snappedPen);
            Assertions.assertArrayEquals(new float[]{FRACTIONAL_LEFT, FRACTIONAL_TOP, GLYPH_SIZE, GLYPH_SIZE}, recording.quads.get(0));
            Assertions.assertArrayEquals(new float[]{Math.round(FRACTIONAL_LEFT), Math.round(FRACTIONAL_TOP), GLYPH_SIZE, GLYPH_SIZE},
                                         recording.quads.get(2));
            Assertions.assertArrayEquals(new float[]{Math.round(FRACTIONAL_LEFT + ADVANCE), Math.round(FRACTIONAL_TOP), GLYPH_SIZE, GLYPH_SIZE},
                                         recording.quads.get(3));
        }
    }

    @ParameterizedTest
    @ValueSource(floats = {1.0f, 1.25f, 2.0f})
    void draw_should_start_snapped_glyphs_on_whole_framebuffer_pixels(float pixelScale) {
        RecordingCanvas recording = new RecordingCanvas(pixelScale, pixelScale);

        try (BitmapFont font = new BitmapFont(recording.device, createFace(), BitmapFont.NO_KERNING, TextStyle.DEFAULT)) {
            TextStyle snapped = new TextStyle.Builder().setPixelSnapped(true).build();
            float pen = font.draw(recording.canvas, "AB A", HALF_PIXEL_LEFT, HALF_PIXEL_TOP, RED, snapped);

            Assertions.assertEquals(HALF_PIXEL_LEFT + font.measure("AB A"), pen, "the pen keeps its exact position");
            assertWholePixels(recording, pixelScale, pixelScale);
        }
    }

    @Test
    void draw_should_snap_glyphs_down_by_the_pixel_scale_down() {
        RecordingCanvas recording = new RecordingCanvas(FRACTIONAL_PIXEL_SCALE, UNEVEN_PIXEL_SCALE_Y);

        try (BitmapFont font = new BitmapFont(recording.device, createFace(), BitmapFont.NO_KERNING, TextStyle.DEFAULT)) {
            font.draw(recording.canvas, "AB A", HALF_PIXEL_LEFT, HALF_PIXEL_TOP, RED, new TextStyle.Builder().setPixelSnapped(true).build());

            assertWholePixels(recording, FRACTIONAL_PIXEL_SCALE, UNEVEN_PIXEL_SCALE_Y);
        }
    }
}
