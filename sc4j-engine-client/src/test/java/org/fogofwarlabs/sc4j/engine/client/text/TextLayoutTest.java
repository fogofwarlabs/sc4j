package org.fogofwarlabs.sc4j.engine.client.text;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.TextAlignment;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests how {@link TextLayout} breaks lines and aligns the drawn lines.
 */
final class TextLayoutTest {
    private static final int LINE_HEIGHT = 10;
    private static final int TALL_LINE_HEIGHT = 14;
    private static final char TALL_CHARACTER = '\uD55C';
    private static final float WIDTH = 10;
    private static final float SCALE = 2;
    private static final int SPAN_COLOR = 0x20C020FF;

    /**
     * Advances every character by one unit, makes a line with {@link #TALL_CHARACTER} higher and records the drawn lines and their positions.
     */
    private static final class UnitFont implements Font {
        private final @NotNull List<String> drawnLines;
        private final @NotNull List<Float> drawnLefts;
        private final @NotNull List<Float> drawnTops;

        private UnitFont() {
            this.drawnLines = new ArrayList<>();
            this.drawnLefts = new ArrayList<>();
            this.drawnTops  = new ArrayList<>();
        }

        /**
         * @return the distance between the tops of two lines in font units (times the style's scale on the canvas)
         */
        @Override
        public int getLineHeight() {
            return LINE_HEIGHT;
        }

        /**
         * Returns the height of a line that holds a text, which can depend on the faces the text takes its glyphs from.
         *
         * @param text the line, without line breaks
         * @return the distance from the top of the line to the top of the next one in font units (times the style's scale on the canvas)
         */
        @Override
        public float getLineHeight(@NotNull CharSequence text) {
            return text.chars().anyMatch(character -> character == TALL_CHARACTER) ? TALL_LINE_HEIGHT : LINE_HEIGHT;
        }

        /**
         * @return the style of the forms without one: the font's own colour codes and kerning at one canvas unit per font unit
         */
        @Override
        public @NotNull TextStyle getDefaultStyle() {
            return TextStyle.DEFAULT;
        }


        /**
         * Measures how far the pen moves over a line in a style.
         *
         * @param text  the line, without line breaks
         * @param style the style: its colour codes do not advance, its kerning and scale apply
         * @return the advance of the line in canvas units
         */
        @Override
        public float measure(@NotNull CharSequence text, @NotNull TextStyle style) {
            return text.length() * style.getScale();
        }

        /**
         * Draws a line in a style. The pen starts at {@code x} and moves by each advance times the style's scale, in canvas units.
         *
         * @param canvas the canvas that draws, between its {@link Canvas#begin} and {@link Canvas#end}
         * @param text   the line, without line breaks
         * @param x      the left edge of the pen in canvas units
         * @param y      the line top in canvas units
         * @param color  the packed {@code 0xRRGGBBAA} colour the line starts in
         * @param style  the style of the line
         * @return the pen position after the line
         */
        @Override
        public float draw(@NotNull Canvas canvas, @NotNull CharSequence text, float x, float y, int color, @NotNull TextStyle style) {
            this.drawnLines.add(text.toString());
            this.drawnLefts.add(x);
            this.drawnTops.add(y);

            return x + this.measure(text, style);
        }
    }

    @Test
    void wrap_should_break_at_spaces_that_fit_the_width() {
        TextLayout layout = new TextLayout(new UnitFont(), WIDTH);

        Assertions.assertEquals(List.of("one two", "three four", "five"), layout.wrap("one two three four five"));
    }

    @Test
    void wrap_should_end_lines_at_line_feeds() {
        TextLayout layout = new TextLayout(new UnitFont(), WIDTH);

        Assertions.assertEquals(List.of("one", "", "two"), layout.wrap("one\r\n\ntwo"));
        Assertions.assertEquals(List.of(""), layout.wrap(""));
    }

    @Test
    void wrap_should_break_words_wider_than_the_width_between_characters() {
        TextLayout layout = new TextLayout(new UnitFont(), WIDTH);

        Assertions.assertEquals(List.of("ab", "0123456789", "abcdef"), layout.wrap("ab 0123456789abcdef"));
    }

