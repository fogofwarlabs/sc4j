package org.fogofwarlabs.sc4j.engine.script;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;

/**
 * Represents the first problem that the compiler found in global code ({@link ScriptMachine#checkSyntax}): a {@code SyntaxError} with its file
 * name, line and column, or another error that the compiler threw without a position, such as a {@code RangeError} for code nested too deep.
 */
public final class ScriptSyntaxProblem {
    /**
     * The line and column of a problem without a position.
     */
    public static final int NO_POSITION = -1;

    /**
     * The start of the first line of a compile error's stack, followed by the file name, its line and its column, each after a colon.
     */
    private static final @NotNull String POSITION_PREFIX = "    at ";
    private static final char POSITION_SEPARATOR = ':';
    private static final char LINE_END = '\n';
    private static final int MAXIMUM_POSITION_DIGITS = 9;

    /**
     * Creates a {@link ScriptSyntaxProblem} instance from a thrown compile error, whose stack starts with the position of the error in the code:
     * its line and its column in UTF-8 bytes from 1, which becomes a column in characters.
     *
     * @param errorName the name of the error
     * @param message   the message of the error
     * @param stack     the stack of the error, or {@code null} if it has none
     * @param fileName  the file name of the code
     * @param source    the code
     * @return the created {@link ScriptSyntaxProblem} instance
     */
    static @NotNull ScriptSyntaxProblem create(@NotNull String errorName, @NotNull String message, @Nullable String stack,
                                               @NotNull String fileName, @NotNull String source) {
        String prefix = POSITION_PREFIX + fileName + POSITION_SEPARATOR;

        if (stack == null || !stack.startsWith(prefix)) {
            return new ScriptSyntaxProblem(fileName, errorName, message, NO_POSITION, NO_POSITION);
        }

        int end = stack.indexOf(LINE_END);
        String position = stack.substring(prefix.length(), end < 0 ? stack.length() : end);
        int separator = position.indexOf(POSITION_SEPARATOR);
        int line = separator < 0 ? NO_POSITION : parsePosition(position.substring(0, separator));
        int byteColumn = separator < 0 ? NO_POSITION : parsePosition(position.substring(separator + 1));

        if (line == NO_POSITION || byteColumn == NO_POSITION) {
            return new ScriptSyntaxProblem(fileName, errorName, message, NO_POSITION, NO_POSITION);
        }

        return new ScriptSyntaxProblem(fileName, errorName, message, line, toCharacterColumn(source, line, byteColumn));
    }

    /**
     * @param text the text
     * @return the positive number of the text, or {@link #NO_POSITION} if the text is no positive number of at most
     *         {@value #MAXIMUM_POSITION_DIGITS} digits
     */
    private static int parsePosition(@NotNull String text) {
        if (text.isEmpty() || text.length() > MAXIMUM_POSITION_DIGITS || !text.chars().allMatch(Character::isDigit)) {
            return NO_POSITION;
        }

        int position = Integer.parseInt(text);

        return position > 0 ? position : NO_POSITION;
    }

    /**
     * Converts a column in UTF-8 bytes from 1 to a column in characters from 1 on a line from 1 of the code; lines end with a line feed.
     */
    private static int toCharacterColumn(@NotNull String source, int line, int byteColumn) {
        int start = 0;

        for (int index = 1; index < line; index++) {
            int next = source.indexOf(LINE_END, start);

            if (next < 0) {
                return byteColumn;
            }

            start = next + 1;
        }

        int end = source.indexOf(LINE_END, start);
        byte[] lineBytes = source.substring(start, end < 0 ? source.length() : end).getBytes(StandardCharsets.UTF_8);

        return new String(lineBytes, 0, Math.min(byteColumn - 1, lineBytes.length), StandardCharsets.UTF_8).length() + 1;
    }


    private final @NotNull String fileName;

    private final @NotNull String errorName;
    private final @NotNull String message;

    private final int line;
    private final int column;

    private ScriptSyntaxProblem(@NotNull String fileName, @NotNull String errorName, @NotNull String message, int line, int column) {
        this.fileName = fileName;

        this.errorName = errorName;
        this.message   = message;

        this.line   = line;
        this.column = column;
    }

    /**
     * @return the file name of the checked code
     */
    public @NotNull String getFileName() {
        return this.fileName;
    }

    /**
     * @return the name of the error, such as {@code SyntaxError}
     */
    public @NotNull String getErrorName() {
        return this.errorName;
    }

    /**
     * @return the message of the error, without its name
     */
    public @NotNull String getMessage() {
        return this.message;
    }

    /**
     * @return the line of the problem from 1, or {@link #NO_POSITION} if the problem has no position
     */
    public int getLine() {
        return this.line;
    }

    /**
     * @return the column of the problem from 1 in characters of its line, or {@link #NO_POSITION} if the problem has no position
     */
    public int getColumn() {
        return this.column;
    }
}
