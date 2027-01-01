package org.fogofwarlabs.sc4j.base.exception;

import org.jetbrains.annotations.NotNull;

import java.nio.file.AccessDeniedException;
import java.nio.file.FileSystemException;
import java.nio.file.NoSuchFileException;

/**
 * Describes the reasons of failures in texts for the user or an external program.
 */
public final class FailureTextUtils {
    /**
     * Describes the reason of a failure. The message of a {@link FileSystemException} without a reason is only the path of the file; its text is the
     * reason that its type gives, followed by the path. The text of any other failure is its message.
     *
     * @param failure the failure
     * @return the text, or the class name of a failure without a message
     */
    public static @NotNull String describe(@NotNull Throwable failure) {
        String message = failure.getMessage();

        if (message == null) {
            return failure.getClass().getName();
        }

        if (failure instanceof FileSystemException file && file.getReason() == null) {
            return getFileReason(file) + ": " + message;
        }

        return message;
    }

    private static @NotNull String getFileReason(@NotNull FileSystemException failure) {
        if (failure instanceof NoSuchFileException) {
            return "The file does not exist";
        }

        return failure instanceof AccessDeniedException ? "The access to the file is denied" : "The file cannot be used";
    }

    private FailureTextUtils() {
    }
}
