package org.fogofwarlabs.sc4j.engine.script.inspector;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the message order, the limits and the end of {@link InspectorOutput}.
 */
final class InspectorOutputTest {
    private static @NotNull InspectorOutput createOutput() {
        return new InspectorOutput(count -> "dropped " + count);
    }

    private static @NotNull List<String> drain(@NotNull InspectorOutput output) throws InterruptedException {
        List<String> messages = new ArrayList<>();

        output.end();

        while (!output.isFinished()) {
            messages.add(output.poll(0));
        }

        return messages;
    }


    @Test
    void messages_and_log_lines_keep_their_order() throws InterruptedException {
        InspectorOutput output = createOutput();

        output.add("answer 1");
        output.addLogLine("line 1");
        output.add("answer 2");
        output.addLogLine("line 2");

        Assertions.assertEquals(List.of("answer 1", "line 1", "answer 2", "line 2"), drain(output));
    }

    @Test
    void dropped_log_lines_are_replaced_by_one_line_with_their_count() throws InterruptedException {
        InspectorOutput output = createOutput();

        output.add("answer 1");
        output.addLogLine("line 0");
        output.add("answer 2");

        for (int index = 1; index < InspectorOutput.LOG_LINE_LIMIT + 3; index++) {
            output.addLogLine("line " + index);
        }

        List<String> messages = drain(output);

        Assertions.assertEquals(List.of("answer 1", "dropped 3", "answer 2", "line 3"), messages.subList(0, 4));
        Assertions.assertEquals("line " + (InspectorOutput.LOG_LINE_LIMIT + 2), messages.getLast());
        Assertions.assertEquals(InspectorOutput.LOG_LINE_LIMIT + 3, messages.size());
    }

    @Test
    void log_lines_dropped_after_the_count_line_get_a_new_count_line() throws InterruptedException {
        InspectorOutput output = createOutput();

        for (int index = 0; index < InspectorOutput.LOG_LINE_LIMIT + 2; index++) {
            output.addLogLine("line " + index);
        }

        Assertions.assertEquals("dropped 2", output.poll(0));

        output.addLogLine("last");

        Assertions.assertEquals("dropped 1", output.poll(0));
        Assertions.assertEquals("line 3", output.poll(0));
    }

    @Test
    void add_should_return_false_when_the_message_limit_is_reached() {
        InspectorOutput output = createOutput();

        for (int index = 0; index < InspectorOutput.MESSAGE_LIMIT; index++) {
            Assertions.assertTrue(output.add("answer"));
        }

        Assertions.assertFalse(output.add("answer"));
    }

    @Test
    void messages_after_the_end_are_ignored() throws InterruptedException {
        InspectorOutput output = createOutput();

        output.add("answer");
        output.end();
        output.addLogLine("line");

        Assertions.assertTrue(output.add("late answer"));
        Assertions.assertEquals(List.of("answer"), drain(output));
        Assertions.assertNull(output.poll(0));
    }
}