    @Test
    void wrap_should_drop_the_spaces_at_a_break_and_keep_the_others() {
        TextLayout layout = new TextLayout(new UnitFont(), WIDTH);

        Assertions.assertEquals(List.of("a  b", "0123456789", "c "), layout.wrap(" a  b 0123456789  c "));
    }

    @Test
    void wrap_should_keep_the_spaces_at_the_end_of_a_paragraph() {
        TextLayout layout = new TextLayout(new UnitFont(), WIDTH);

        Assertions.assertEquals(List.of("one two", "three  ", "four "), layout.wrap("one two three  \nfour "));
        Assertions.assertEquals(List.of("0123456789", ""), layout.wrap("0123456789 "), "A space that does not fit starts a line.");
        Assertions.assertEquals(List.of(StyledText.of("one two"), StyledText.of("three ")), layout.wrap(StyledText.of("one two three ")));
    }

    @Test
    void wrap_should_break_a_styled_text_like_a_plain_text_and_keep_the_colours_of_its_spans() {
        TextLayout layout = new TextLayout(new UnitFont(), WIDTH);
        StyledText text = new StyledText.Builder().append("one ").append("two three", SPAN_COLOR).append(" four\nfive").build();

        Assertions.assertEquals(List.of(new StyledText.Builder().append("one ").append("two", SPAN_COLOR).build(),
                                        new StyledText.Builder().append("three", SPAN_COLOR).append(" four").build(),
                                        StyledText.of("five")),
                                layout.wrap(text));
        Assertions.assertEquals(layout.wrap(text.getText()), layout.wrap(text).stream().map(StyledText::getText).toList());
        Assertions.assertEquals(List.of(StyledText.EMPTY), layout.wrap(StyledText.EMPTY));
    }

    @Test
    void draw_should_align_each_line_in_the_width() {
        UnitFont font = new UnitFont();
        TextLayout layout = new TextLayout(font, WIDTH);

        Canvas canvas = (Canvas) Proxy.newProxyInstance(Canvas.class.getClassLoader(), new Class<?>[]{Canvas.class},
                                                        (proxy, method, arguments) -> null);
        float height = layout.draw(canvas, "abcd ef", 0, 0, TextAlignment.RIGHT, 0);

        Assertions.assertEquals(LINE_HEIGHT, height);
        Assertions.assertEquals(List.of("abcd ef"), font.drawnLines);
        Assertions.assertEquals(List.of(3f), font.drawnLefts);
    }

    @Test
    void draw_should_measure_and_step_lines_in_the_style_scale() {
        UnitFont font = new UnitFont();
        TextStyle style = new TextStyle.Builder().setScale(SCALE).build();
        TextLayout layout = new TextLayout(font, style, WIDTH * SCALE);

        Canvas canvas = (Canvas) Proxy.newProxyInstance(Canvas.class.getClassLoader(), new Class<?>[]{Canvas.class},
                                                        (proxy, method, arguments) -> null);
        float height = layout.draw(canvas, "one two three", 0, 0, TextAlignment.RIGHT, 0);

        Assertions.assertEquals(List.of("one two", "three"), font.drawnLines);
        Assertions.assertEquals(List.of((WIDTH - 7) * SCALE, (WIDTH - 5) * SCALE), font.drawnLefts);
        Assertions.assertEquals(2 * LINE_HEIGHT * SCALE, height);
    }

    @Test
    void draw_should_step_each_line_by_the_line_height_of_its_text() {
        UnitFont font = new UnitFont();
        TextStyle style = new TextStyle.Builder().setScale(SCALE).build();
        TextLayout layout = new TextLayout(font, style, WIDTH * SCALE);

        Canvas canvas = (Canvas) Proxy.newProxyInstance(Canvas.class.getClassLoader(), new Class<?>[]{Canvas.class},
                                                        (proxy, method, arguments) -> null);
        float height = layout.draw(canvas, "one\n" + TALL_CHARACTER + "\ntwo", 0, 0, TextAlignment.LEFT, 0);

        Assertions.assertEquals(List.of(0f, LINE_HEIGHT * SCALE, (LINE_HEIGHT + TALL_LINE_HEIGHT) * SCALE), font.drawnTops);
        Assertions.assertEquals((LINE_HEIGHT + TALL_LINE_HEIGHT + LINE_HEIGHT) * SCALE, height);
    }
}
