package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.text.StyledText;
import org.fogofwarlabs.sc4j.engine.client.text.TextStyle;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests that a tooltip stands above its anchor, flips below it when it does not fit above, stays on the canvas, breaks its lines at line feeds and
 * at the theme's maximum width, a styled line with the colours of its spans, and steps its rows by the height of their texts.
 */
final class TooltipTest {
    private static final int CANVAS_WIDTH = 200;
    private static final int CANVAS_HEIGHT = 100;
    private static final int LINE_HEIGHT = 10;
    private static final int TALL_LINE_HEIGHT = 14;
    private static final char TALL_CHARACTER = '\uD55C';
    private static final float CHARACTER_WIDTH = 6;
    private static final float PADDING = 4;
    private static final float GAP = 4;
    private static final float BOX_HEIGHT = LINE_HEIGHT + 2 * PADDING;
    private static final int TEXT_COLOR = 0x102030FF;
    private static final int COST_COLOR = 0x405060FF;
    private static final int SPAN_COLOR = 0x20C020FF;

    /**
     * Keeps every drawn line with its position and colour, measures each character as one width and makes a line with {@link #TALL_CHARACTER} higher.
     */
    private static final class RecordingFont implements Font {
        private final @NotNull List<@NotNull String> lines;
        private final @NotNull List<float @NotNull []> positions;
        private final @NotNull List<@NotNull Integer> colors;

        private RecordingFont() {
            this.lines     = new ArrayList<>();
            this.positions = new ArrayList<>();
            this.colors    = new ArrayList<>();
        }

        @Override
        public int getLineHeight() {
            return LINE_HEIGHT;
        }

        @Override
        public float getLineHeight(@NotNull CharSequence text) {
            return text.chars().anyMatch(character -> character == TALL_CHARACTER) ? TALL_LINE_HEIGHT : LINE_HEIGHT;
        }

        @Override
        public @NotNull TextStyle getDefaultStyle() {
            return TextStyle.DEFAULT;
        }

        @Override
        public float measure(@NotNull CharSequence text, @NotNull TextStyle style) {
            return text.length() * CHARACTER_WIDTH;
        }

        @Override
        public float draw(@NotNull Canvas canvas, @NotNull CharSequence text, float x, float y, int color, @NotNull TextStyle style) {
            this.lines.add(text.toString());
            this.positions.add(new float[]{x, y});
            this.colors.add(color);

            return x + this.measure(text, style);
        }
    }

    private static void draw(@NotNull Tooltip tooltip, @NotNull Theme theme, int canvasHeight, float left, float top, float bottom) {
        ImageCanvas canvas = new ImageCanvas(CANVAS_WIDTH, canvasHeight);

        canvas.begin(CANVAS_WIDTH, canvasHeight);
        tooltip.draw(canvas, theme, left, top, bottom);
        canvas.end();
    }

    @Test
    void draw_should_place_the_box_the_gap_above_the_anchor() {
        RecordingFont font = new RecordingFont();
        Tooltip tooltip = new Tooltip(font);

        tooltip.addLine("Worker", TEXT_COLOR);
        draw(tooltip, Theme.EMPTY, CANVAS_HEIGHT, 10, 80, 90);

        Assertions.assertArrayEquals(new float[]{10 + PADDING, 80 - GAP - BOX_HEIGHT + PADDING}, font.positions.getFirst());
    }

    @Test
    void draw_should_take_the_gap_of_the_theme() {
        RecordingFont font = new RecordingFont();
        Tooltip tooltip = new Tooltip(font);
        float gap = 2;

        tooltip.addLine("Worker", TEXT_COLOR);
        draw(tooltip, new Theme.Builder().set(Tooltip.GAP, gap).build(), CANVAS_HEIGHT, 10, 80, 90);

        Assertions.assertEquals(80 - gap - BOX_HEIGHT + PADDING, font.positions.getFirst()[1]);
    }

    @Test
    void draw_should_flip_below_the_anchor_when_the_box_does_not_fit_above() {
        RecordingFont font = new RecordingFont();
        Tooltip tooltip = new Tooltip(font);

        tooltip.addLine("Worker", TEXT_COLOR);
        draw(tooltip, Theme.EMPTY, CANVAS_HEIGHT, 10, 10, 20);

        Assertions.assertEquals(20 + GAP + PADDING, font.positions.getFirst()[1]);
    }

    @Test
    void draw_should_keep_the_box_on_the_canvas() {
        RecordingFont font = new RecordingFont();
        Tooltip tooltip = new Tooltip(font);
        int canvasHeight = 30;
        float boxWidth = 2 * CHARACTER_WIDTH + 2 * PADDING;

        tooltip.addLine("ab", TEXT_COLOR);
        draw(tooltip, Theme.EMPTY, canvasHeight, 195, 10, 25);

        Assertions.assertArrayEquals(new float[]{CANVAS_WIDTH - boxWidth + PADDING, canvasHeight - BOX_HEIGHT + PADDING}, font.positions.getFirst(),
                                     "the box moves left and up to end inside the canvas");
    }

