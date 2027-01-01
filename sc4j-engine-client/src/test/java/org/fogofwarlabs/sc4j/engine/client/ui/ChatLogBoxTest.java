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
 * Tests that a chat log keeps the colours of the spans of a line over its wrapped rows and drops its oldest lines.
 */
final class ChatLogBoxTest {
    private static final int MAXIMUM_LINES = 2;
    private static final int LINE_HEIGHT = 10;
    private static final int CHARACTER_WIDTH = 10;
    private static final int CANVAS_SIZE = 100;
    private static final int TEXT_COLOR = 0x102030FF;
    private static final int NAME_COLOR = 0x20C020FF;

    /**
     * Keeps every drawn text with its colour and measures each character as one width.
     */
    private static final class RecordingFont implements Font {
        private final @NotNull List<@NotNull String> texts;
        private final @NotNull List<@NotNull Integer> colors;

        private RecordingFont() {
            this.texts  = new ArrayList<>();
            this.colors = new ArrayList<>();
        }

        /**
         * @return the distance between the tops of two lines in font units (times the style's scale on the canvas)
         */
        @Override
        public int getLineHeight() {
            return LINE_HEIGHT;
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
            this.texts.add(text.toString());
            this.colors.add(color);

            return x + this.measure(text, style);
        }
    }

    @Test
    void draw_should_keep_the_span_colours_in_wrapped_rows() {
        RecordingFont font = new RecordingFont();
        UiLayer layer = new UiLayer("chat", new Theme.Builder().set(Widget.FONT, font).set(ChatLogBox.TEXT_INSET, 0f).build(), false);
        ChatLogBox log = new ChatLogBox(MAXIMUM_LINES);
        ImageCanvas canvas = new ImageCanvas(CANVAS_SIZE, CANVAS_SIZE);

        log.setBounds(0, 0, 6 * CHARACTER_WIDTH, CANVAS_SIZE);
        log.addLine("dropped", TEXT_COLOR);
        log.addLine("plain", TEXT_COLOR);
        log.addLine(new StyledText.Builder().append("host", NAME_COLOR).append(": hello").build(), TEXT_COLOR);
        layer.add(log);
        canvas.begin(CANVAS_SIZE, CANVAS_SIZE);
        layer.draw(canvas);
        canvas.end();

        Assertions.assertEquals(List.of("plain", "host: hello"), log.getTexts());
        Assertions.assertEquals(List.of("plain", "host", ":", "hello"), font.texts.stream().map(String::strip).toList());
        Assertions.assertEquals(List.of(TEXT_COLOR, NAME_COLOR, TEXT_COLOR, TEXT_COLOR), font.colors);
    }
}
