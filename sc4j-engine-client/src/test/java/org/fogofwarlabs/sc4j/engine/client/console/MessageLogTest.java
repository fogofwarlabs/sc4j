package org.fogofwarlabs.sc4j.engine.client.console;

import org.fogofwarlabs.sc4j.engine.client.text.StyledText;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests that the message log keeps the latest lines and counts their ages.
 */
final class MessageLogTest {
    private static final int MAXIMUM_LINES = 2;
    private static final long ELAPSED_MILLIS = 300;

    @Test
    void add_line_should_keep_the_latest_lines_with_their_ages() {
        MessageLog log = new MessageLog(MAXIMUM_LINES);

        log.addLine("first");
        log.update(ELAPSED_MILLIS);
        log.addLine("second");
        log.update(ELAPSED_MILLIS);

        Assertions.assertEquals(List.of("first", "second"), log.getTexts());
        Assertions.assertEquals(2 * ELAPSED_MILLIS, log.getAge(0));
        Assertions.assertEquals(ELAPSED_MILLIS, log.getAge(1));

        log.addLine("third");

        Assertions.assertEquals(List.of("second", "third"), log.getTexts(), "the oldest line drops out");
        Assertions.assertEquals(MAXIMUM_LINES, log.getLineCount());
        Assertions.assertEquals(StyledText.of("third"), log.getLine(1));
        Assertions.assertEquals(ELAPSED_MILLIS, log.getAge(0), "a kept line keeps its age");
        Assertions.assertEquals(0, log.getAge(1));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> log.getAge(MAXIMUM_LINES));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new MessageLog(0));
    }
}
