package org.fogofwarlabs.sc4j.engine.script;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Represents a frame of a script stack ({@link ScriptException#findScriptStack()}) that has a position in a file: its function, the file, the
 * line and the column.
 */
public final class ScriptStackFrame {
    /**
     * The start of a frame, followed by {@code name (file:line:column)}, or by {@code file:line:column} for a frame without a function.
     */
    private static final @NotNull String FRAME_PREFIX = "at ";
    private static final char NAME_END = ' ';
    private static final char POSITION_START = '(';
    private static final char POSITION_END = ')';
    private static final char POSITION_SEPARATOR = ':';

    /**
     * Reads the frames of a script stack. A line that is no frame, such as the message of an error, and a frame without a position, such as the
     * one of a native function, are skipped.
     *
     * @param stack the text of the stack, one frame per line
     * @return the frames in the order of the text, the innermost first
     */
    public static @NotNull List<@NotNull ScriptStackFrame> parse(@NotNull String stack) {
        List<ScriptStackFrame> frames = new ArrayList<>();

        for (String line : stack.split("\n")) {
            ScriptStackFrame frame = parseLine(line.strip());

            if (frame != null) {
                frames.add(frame);
            }
        }

        return frames;
    }

    /**
     * Reads the frame of a line without its indentation.
     *
     * @return the frame, or {@code null} if the line is no frame with a position
     */
    private static @Nullable ScriptStackFrame parseLine(@NotNull String line) {
        if (!line.startsWith(FRAME_PREFIX)) {
            return null;
        }

        String functionName = null;
        String position = line.substring(FRAME_PREFIX.length());
        int positionStart = findPositionStart(position);

        if (positionStart > 0 && position.charAt(positionStart - 1) == NAME_END) {
            functionName = position.substring(0, positionStart - 1);
            position     = position.substring(positionStart + 1, position.length() - 1);
        }

        int columnSeparator = position.lastIndexOf(POSITION_SEPARATOR);
        int lineSeparator = position.lastIndexOf(POSITION_SEPARATOR, columnSeparator - 1);

        if (lineSeparator <= 0) {
            return null;
        }

        try {
            int lineNumber = Integer.parseInt(position.substring(lineSeparator + 1, columnSeparator));
            int columnNumber = Integer.parseInt(position.substring(columnSeparator + 1));

            return new ScriptStackFrame(functionName, position.substring(0, lineSeparator), lineNumber, columnNumber);
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    /**
     * Finds the parenthesis that opens the position at the end of a frame. The name of the file may hold pairs of parentheses.
     *
     * @return the index of the parenthesis, or {@code -1} if the frame does not end with a position in parentheses
     */
    private static int findPositionStart(@NotNull String frame) {
        int depth = 0;

        for (int index = frame.length() - 1; index >= 0; index--) {
            char character = frame.charAt(index);

            if (character == POSITION_END) {
                depth++;
            } else if (character == POSITION_START) {
                depth--;
            }

            if (depth == 0) {
                return character == POSITION_START ? index : -1;
            }
        }

        return -1;
    }


    private final @Nullable String functionName;

    private final @NotNull String fileName;
    private final int line;
    private final int column;

    private ScriptStackFrame(@Nullable String functionName, @NotNull String fileName, int line, int column) {
        this.functionName = functionName;

        this.fileName = fileName;
        this.line     = line;
        this.column   = column;
    }

    /**
     * @return the name of the function, {@code <anonymous>} for a function without a name, or {@code null} for a frame that names no function, such as the position of a syntax error
     */
    public @Nullable String findFunctionName() {
        return this.functionName;
    }

    /**
     * @return the name of the file
     */
    public @NotNull String getFileName() {
        return this.fileName;
    }

    /**
     * @return the line in the file, from {@code 1}
     */
    public int getLine() {
        return this.line;
    }

    /**
     * @return the column in the line, from {@code 1}
     */
    public int getColumn() {
        return this.column;
    }
}
