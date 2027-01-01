package org.fogofwarlabs.sc4j.runtime.link.prompt;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.permission.PermissionKind;
import org.fogofwarlabs.sc4j.base.prompt.FileChoice;
import org.fogofwarlabs.sc4j.base.prompt.FileChoiceKind;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Encodes the questions and answers of the prompt service on the launcher link:
 * {@snippet lang = "text":
 * request      = question:text, then for PERMISSIONS permissions
 *                                    for FILES       kind:text, extensions:list of text, start folder:optional text, file name:optional text
 *                                    for WEBSITE     address:text
 * answer       = permissions for PERMISSIONS and FILES, opened:boolean for WEBSITE
 * permissions  = count:int, count times kind:text, location:optional text
 *}
 * A text is its length in bytes as an int and its UTF-8 bytes; an optional text is a boolean and, if {@code true}, the text.
 */
final class UserPromptCodecUtils {
    /**
     * Lists the questions.
     */
    enum Question {
        PERMISSIONS,
        FILES,
        WEBSITE
    }

    /**
     * Writes the body of a payload.
     */
    @FunctionalInterface
    private interface Body {
        void write(@NotNull DataOutputStream output) throws IOException;
    }

    /**
     * Encodes the question for permissions.
     *
     * @param permissions the permissions
     * @return the payload
     */
    static byte @NotNull [] encodePermissionQuestion(@NotNull List<@NotNull Permission> permissions) {
        return encode(output -> {
            writeText(output, Question.PERMISSIONS.name());
            writePermissions(output, permissions);
        });
    }

    /**
     * Encodes the question for files or a folder.
     *
     * @param kind   what is picked
     * @param choice what the window offers
     * @return the payload
     */
    static byte @NotNull [] encodeFileQuestion(@NotNull FileChoiceKind kind, @NotNull FileChoice choice) {
        return encode(output -> {
            writeText(output, Question.FILES.name());
            writeText(output, kind.name());
            output.writeInt(choice.getExtensions().size());

            for (String extension : choice.getExtensions()) {
                writeText(output, extension);
            }

            writeOptionalText(output, choice.findStartFolder());
            writeOptionalText(output, choice.findFileName());
        });
    }

    /**
     * Encodes the question whether a web address may be opened.
     *
     * @param address the address
     * @return the payload
     */
    static byte @NotNull [] encodeWebsiteQuestion(@NotNull String address) {
        return encode(output -> {
            writeText(output, Question.WEBSITE.name());
            writeText(output, address);
        });
    }

    /**
     * Encodes the answer to a question for permissions, files or a folder.
     *
     * @param permissions the allowed permissions
     * @return the payload
     */
    static byte @NotNull [] encodePermissions(@NotNull List<@NotNull Permission> permissions) {
        return encode(output -> writePermissions(output, permissions));
    }

    /**
     * Encodes the answer to the question for a web address.
     *
     * @param opened whether the address was opened
     * @return the payload
     */
    static byte @NotNull [] encodeOpened(boolean opened) {
        return encode(output -> output.writeBoolean(opened));
    }

    /**
     * Decodes the answer to a question for permissions, files or a folder.
     *
     * @param payload the payload
     * @return the allowed permissions
     * @throws IOException if the payload is not an encoded answer
     */
    static @NotNull List<@NotNull Permission> decodePermissions(byte @NotNull [] payload) throws IOException {
        try (DataInputStream input = openPayload(payload)) {
            List<Permission> permissions = readPermissions(input);

            checkEnd(input);

            return permissions;
        }
    }

    /**
     * Decodes the answer to the question for a web address.
     *
     * @param payload the payload
     * @return {@code true} if the address was opened, {@code false} otherwise
     * @throws IOException if the payload is not an encoded answer
     */
    static boolean decodeOpened(byte @NotNull [] payload) throws IOException {
        try (DataInputStream input = openPayload(payload)) {
            boolean opened = input.readBoolean();

            checkEnd(input);

            return opened;
        }
    }

