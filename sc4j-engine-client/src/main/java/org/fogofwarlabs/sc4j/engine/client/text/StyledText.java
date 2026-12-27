package org.fogofwarlabs.sc4j.engine.client.text;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.Objects;

/**
 * Holds one line of text with spans in colours of their own, for example a chat line whose sender name shows in the sender's colour. The text
 * outside the spans draws in the line colour given to {@link #draw}.
 * <p>
 * A span draws in the red, green and blue of its colour at the alpha of the line colour times the alpha of its colour. The colour codes of the
 * style ({@link TextStyle#getColors}) work inside each span and inside the text between the spans, each part starting from its own colour. The
 * parts draw one after the other, without kerning between them.
 * <p>
 * A styled text is immutable.
 */
public final class StyledText {
    /**
     * The styled text without characters.
     */
    public static final @NotNull StyledText EMPTY = builder().build();

    private static final int ALPHA_MASK = 0xFF;
    private static final int NO_SPAN = -1;
    private static final int INITIAL_SPAN_CAPACITY = 2;

    /**
     * Builds {@link StyledText} instances.
     */
    public static final class Builder {
        private final @NotNull StringBuilder text;

        private int @NotNull [] spanStarts;
        private int @NotNull [] spanEnds;
        private int @NotNull [] spanColors;
        private int spanCount;

        private Builder() {
            this.text = new StringBuilder();

            this.spanStarts = new int[INITIAL_SPAN_CAPACITY];
            this.spanEnds   = new int[INITIAL_SPAN_CAPACITY];
            this.spanColors = new int[INITIAL_SPAN_CAPACITY];
            this.spanCount  = 0;
        }

        /**
         * Appends text in the line colour.
         *
         * @param text the text, without line breaks
         * @return this instance for chaining
         */
        public @NotNull Builder append(@NotNull CharSequence text) {
            this.text.append(text);

            return this;
        }

        /**
         * Appends text as a span in a colour of its own; empty text adds no span.
         *
         * @param text  the text, without line breaks
         * @param color the colour of the span, packed {@code 0xRRGGBBAA}
         * @return this instance for chaining
         */
        public @NotNull Builder append(@NotNull CharSequence text, int color) {
            if (text.isEmpty()) {
                return this;
            }

            if (this.spanCount == this.spanStarts.length) {
                this.spanStarts = Arrays.copyOf(this.spanStarts, this.spanCount * 2);
                this.spanEnds   = Arrays.copyOf(this.spanEnds, this.spanCount * 2);
                this.spanColors = Arrays.copyOf(this.spanColors, this.spanCount * 2);
            }

            this.spanStarts[this.spanCount] = this.text.length();
            this.text.append(text);
            this.spanEnds[this.spanCount]   = this.text.length();
            this.spanColors[this.spanCount] = color;
            this.spanCount++;

            return this;
        }

        /**
         * Builds a {@link StyledText} instance from the builder's values.
         *
         * @return the built {@link StyledText} instance
         */
        public @NotNull StyledText build() {
            return new StyledText(this.text.toString(), Arrays.copyOf(this.spanStarts, this.spanCount), Arrays.copyOf(this.spanEnds, this.spanCount),
                                  Arrays.copyOf(this.spanColors, this.spanCount));
        }
    }

    /**
     * Creates a {@link StyledText} instance of text in the line colour.
     *
     * @param text the text, without line breaks
     * @return the created {@link StyledText} instance
     */
    public static @NotNull StyledText of(@NotNull String text) {
        return builder().append(text).build();
    }

    /**
     * Creates a {@link Builder} instance without text.
     *
     * @return the created {@link Builder} instance
     */
    public static @NotNull Builder builder() {
        return new Builder();
    }


    private final @NotNull String text;

    private final int @NotNull [] spanStarts;
    private final int @NotNull [] spanEnds;
    private final int @NotNull [] spanColors;

    private final @NotNull String @NotNull [] parts;
    private final int @NotNull [] partSpans;

    private StyledText(@NotNull String text, int @NotNull [] spanStarts, int @NotNull [] spanEnds, int @NotNull [] spanColors) {
        int partCount = 0;
        int position = 0;

        for (int span = 0; span < spanStarts.length; span++) {
            partCount += spanStarts[span] > position ? 2 : 1;
            position = spanEnds[span];
        }

        if (text.length() > position) {
            partCount++;
        }

        this.text = text;

        this.spanStarts = spanStarts;
        this.spanEnds   = spanEnds;
        this.spanColors = spanColors;

        this.parts     = new String[partCount];
        this.partSpans = new int[partCount];

        this.splitParts();
    }

    /**
     * @return the characters of the whole line
     */
    public @NotNull String getText() {
        return this.text;
    }

    /**
     * @return the number of spans in a colour of their own, in the order they stand in the text
     */
    public int getSpanCount() {
        return this.spanStarts.length;
    }

    /**
     * Returns the index of the first character of a span.
     *
     * @param span the span, from {@code 0} to the span count exclusive
     * @return the index in the text
     * @throws IndexOutOfBoundsException if the text has no such span
     */
    public int getSpanStart(int span) {
        return this.spanStarts[span];
    }

    /**
     * Returns the index after the last character of a span.
     *
     * @param span the span, from {@code 0} to the span count exclusive
     * @return the index in the text
     * @throws IndexOutOfBoundsException if the text has no such span
     */
    public int getSpanEnd(int span) {
        return this.spanEnds[span];
    }

