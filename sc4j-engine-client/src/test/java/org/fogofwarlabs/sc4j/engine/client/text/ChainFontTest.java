package org.fogofwarlabs.sc4j.engine.client.text;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.Texture;
import org.fogofwarlabs.sc4j.engine.resource.text.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Tests how {@link ChainFont} picks the source of each character, measures and draws advances, kerning, colour codes and scale, and makes each
 * glyph once.
 */
final class ChainFontTest {
    private static final int UNITS_PER_EM = 100;
    private static final int ASCENDER = 80;
    private static final int DESCENDER = -20;
    private static final int LINE_GAP = 10;
    private static final float SIZE = 10;
    /**
     * The canvas units per font unit of a source of {@link #SIZE} at {@link #UNITS_PER_EM}.
     */
    private static final float SOURCE_SCALE = SIZE / UNITS_PER_EM;

    private static final int LATIN_ADVANCE = 50;
    private static final int HANGUL_ADVANCE = 100;
    private static final int MISSING_ADVANCE = 40;
    private static final int KERNING = -10;
    private static final char HANGUL = '\uAC00';
    private static final char UNKNOWN = '\u4E00';

    /**
     * The glyph image of every character but the space: its offset from the pen on the baseline and its size in pixels.
     */
    private static final int IMAGE_OFFSET_X = 1;
    private static final int IMAGE_OFFSET_Y = -6;
    private static final int IMAGE_WIDTH = 4;
    private static final int IMAGE_HEIGHT = 6;

    private static final int GREEN_CODE = 0x01;
    private static final int RED = 0xFF0000FF;
    private static final int GREEN = 0x00FF00FF;
    private static final float TEXT_LEFT = 3;
    private static final float TEXT_TOP = 5;
    private static final float PIXEL_SCALE = 2;
    private static final float STYLE_SCALE = 2;
    private static final float FRACTIONAL_LEFT = 3.3f;
    private static final int PIXEL_SCALE_STEPS = 10;
    private static final float PIXEL_SCALE_STEP = 0.1f;
    private static final float TOLERANCE = 1e-4f;
    private static final int QUAD_VALUES = 4;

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
     * An outline font of fixed advances and glyph images that records the glyphs it renders.
     */
    private static final class FakeFont implements OutlineFont {
        private final @NotNull Map<@NotNull Integer, @NotNull Integer> advances;
        private final @NotNull List<float[]> rendered;

        private FakeFont(@NotNull Map<@NotNull Integer, @NotNull Integer> advances) {
            this.advances = advances;
            this.rendered = new ArrayList<>();
        }

        @Override
        public @NotNull OutlineMetrics getMetrics() {
            return new OutlineMetrics(UNITS_PER_EM, ASCENDER, DESCENDER, LINE_GAP, ASCENDER, -DESCENDER);
        }

        @Override
        public boolean hasGlyph(int codePoint) {
            return this.advances.containsKey(codePoint);
        }

        @Override
        public int getAdvance(int codePoint) {
            return this.advances.getOrDefault(codePoint, MISSING_ADVANCE);
        }

        @Override
        public int getLeftBearing(int codePoint) {
            return 0;
        }

        @Override
        public @Nullable GlyphBounds findBounds(int codePoint) {
            return null;
        }

        @Override
        public int getKerning(int leftCodePoint, int rightCodePoint) {
            return leftCodePoint == 'A' && rightCodePoint == 'B' ? KERNING : 0;
        }

        @Override
        public @NotNull GlyphImage renderCoverage(int codePoint, float scale) {
            this.rendered.add(new float[]{codePoint, scale});

            if (codePoint == ' ') {
                return GlyphImage.EMPTY;
            }

            byte[] texels = new byte[IMAGE_WIDTH * IMAGE_HEIGHT];

            Arrays.fill(texels, (byte) -1);

            return new GlyphImage(IMAGE_WIDTH, IMAGE_HEIGHT, IMAGE_OFFSET_X, IMAGE_OFFSET_Y, texels);
        }

        @Override
        public @NotNull GlyphImage renderDistanceField(int codePoint, float scale, int padding, int edgeValue, float distanceScale) {
            return GlyphImage.EMPTY;
        }

        @Override
        public void close() {
        }
    }

    /**
     * Picks the second source for every character.
     */
    private static final class SecondSourceFont extends ChainFont {
        private SecondSourceFont(@NotNull Builder builder) {
            super(builder);
        }

        @Override
        protected @NotNull Source selectSource(int codePoint) {
            return this.getSources().get(1);
        }
    }

    /**
     * Records the glyph quads, colours and textures a font draws and uploads, without a window, at set framebuffer pixels per canvas unit.
     */
    private static final class RecordingCanvas {
        private float pixelScale;

        private final @NotNull List<float[]> quads;
        private final @NotNull List<Integer> colors;
        private final @NotNull List<Texture> textures;
        private final @NotNull List<Texture> closedTextures;

        private final @NotNull Canvas canvas;

