package org.fogofwarlabs.sc4j.engine.client.text;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the shared cut of a line: a line that fits stays, a wider one ends in the cut mark within its width.
 */
final class TextCutUtilsTest {
    private static final int CHARACTER_WIDTH = 5;

    /**
     * Measures each character as one width and draws nothing.
     */
    private static final class FixedFont implements Font {
        /**
         * @return the distance between the tops of two lines in font units (times the style's scale on the canvas)
         */
        @Override
        public int getLineHeight() {
            return CHARACTER_WIDTH;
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
            return text.length() * CHARACTER_WIDTH;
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
            return x + this.measure(text, style);
        }
    }

    @Test
    void cut_should_keep_a_fitting_line_and_end_a_wider_one_in_the_cut_mark() {
        Font font = new FixedFont();
        StringBuilder fitting = new StringBuilder("Hearthstead");
        StringBuilder wide = new StringBuilder("Gathering Gold Mine");
        StringBuilder narrow = new StringBuilder("Gold");

        TextCutUtils.cut(font, fitting, fitting.length() * CHARACTER_WIDTH);
        TextCutUtils.cut(font, wide, 10 * CHARACTER_WIDTH);
        TextCutUtils.cut(font, narrow, CHARACTER_WIDTH);

        Assertions.assertEquals("Hearthstead", fitting.toString());
        Assertions.assertEquals("Gatheri" + TextCutUtils.CUT_MARK, wide.toString(), "the cut line fills its width");
        Assertions.assertEquals(TextCutUtils.CUT_MARK, narrow.toString(), "a room narrower than the mark keeps the mark alone");
    }
}
