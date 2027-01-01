package org.fogofwarlabs.sc4j.engine.client.text;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests that a styled text keeps its spans and draws its parts one after the other, each span in its own colour at the line's alpha.
 */
final class StyledTextTest {
    private static final float ADVANCE = 5;
    private static final int NAME_COLOR = 0x20C02080;
    private static final int LINE_COLOR = 0xFFFFFF40;
    private static final int FADED_NAME_COLOR = 0x20C02020;
    private static final int OTHER_COLOR = 0x0000FFFF;

    /**
     * Records the parts a font draws as text, pen position and colour; every character advances the pen by {@value #ADVANCE}.
     */
    private static final class RecordingFont {
        private final @NotNull List<String> parts;

        private final @NotNull Font font;

        private RecordingFont() {
            this.parts = new ArrayList<>();

            this.font = (Font) Proxy.newProxyInstance(Font.class.getClassLoader(), new Class<?>[]{Font.class}, (proxy, method, arguments) -> {
                if (method.isDefault()) {
                    return InvocationHandler.invokeDefault(proxy, method, arguments);
                }

                return switch (method.getName()) {
                    case "getDefaultStyle" -> TextStyle.DEFAULT;
                    case "measure" -> ((CharSequence) arguments[0]).length() * ADVANCE;
                    case "draw" -> {
                        CharSequence text = (CharSequence) arguments[1];
                        float x = (Float) arguments[2];

                        this.parts.add(text + "@" + x + "#" + Integer.toHexString((Integer) arguments[4]));

                        yield x + text.length() * ADVANCE;
                    }
                    default -> 0;
                };
            });
        }
    }

    private static @NotNull Canvas createCanvas() {
        return (Canvas) Proxy.newProxyInstance(Canvas.class.getClassLoader(), new Class<?>[]{Canvas.class}, (proxy, method, arguments) -> null);
    }

    @Test
    void builder_should_keep_the_spans_in_their_colours_and_drop_empty_ones() {
        StyledText line = new StyledText.Builder().append("Ann", NAME_COLOR).append(": hi").append("", OTHER_COLOR).append("!", OTHER_COLOR).build();

        Assertions.assertEquals("Ann: hi!", line.getText());
        Assertions.assertEquals("Ann: hi!", line.toString());
        Assertions.assertEquals(2, line.getSpanCount(), "an empty span is dropped");
        Assertions.assertEquals(0, line.getSpanStart(0));
        Assertions.assertEquals(3, line.getSpanEnd(0));
        Assertions.assertEquals(NAME_COLOR, line.getSpanColor(0));
        Assertions.assertEquals(7, line.getSpanStart(1));
        Assertions.assertEquals(8, line.getSpanEnd(1));
        Assertions.assertEquals(new StyledText.Builder().append("Ann", NAME_COLOR).append(": hi").append("!", OTHER_COLOR).build(), line);
        Assertions.assertNotEquals(StyledText.of("Ann: hi!"), line);
        Assertions.assertEquals(0, StyledText.of("plain").getSpanCount());
        Assertions.assertEquals("", StyledText.EMPTY.getText());
    }

    @Test
    void draw_should_draw_the_parts_in_turn_with_the_spans_at_the_line_alpha() {
        RecordingFont recording = new RecordingFont();
        StyledText line = new StyledText.Builder().append("[").append("Ann", NAME_COLOR).append("] hi").build();

        float end = line.draw(createCanvas(), recording.font, 10, 0, LINE_COLOR);

        Assertions.assertEquals(List.of("[@10.0#" + Integer.toHexString(LINE_COLOR),
                                        "Ann@15.0#" + Integer.toHexString(FADED_NAME_COLOR),
                                        "] hi@30.0#" + Integer.toHexString(LINE_COLOR)),
                                recording.parts);
        Assertions.assertEquals(10 + line.getText().length() * ADVANCE, end);
        Assertions.assertEquals(line.getText().length() * ADVANCE, line.measure(recording.font));
        Assertions.assertEquals(0, StyledText.EMPTY.measure(recording.font));
    }

    @Test
    void substring_should_keep_the_colours_of_the_spans_in_the_range() {
        StyledText line = new StyledText.Builder().append("Ann", NAME_COLOR).append(" and ").append("Bob", OTHER_COLOR).build();

        Assertions.assertEquals(new StyledText.Builder().append("nn", NAME_COLOR).append(" and ").append("B", OTHER_COLOR).build(),
                                line.substring(1, 9));
        Assertions.assertEquals(StyledText.of("and"), line.substring(4, 7));
        Assertions.assertEquals(StyledText.EMPTY, line.substring(4, 4));
        Assertions.assertEquals(line, line.substring(0, line.getText().length()));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> line.substring(0, line.getText().length() + 1));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> line.substring(2, 1));
    }
}