        private RecordingCanvas(float pixelScale) {
            this.pixelScale = pixelScale;

            this.quads          = new ArrayList<>();
            this.colors         = new ArrayList<>();
            this.textures       = new ArrayList<>();
            this.closedTextures = new ArrayList<>();

            this.canvas = (Canvas) Proxy.newProxyInstance(Canvas.class.getClassLoader(), new Class<?>[]{Canvas.class}, (proxy, method, arguments) -> {
                if (method.getName().equals("getPixelScaleX") || method.getName().equals("getPixelScaleY")) {
                    return this.pixelScale;
                }

                if (method.isDefault()) {
                    return InvocationHandler.invokeDefault(proxy, method, arguments);
                }

                if (method.getName().equals("uploadTexture")) {
                    Texture texture = this.createTexture();

                    this.textures.add(texture);

                    return texture;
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

        private @NotNull Texture createTexture() {
            return (Texture) Proxy.newProxyInstance(Texture.class.getClassLoader(), new Class<?>[]{Texture.class}, (proxy, method, arguments) -> {
                return switch (method.getName()) {
                    case "close" -> {
                        this.closedTextures.add((Texture) proxy);

                        yield null;
                    }
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == arguments[0];
                    case "toString" -> "texture";
                    default -> null;
                };
            });
        }
    }

    private static @NotNull FakeFont createLatinFont() {
        return new FakeFont(Map.of((int) 'A', LATIN_ADVANCE, (int) 'B', LATIN_ADVANCE, (int) ' ', LATIN_ADVANCE));
    }

    private static @NotNull FakeFont createHangulFont() {
        return new FakeFont(Map.of((int) HANGUL, HANGUL_ADVANCE));
    }


    @Test
    void line_comes_from_the_first_source() {
        try (ChainFont font = new ChainFont.Builder().addSource(createLatinFont(), SIZE).addSource(createHangulFont(), SIZE * 2).build()) {
            Assertions.assertEquals(ASCENDER * SOURCE_SCALE, font.getBaseline());
            Assertions.assertEquals(Math.round((ASCENDER - DESCENDER + LINE_GAP) * SOURCE_SCALE), font.getLineHeight());
        }
    }

    @Test
    void build_should_reject_a_chain_without_sources() {
        Assertions.assertThrows(IllegalStateException.class, () -> new ChainFont.Builder().build());
    }

    @Test
    void measure_should_take_each_character_from_the_first_source_that_has_it() {
        try (ChainFont font = new ChainFont.Builder().addSource(createLatinFont(), SIZE).addSource(createHangulFont(), SIZE * 2).build()) {
            Assertions.assertEquals(LATIN_ADVANCE * SOURCE_SCALE, font.measure("A"), TOLERANCE);
            Assertions.assertEquals(HANGUL_ADVANCE * SOURCE_SCALE * 2, font.measure(String.valueOf(HANGUL)), TOLERANCE);
            Assertions.assertEquals(MISSING_ADVANCE * SOURCE_SCALE, font.measure(String.valueOf(UNKNOWN)), TOLERANCE,
                                    "a character no source has advances by the first source's missing glyph");
        }
    }

    @Test
    void measure_should_kern_neighbours_of_one_source_and_skip_codes() {
        TextStyle colored = new TextStyle.Builder().setColors(GREEN_CODE_HOOK).build();
        TextStyle unkerned = new TextStyle.Builder().setKerning(false).build();
        TextStyle scaled = new TextStyle.Builder().setScale(STYLE_SCALE).build();

        try (ChainFont font = new ChainFont.Builder().addSource(createLatinFont(), SIZE).addSource(createHangulFont(), SIZE).build()) {
            Assertions.assertEquals((LATIN_ADVANCE * 2 + KERNING) * SOURCE_SCALE, font.measure("AB"), TOLERANCE);
            Assertions.assertEquals((LATIN_ADVANCE * 2 + KERNING) * SOURCE_SCALE, font.measure("A\u0001B", colored), TOLERANCE);
            Assertions.assertEquals(LATIN_ADVANCE * 2 * SOURCE_SCALE, font.measure("AB", unkerned), TOLERANCE);
            Assertions.assertEquals((LATIN_ADVANCE * 2 + KERNING) * SOURCE_SCALE * STYLE_SCALE, font.measure("AB", scaled), TOLERANCE);
            Assertions.assertEquals(font.measure("AB"), font.measure("A\tB"), TOLERANCE, "a control character neither advances nor breaks kerning");
            Assertions.assertEquals((LATIN_ADVANCE * 2 + HANGUL_ADVANCE) * SOURCE_SCALE, font.measure("A" + HANGUL + "B"), TOLERANCE,
                                    "characters of another source between them are not kerned");
        }
    }

    @Test
    void draw_should_place_glyphs_on_the_baseline_at_the_framebuffer_scale() {
        RecordingCanvas recording = new RecordingCanvas(PIXEL_SCALE);
        FakeFont latin = createLatinFont();
        TextStyle style = new TextStyle.Builder().setColors(GREEN_CODE_HOOK).build();

        try (ChainFont font = new ChainFont.Builder().addSource(latin, SIZE).build()) {
            float pen = font.draw(recording.canvas, "A \u0001A", TEXT_LEFT, TEXT_TOP, RED, style);
            float baseline = TEXT_TOP + ASCENDER * SOURCE_SCALE;
            float secondLeft = TEXT_LEFT + LATIN_ADVANCE * 2 * SOURCE_SCALE;

            Assertions.assertEquals(TEXT_LEFT + LATIN_ADVANCE * 3 * SOURCE_SCALE, pen, TOLERANCE);
            Assertions.assertEquals(2, recording.quads.size(), "the space draws nothing");
            Assertions.assertArrayEquals(new float[]{TEXT_LEFT + IMAGE_OFFSET_X / PIXEL_SCALE, baseline + IMAGE_OFFSET_Y / PIXEL_SCALE,
                                                     IMAGE_WIDTH / PIXEL_SCALE, IMAGE_HEIGHT / PIXEL_SCALE}, recording.quads.get(0), TOLERANCE);
            Assertions.assertEquals(secondLeft + IMAGE_OFFSET_X / PIXEL_SCALE, recording.quads.get(1)[0], TOLERANCE);
            Assertions.assertEquals(List.of(RED, GREEN), recording.colors);
            Assertions.assertEquals(1, recording.textures.size(), "one character at one scale makes one glyph");
            Assertions.assertEquals(SOURCE_SCALE * PIXEL_SCALE, latin.rendered.getFirst()[1], TOLERANCE);
        }

        Assertions.assertEquals(recording.textures, recording.closedTextures);
    }

    @Test
    void draw_should_make_a_glyph_again_at_another_scale() {
        RecordingCanvas recording = new RecordingCanvas(1);
        FakeFont latin = createLatinFont();

        try (ChainFont font = new ChainFont.Builder().addSource(latin, SIZE).build()) {
            font.draw(recording.canvas, "AA", 0, 0, RED);
            font.draw(recording.canvas, "A", 0, 0, RED, new TextStyle.Builder().setScale(STYLE_SCALE).build());

            Assertions.assertEquals(2, recording.textures.size());
            Assertions.assertEquals(SOURCE_SCALE * STYLE_SCALE, latin.rendered.getLast()[1], TOLERANCE);
        }
    }

    @Test
    void draw_should_keep_only_the_glyphs_of_the_current_pixel_scale() {
        RecordingCanvas recording = new RecordingCanvas(1);

        try (ChainFont font = new ChainFont.Builder().addSource(createLatinFont(), SIZE).build()) {
            for (int step = 0; step < PIXEL_SCALE_STEPS; step++) {
                recording.pixelScale = 1 + step * PIXEL_SCALE_STEP;

                font.draw(recording.canvas, "AB", 0, 0, RED);
            }

            Assertions.assertEquals(PIXEL_SCALE_STEPS * 2, recording.textures.size());
            Assertions.assertEquals(2, recording.textures.size() - recording.closedTextures.size(), "only the last pixel scale's glyphs stay");

            font.draw(recording.canvas, "AB", 0, 0, RED);

            Assertions.assertEquals(PIXEL_SCALE_STEPS * 2, recording.textures.size(), "a draw at the same pixel scale reuses its glyphs");
        }

        Assertions.assertEquals(recording.textures.size(), recording.closedTextures.size());
    }

    @Test
    void draw_should_snap_glyph_edges_to_whole_pixels() {
        RecordingCanvas recording = new RecordingCanvas(PIXEL_SCALE);
        TextStyle snapped = new TextStyle.Builder().setPixelSnapped(true).build();

        try (ChainFont font = new ChainFont.Builder().addSource(createLatinFont(), SIZE).build()) {
            float pen = font.draw(recording.canvas, "A", FRACTIONAL_LEFT, TEXT_TOP, RED, snapped);
            float[] quad = recording.quads.getFirst();

            Assertions.assertEquals(Math.round(quad[0] * PIXEL_SCALE), quad[0] * PIXEL_SCALE, TOLERANCE);
            Assertions.assertEquals(Math.round(quad[1] * PIXEL_SCALE), quad[1] * PIXEL_SCALE, TOLERANCE);
            Assertions.assertEquals(FRACTIONAL_LEFT + LATIN_ADVANCE * SOURCE_SCALE, pen, TOLERANCE, "the pen keeps its exact position");
        }
    }

    @Test
    void a_subclass_picks_the_source_of_each_character() {
        FakeFont latin = createLatinFont();
        FakeFont second = createLatinFont();
        ChainFont.Source source = new ChainFont.Source(second, SOURCE_SCALE * 2, CoverageRendering.PLAIN);
        ChainFont.Builder builder = new ChainFont.Builder().addSource(latin, SIZE).addSource(source);

        try (ChainFont font = new SecondSourceFont(builder)) {
            font.draw(new RecordingCanvas(1).canvas, "A", 0, 0, RED);

            Assertions.assertEquals(LATIN_ADVANCE * SOURCE_SCALE * 2, font.measure("A"), TOLERANCE);
            Assertions.assertTrue(latin.rendered.isEmpty());
            Assertions.assertEquals(1, second.rendered.size());
        }
    }
}