    /**
     * Opens a payload for the read methods of this class.
     *
     * @param payload the payload
     * @return the input over the payload
     */
    static @NotNull DataInputStream openPayload(byte @NotNull [] payload) {
        return new DataInputStream(new ByteArrayInputStream(payload));
    }

    /**
     * Reads the name of an enum constant.
     *
     * @param <E>   the type of the enum
     * @param input the payload
     * @param type  the enum
     * @return the constant
     * @throws IOException if the payload names no constant of the enum
     */
    static <E extends Enum<E>> @NotNull E readEnum(@NotNull DataInputStream input, @NotNull Class<E> type) throws IOException {
        String name = readText(input);

        try {
            return Enum.valueOf(type, name);
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "Unknown {0}: {1}", type.getSimpleName(), name);
        }
    }

    /**
     * Reads permissions.
     *
     * @param input the payload
     * @return the permissions
     * @throws IOException if the payload holds no permissions
     */
    static @NotNull List<@NotNull Permission> readPermissions(@NotNull DataInputStream input) throws IOException {
        int count = readCount(input);
        List<Permission> permissions = new ArrayList<>(count);

        for (int index = 0; index < count; index++) {
            PermissionKind kind = readEnum(input, PermissionKind.class);
            String location = readOptionalText(input);

            try {
                permissions.add(Permission.of(kind, location));
            } catch (IllegalArgumentException exception) {
                throw Exceptions.newIOException(exception, "Invalid permission: {0}", exception.getMessage());
            }
        }

        return permissions;
    }

    /**
     * Reads what a file window offers.
     *
     * @param input the payload
     * @return what the window offers
     * @throws IOException if the payload holds no file choice
     */
    static @NotNull FileChoice readFileChoice(@NotNull DataInputStream input) throws IOException {
        FileChoice.Builder builder = new FileChoice.Builder();
        int count = readCount(input);

        try {
            for (int index = 0; index < count; index++) {
                builder.addExtension(readText(input));
            }

            return builder.setStartFolder(readOptionalText(input)).setFileName(readOptionalText(input)).build();
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "Invalid file choice: {0}", exception.getMessage());
        }
    }

    /**
     * Reads a text.
     *
     * @param input the payload
     * @return the text
     * @throws IOException if the payload holds no text
     */
    static @NotNull String readText(@NotNull DataInputStream input) throws IOException {
        int length = input.readInt();

        if (length < 0 || length > input.available()) {
            throw Exceptions.newIOException("Invalid text length: {0}", length);
        }

        return new String(input.readNBytes(length), StandardCharsets.UTF_8);
    }

    /**
     * Checks that the whole payload is read.
     *
     * @param input the payload
     * @throws IOException if bytes are left
     */
    static void checkEnd(@NotNull DataInputStream input) throws IOException {
        if (input.available() > 0) {
            throw Exceptions.newIOException("{0} bytes after the end", input.available());
        }
    }

    private static int readCount(@NotNull DataInputStream input) throws IOException {
        int count = input.readInt();

        if (count < 0 || count > input.available()) {
            throw Exceptions.newIOException("Invalid count: {0}", count);
        }

        return count;
    }

    private static @Nullable String readOptionalText(@NotNull DataInputStream input) throws IOException {
        return input.readBoolean() ? readText(input) : null;
    }

    private static void writePermissions(@NotNull DataOutputStream output, @NotNull List<@NotNull Permission> permissions) throws IOException {
        output.writeInt(permissions.size());

        for (Permission permission : permissions) {
            writeText(output, permission.getKind().name());
            writeOptionalText(output, permission.findLocation());
        }
    }

    private static void writeOptionalText(@NotNull DataOutputStream output, @Nullable String text) throws IOException {
        output.writeBoolean(text != null);

        if (text != null) {
            writeText(output, text);
        }
    }

    private static void writeText(@NotNull DataOutputStream output, @NotNull String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);

        output.writeInt(bytes.length);
        output.write(bytes);
    }

    private static byte @NotNull [] encode(@NotNull Body body) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        try (DataOutputStream output = new DataOutputStream(bytes)) {
            body.write(output);
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }

        return bytes.toByteArray();
    }


    private UserPromptCodecUtils() {
    }
}
