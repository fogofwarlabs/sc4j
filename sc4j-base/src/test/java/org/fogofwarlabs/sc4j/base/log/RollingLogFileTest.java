package org.fogofwarlabs.sc4j.base.log;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Tests that the rolling log file rolls by size and keeps the configured number of files.
 */
final class RollingLogFileTest {
    /**
     * The rolling file of the test, its kept file count and its size limit in bytes.
     */
    private static final @NotNull String ROLLING_FILE_NAME = "test.log";
    private static final int ROLLING_FILE_COUNT = 3;
    private static final int ROLLING_SIZE_LIMIT = 100;

    private static final int LINE_COUNT = 20;

    /**
     * The character counts of a line of one-byte characters and of a line of three-byte characters; the UTF-8 bytes of both lines, unlike
     * their characters, take the file over the size limit.
     */
    private static final int ONE_BYTE_LINE_LENGTH = 50;
    private static final int THREE_BYTE_LINE_LENGTH = 30;

    @Test
    void write_should_roll_files_by_size_and_keep_configured_count(@TempDir @NotNull Path directory) throws IOException {
        try (RollingLogFile file = new RollingLogFile(directory, ROLLING_FILE_NAME, ROLLING_FILE_COUNT, ROLLING_SIZE_LIMIT)) {
            for (int line = 0; line < LINE_COUNT; line++) {
                file.write(LogLevel.INFO, "line " + line + " " + "x".repeat(40));
            }
        }

        Assertions.assertTrue(Files.exists(directory.resolve(ROLLING_FILE_NAME)));
        Assertions.assertTrue(Files.exists(directory.resolve("test.1.log")));
        Assertions.assertTrue(Files.exists(directory.resolve("test.2.log")));
        Assertions.assertFalse(Files.exists(directory.resolve("test.3.log")));
        Assertions.assertTrue(Files.size(directory.resolve(ROLLING_FILE_NAME)) <= ROLLING_SIZE_LIMIT);
    }

    @Test
    void write_should_roll_files_by_the_utf_8_bytes_of_a_line(@TempDir @NotNull Path directory) throws IOException {
        try (RollingLogFile file = new RollingLogFile(directory, ROLLING_FILE_NAME, ROLLING_FILE_COUNT, ROLLING_SIZE_LIMIT)) {
            file.write(LogLevel.INFO, "x".repeat(ONE_BYTE_LINE_LENGTH));
            file.write(LogLevel.INFO, "가".repeat(THREE_BYTE_LINE_LENGTH));
        }

        Assertions.assertTrue(Files.exists(directory.resolve("test.1.log")));
        Assertions.assertTrue(Files.size(directory.resolve(ROLLING_FILE_NAME)) <= ROLLING_SIZE_LIMIT);
    }
}