    @Test
    void draw_should_wrap_lines_wider_than_the_maximum_width() {
        RecordingFont font = new RecordingFont();
        Tooltip tooltip = new Tooltip(font);
        Theme theme = new Theme.Builder().set(Tooltip.MAXIMUM_WIDTH, 5 * CHARACTER_WIDTH).build();

        tooltip.addLine("Barracks", TEXT_COLOR);
        tooltip.addLine("150 gold 50 wood", COST_COLOR);
        draw(tooltip, theme, CANVAS_HEIGHT, 10, 80, 90);

        Assertions.assertEquals(List.of("Barra", "cks", "150", "gold", "50", "wood"), font.lines);
        Assertions.assertEquals(List.of(TEXT_COLOR, TEXT_COLOR, COST_COLOR, COST_COLOR, COST_COLOR, COST_COLOR), font.colors);
        Assertions.assertEquals(80 - GAP - (6 * LINE_HEIGHT + 2 * PADDING) + PADDING, font.positions.getFirst()[1], "the box holds every row");
    }

    @Test
    void draw_should_wrap_a_styled_line_with_the_colours_of_its_spans() {
        RecordingFont font = new RecordingFont();
        Tooltip tooltip = new Tooltip(font);
        Theme theme = new Theme.Builder().set(Tooltip.MAXIMUM_WIDTH, 6 * CHARACTER_WIDTH).build();

        tooltip.addLine(StyledText.EMPTY, TEXT_COLOR);
        tooltip.addLine(new StyledText.Builder().append("an ").append("iron wall", SPAN_COLOR).build(), TEXT_COLOR);
        draw(tooltip, theme, CANVAS_HEIGHT, 10, 80, 90);

        Assertions.assertEquals(List.of("an", "iron", "wall"), font.lines);
        Assertions.assertEquals(List.of(TEXT_COLOR, SPAN_COLOR, SPAN_COLOR), font.colors);
        Assertions.assertEquals(80 - GAP - (3 * LINE_HEIGHT + 2 * PADDING) + PADDING, font.positions.getFirst()[1], "an empty line takes no row");
    }

    @Test
    void draw_should_keep_lines_whole_without_a_maximum_width() {
        RecordingFont font = new RecordingFont();
        Tooltip tooltip = new Tooltip(font);

        tooltip.addLine("150 gold 50 wood", COST_COLOR);
        draw(tooltip, Theme.EMPTY, CANVAS_HEIGHT, 10, 80, 90);

        Assertions.assertEquals(List.of("150 gold 50 wood"), font.lines);
    }

    @Test
    void draw_should_start_a_new_row_at_a_line_feed() {
        RecordingFont font = new RecordingFont();
        Tooltip tooltip = new Tooltip(font);

        tooltip.addLine("one\r\n\ntwo", TEXT_COLOR);
        tooltip.addLine(new StyledText.Builder().append("a\nb", SPAN_COLOR).build(), TEXT_COLOR);
        draw(tooltip, Theme.EMPTY, CANVAS_HEIGHT, 10, 80, 90);

        Assertions.assertEquals(List.of("one", "", "two", "a", "b"), font.lines);
        Assertions.assertEquals(List.of(TEXT_COLOR, TEXT_COLOR, TEXT_COLOR, SPAN_COLOR, SPAN_COLOR), font.colors);
    }

    @Test
    void draw_should_step_the_rows_by_the_line_height_of_their_texts() {
        RecordingFont font = new RecordingFont();
        Tooltip tooltip = new Tooltip(font);
        float top = 80 - GAP - (TALL_LINE_HEIGHT + LINE_HEIGHT + 2 * PADDING) + PADDING;

        tooltip.addLine(String.valueOf(TALL_CHARACTER), TEXT_COLOR);
        tooltip.addLine("ab", TEXT_COLOR);
        draw(tooltip, Theme.EMPTY, CANVAS_HEIGHT, 10, 80, 90);

        Assertions.assertArrayEquals(new float[]{10 + PADDING, top}, font.positions.getFirst());
        Assertions.assertArrayEquals(new float[]{10 + PADDING, top + TALL_LINE_HEIGHT}, font.positions.getLast());
    }

    @Test
    void draw_row_should_receive_the_width_of_the_widest_row() {
        RecordingFont font = new RecordingFont();
        List<Float> widths = new ArrayList<>();
        Tooltip tooltip = new Tooltip(font) {
            @Override
            protected void drawRow(@NotNull Canvas canvas, @NotNull CharSequence text, float x, float y, float width, int color) {
                widths.add(width);
            }

            @Override
            protected void drawRow(@NotNull Canvas canvas, @NotNull StyledText text, float x, float y, float width, int color) {
                widths.add(width);
            }
        };

        tooltip.addLine("ab", TEXT_COLOR);
        tooltip.addLine(StyledText.of("abcd"), TEXT_COLOR);
        draw(tooltip, Theme.EMPTY, CANVAS_HEIGHT, 10, 80, 90);

        Assertions.assertEquals(List.of(4 * CHARACTER_WIDTH, 4 * CHARACTER_WIDTH), widths);
        Assertions.assertTrue(font.lines.isEmpty(), "the subclass draws the rows in place of the font");
    }
}