    /**
     * Returns the colour of a span.
     *
     * @param span the span, from {@code 0} to the span count exclusive
     * @return the colour, packed {@code 0xRRGGBBAA}
     * @throws IndexOutOfBoundsException if the text has no such span
     */
    public int getSpanColor(int span) {
        return this.spanColors[span];
    }


    /**
     * Returns a part of the line; its spans keep their colours.
     *
     * @param start the index of the first character
     * @param end   the index after the last character
     * @return the characters from the start to the end with the parts of the spans among them
     * @throws IndexOutOfBoundsException if the range does not lie in the text
     */
    public @NotNull StyledText substring(int start, int end) {
        Objects.checkFromToIndex(start, end, this.text.length());

        Builder part = builder();
        int position = start;

        for (int span = 0; span < this.spanStarts.length; span++) {
            int spanStart = Math.max(this.spanStarts[span], start);
            int spanEnd = Math.min(this.spanEnds[span], end);

            if (spanStart >= spanEnd) {
                continue;
            }

            part.append(this.text.substring(position, spanStart)).append(this.text.substring(spanStart, spanEnd), this.spanColors[span]);
            position = spanEnd;
        }

        return part.append(this.text.substring(position, end)).build();
    }

    /**
     * Measures how far the pen moves over the line in the font's {@linkplain Font#getDefaultStyle() default style}.
     *
     * @param font the font
     * @return the advance of the line in canvas units
     */
    public float measure(@NotNull Font font) {
        return this.measure(font, font.getDefaultStyle());
    }

    /**
     * Measures how far the pen moves over the line in a style.
     *
     * @param font  the font
     * @param style the style: its colour codes do not advance, its kerning and scale apply
     * @return the advance of the line in canvas units
     */
    public float measure(@NotNull Font font, @NotNull TextStyle style) {
        float advance = 0;

        for (String part : this.parts) {
            advance += font.measure(part, style);
        }

        return advance;
    }

    /**
     * Draws the line in the font's {@linkplain Font#getDefaultStyle() default style}.
     *
     * @param canvas the canvas that draws, between its {@link Canvas#begin} and {@link Canvas#end}
     * @param font   the font
     * @param x      the left edge of the pen
     * @param y      the line top
     * @param color  the line colour, packed {@code 0xRRGGBBAA}
     * @return the pen position after the line
     */
    public float draw(@NotNull Canvas canvas, @NotNull Font font, float x, float y, int color) {
        return this.draw(canvas, font, x, y, color, font.getDefaultStyle());
    }

    /**
     * Draws the line in a style: each part in turn, the text outside the spans in the line colour and each span in its own colour at the line
     * colour's alpha.
     *
     * @param canvas the canvas that draws, between its {@link Canvas#begin} and {@link Canvas#end}
     * @param font   the font
     * @param x      the left edge of the pen in canvas units
     * @param y      the line top in canvas units
     * @param color  the line colour, packed {@code 0xRRGGBBAA}
     * @param style  the style of the line
     * @return the pen position after the line
     */
    public float draw(@NotNull Canvas canvas, @NotNull Font font, float x, float y, int color, @NotNull TextStyle style) {
        float pen = x;

        for (int part = 0; part < this.parts.length; part++) {
            int span = this.partSpans[part];
            int partColor = color;

            if (span != NO_SPAN) {
                int spanColor = this.spanColors[span];

                partColor = spanColor & ~ALPHA_MASK | (spanColor & ALPHA_MASK) * (color & ALPHA_MASK) / ALPHA_MASK;
            }

            pen = font.draw(canvas, this.parts[part], pen, y, partColor, style);
        }

        return pen;
    }

    /**
     * Compares this styled text with another object.
     *
     * @param other the object
     * @return {@code true} if the object is a styled text of the same characters and spans, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof StyledText styled && styled.text.equals(this.text) && Arrays.equals(styled.spanStarts, this.spanStarts) &&
               Arrays.equals(styled.spanEnds, this.spanEnds) && Arrays.equals(styled.spanColors, this.spanColors);
    }

    /**
     * @return the hash code of the characters and spans
     */
    @Override
    public int hashCode() {
        return Objects.hash(this.text, Arrays.hashCode(this.spanStarts), Arrays.hashCode(this.spanEnds), Arrays.hashCode(this.spanColors));
    }

    /**
     * @return the characters of the whole line
     */
    @Override
    public @NotNull String toString() {
        return this.text;
    }

    /**
     * Splits the text into the parts it draws in: the text before, between and after the spans in the line colour and each span.
     */
    private void splitParts() {
        int part = 0;
        int position = 0;

        for (int span = 0; span < this.spanStarts.length; span++) {
            int start = this.spanStarts[span];

            if (start > position) {
                this.parts[part]     = this.text.substring(position, start);
                this.partSpans[part] = NO_SPAN;
                part++;
            }

            this.parts[part]     = this.text.substring(start, this.spanEnds[span]);
            this.partSpans[part] = span;
            part++;

            position = this.spanEnds[span];
        }

        if (this.text.length() > position) {
            this.parts[part]     = this.text.substring(position);
            this.partSpans[part] = NO_SPAN;
        }
    }
}
