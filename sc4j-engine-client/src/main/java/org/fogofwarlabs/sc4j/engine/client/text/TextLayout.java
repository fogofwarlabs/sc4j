package org.fogofwarlabs.sc4j.engine.client.text;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.TextAlignment;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Breaks text into lines of a {@link Font} that fit a width and draws them aligned in it.
 * <p>
 * Line feeds end lines. Within a paragraph a line takes words while they fit. The spaces at a break and at the start of a paragraph are dropped,
 * the spaces at its end stay: one that does not fit the width breaks the line. A word wider than the whole width breaks between characters.
 * Colour codes stay in the text unchanged. The layout measures and draws in one {@link TextStyle}; its width and line steps are in canvas units
 * at the style's scale, each line as high as the font draws its text ({@link Font#getLineHeight(CharSequence)}).
 */
public final class TextLayout {
    private static final char LINE_FEED = '\n';
    private static final char CARRIAGE_RETURN = '\r';
    private static final char SPACE = ' ';
    private static final float HALF = 2;

    /**
     * Measures a range of the text that is broken into lines.
     */
    @FunctionalInterface
    private interface RangeMeasure {
        /**
         * Measures how far the pen moves over the characters of a range.
         *
         * @param start the index of the first character
         * @param end   the index after the last character
         * @return the advance in canvas units
         */
        float measure(int start, int end);
    }

    /**
     * Receives the lines in order as ranges of the text.
     */
    @FunctionalInterface
    private interface LineReceiver {
        /**
         * Adds a line.
         *
         * @param start the index of the first character
         * @param end   the index after the last character
         */
        void addLine(int start, int end);
    }

    private final @NotNull Font font;
    private final @NotNull TextStyle style;
    private final float width;

    /**
     * Creates a {@link TextLayout} instance in the font's {@linkplain Font#getDefaultStyle() default style}.
     *
     * @param font  the font of the text
     * @param width the width the lines must fit, in canvas units
     */
    public TextLayout(@NotNull Font font, float width) {
        this(font, font.getDefaultStyle(), width);
    }

    /**
     * Creates a {@link TextLayout} instance.
     *
     * @param font  the font of the text
     * @param style the style the lines are measured and drawn in
     * @param width the width the lines must fit, in canvas units
     */
    public TextLayout(@NotNull Font font, @NotNull TextStyle style, float width) {
        this.font  = font;
        this.style = style;
        this.width = width;
    }

    /**
     * @return the font of the text
     */
    public @NotNull Font getFont() {
        return this.font;
    }

    /**
     * @return the style the lines are measured and drawn in
     */
    public @NotNull TextStyle getStyle() {
        return this.style;
    }

    /**
     * @return the width the lines must fit, in canvas units
     */
    public float getWidth() {
        return this.width;
    }


    /**
     * Breaks a text into lines.
     *
     * @param text the text, with line feeds ({@code \n} or {@code \r\n}) between paragraphs
     * @return the lines in order, at least one
     */
    public @NotNull List<@NotNull String> wrap(@NotNull String text) {
        List<String> lines = new ArrayList<>();

        this.breakLines(text, (start, end) -> this.font.measure(text.substring(start, end), this.style),
                        (start, end) -> lines.add(text.substring(start, end)));

        return lines;
    }

    /**
     * Breaks a styled text into lines by the rules of a plain text; the parts of a span on several lines keep its colour.
     *
     * @param text the text, with line feeds ({@code \n} or {@code \r\n}) between paragraphs
     * @return the lines in order, at least one
     */
    public @NotNull List<@NotNull StyledText> wrap(@NotNull StyledText text) {
        List<StyledText> lines = new ArrayList<>();

        this.breakLines(text.getText(), (start, end) -> text.substring(start, end).measure(this.font, this.style),
                        (start, end) -> lines.add(text.substring(start, end)));

        return lines;
    }

    private void breakLines(@NotNull String text, @NotNull RangeMeasure measure, @NotNull LineReceiver lines) {
        int start = 0;

        while (true) {
            int end = text.indexOf(LINE_FEED, start);
            int paragraphEnd = end < 0 ? text.length() : end;

            if (paragraphEnd > start && text.charAt(paragraphEnd - 1) == CARRIAGE_RETURN) {
                paragraphEnd--;
            }

            this.breakParagraph(text, start, paragraphEnd, measure, lines);

            if (end < 0) {
                return;
            }

            start = end + 1;
        }
    }

    private void breakParagraph(@NotNull String text, int start, int end, @NotNull RangeMeasure measure, @NotNull LineReceiver lines) {
        int lineStart = start;
        int lineEnd = start;
        int index = start;

        // The empty word after a space at the paragraph's end keeps that space.
        while (index <= end) {
            int wordEnd = text.indexOf(SPACE, index);

            if (wordEnd < 0 || wordEnd > end) {
                wordEnd = end;
            }

            if (lineStart == lineEnd) {
                lineStart = index;
            }

            if (measure.measure(lineStart, wordEnd) > this.width) {
                if (lineEnd > lineStart) {
                    lines.addLine(lineStart, lineEnd);
                }

                lineStart = this.breakWord(text, index, wordEnd, measure, lines);
            }

            lineEnd = wordEnd;
            index   = wordEnd + 1;
        }

        lines.addLine(lineStart, lineEnd);
    }

    /**
     * Breaks a word between characters where it is wider than the width.
     *
     * @param text    the text that holds the word
     * @param start   the index of the first character of the word
     * @param end     the index after the last character of the word
     * @param measure the measure of the text
     * @param lines   the receiver of the finished lines
     * @return the index of the first character of the last part of the word, which starts the current line
     */
    private int breakWord(@NotNull String text, int start, int end, @NotNull RangeMeasure measure, @NotNull LineReceiver lines) {
        int lineStart = start;
        int index = start;

        while (index < end) {
            int next = index + Character.charCount(text.codePointAt(index));

            if (index > lineStart && measure.measure(lineStart, next) > this.width) {
                lines.addLine(lineStart, index);
                lineStart = index;
            }

            index = next;
        }

        return lineStart;
    }

    /**
     * Breaks a text into lines and draws them from a top edge down, each aligned in the width.
     *
     * @param canvas    the canvas that draws, between its {@link Canvas#begin} and {@link Canvas#end}
     * @param text      the text
     * @param x         the left edge of the width
     * @param y         the top of the first line
     * @param alignment the horizontal alignment of each line
     * @param color     the packed {@code 0xRRGGBBAA} colour each line starts in
     * @return the height of the drawn lines
     */
    public float draw(@NotNull Canvas canvas, @NotNull String text, float x, float y, @NotNull TextAlignment alignment, int color) {
        List<String> lines = this.wrap(text);
        float top = y;

        for (String line : lines) {
            float left = switch (alignment) {
                case LEFT -> x;
                case CENTER -> x + (this.width - this.font.measure(line, this.style)) / HALF;
                case RIGHT -> x + this.width - this.font.measure(line, this.style);
            };

            this.font.draw(canvas, line, left, top, color, this.style);
            top += this.font.getLineHeight(line) * this.style.getScale();
        }

        return top - y;
    }
}
