package org.fogofwarlabs.sc4j.base.exception;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileSystemException;
import java.nio.file.NoSuchFileException;

/**
 * Checks that the description of a failure names the reason where the system gives only the path of a file.
 */
final class FailureTextUtilsTest {
    private static final @NotNull String PATH = "files/absent.bin";
    private static final @NotNull String OTHER_PATH = "files/target.bin";
    private static final @NotNull String REASON = "The archive has no header.";

    @Test
    void describe_should_name_the_reason_of_a_failure_that_has_only_a_path() {
        Assertions.assertEquals("The file does not exist: " + PATH, FailureTextUtils.describe(new NoSuchFileException(PATH)));
        Assertions.assertEquals("The access to the file is denied: " + PATH, FailureTextUtils.describe(new AccessDeniedException(PATH)));
        Assertions.assertEquals("The file cannot be used: " + PATH, FailureTextUtils.describe(new FileSystemException(PATH)));
        Assertions.assertEquals("The file cannot be used: " + PATH + " -> " + OTHER_PATH,
                                FailureTextUtils.describe(new FileSystemException(PATH, OTHER_PATH, null)));
    }

    @Test
    void describe_should_keep_the_message_of_any_other_failure() {
        Assertions.assertEquals(PATH + ": " + REASON, FailureTextUtils.describe(new FileSystemException(PATH, null, REASON)));
        Assertions.assertEquals(REASON, FailureTextUtils.describe(new IOException(REASON)));
        Assertions.assertEquals(IOException.class.getName(), FailureTextUtils.describe(new IOException()));
    }
}
