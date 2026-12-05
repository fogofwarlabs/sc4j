package org.fogofwarlabs.sc4j.base.log;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests the level threshold, the line format and the sink registry.
 */
final class LoggingTest {
    private static final @NotNull Logger LOGGER = Logger.of(LoggingTest.class);
    /**
     * The file line of the warning that {@link #logging_drops_messages_below_threshold_and_formats_arguments} writes.
     */
    private static final @NotNull String WARNING_LINE_PATTERN = "\\d{4}-\\d\\d-\\d\\d \\d\\d:\\d\\d:\\d\\d\\.\\d{3} " +
                                                                "WARN  \\[.+] LoggingTest - shown text and \\[1, 2]";

    private final @NotNull List<@NotNull LogSink> attached;

    LoggingTest() {
        this.attached = new ArrayList<>();
    }

    @Test
    void logging_drops_messages_below_threshold_and_formats_arguments(@TempDir @NotNull Path directory) throws IOException {
        try (RollingLogFile file = RollingLogFile.open(directory)) {
            this.attach(file);
            Logging.setLevel(LogLevel.WARNING);

            LOGGER.info("hidden {0}", 1);
            LOGGER.warning("shown {0} and {1}", "text", new int[]{1, 2});
            Logging.removeSink(file);
        }

        List<String> lines = Files.readAllLines(directory.resolve(RollingLogFile.FILE_NAME), StandardCharsets.UTF_8);

        Assertions.assertEquals(1, lines.size());
        Assertions.assertTrue(lines.getFirst().matches(WARNING_LINE_PATTERN), lines.getFirst());
        Assertions.assertFalse(LOGGER.isEnabled(LogLevel.DEBUG));
    }

    @Test
    void logging_keeps_messages_without_arguments_unchanged(@TempDir @NotNull Path directory) throws IOException {
        try (RollingLogFile file = RollingLogFile.open(directory)) {
            this.attach(file);
            LOGGER.info("COMMAND: /say {0} -> ok");
            Logging.removeSink(file);
        }

        String line = Files.readAllLines(directory.resolve(RollingLogFile.FILE_NAME), StandardCharsets.UTF_8).getFirst();

        Assertions.assertTrue(line.endsWith("LoggingTest - COMMAND: /say {0} -> ok"), line);
    }

    @Test
    void sinks_receive_lines_while_attached_only() {
        List<String> lines = new ArrayList<>();
        LogSink sink = (level, line) -> lines.add(level.getTitle() + ' ' + line);

        Assertions.assertTrue(Logging.hasSink(ConsoleLogSink.INSTANCE));
        Assertions.assertFalse(Logging.hasSink(sink));

        this.attach(sink);
        Logging.addSink(sink);
        LOGGER.info("first");

        Assertions.assertTrue(Logging.removeSink(sink));
        Assertions.assertFalse(Logging.removeSink(sink));

        LOGGER.info("second");

        Assertions.assertEquals(1, lines.size());
        Assertions.assertTrue(lines.getFirst().startsWith("INFO "), lines.getFirst());
        Assertions.assertTrue(lines.getFirst().endsWith("LoggingTest - first"), lines.getFirst());
    }

    @Test
    void a_failing_sink_is_detached_and_the_others_go_on() {
        List<String> lines = new ArrayList<>();
        LogSink failing = (level, line) -> {
            throw Exceptions.newIOException("disk full");
        };
        LogSink working = (level, line) -> lines.add(line);

        this.attach(failing);
        this.attach(working);
        LOGGER.info("first");
        LOGGER.info("second");

        Assertions.assertFalse(Logging.hasSink(failing));
        Assertions.assertTrue(Logging.hasSink(working));
        Assertions.assertEquals(2, lines.size());
    }

    private void attach(@NotNull LogSink sink) {
        this.attached.add(sink);
        Logging.addSink(sink);
    }


    @AfterEach
    void restore() {
        for (LogSink sink : this.attached) {
            Logging.removeSink(sink);
        }

        Logging.setLevel(LogLevel.INFO);
    }
}
