package org.fogofwarlabs.sc4j.engine.script;

import org.jetbrains.annotations.NotNull;

/**
 * Represents a frame of the paused code that a {@link ScriptPause} lists: a call of a script function and the position it runs at. The frame
 * is valid while its pause lasts.
 */
public final class ScriptDebugFrame {
    private final @NotNull ScriptPause pause;
    private final int id;

    private final @NotNull String functionName;
    private final @NotNull String fileName;
    private final int line;
    private final int column;

    /**
     * Creates a {@link ScriptDebugFrame} instance.
     *
     * @param pause        the pause
     * @param id           the id of the frame in the debug build
     * @param functionName the name of the function, empty for an anonymous function
     * @param fileName     the file name of the script
     * @param line         the line, from 1
     * @param column       the column, from 1
     */
    ScriptDebugFrame(@NotNull ScriptPause pause, int id, @NotNull String functionName, @NotNull String fileName, int line, int column) {
        this.pause = pause;
        this.id    = id;

        this.functionName = functionName;
        this.fileName     = fileName;
        this.line         = line;
        this.column       = column;
    }

    @NotNull ScriptPause getPause() {
        return this.pause;
    }

    int getId() {
        return this.id;
    }

    /**
     * @return the name of the function, empty for an anonymous function
     */
    public @NotNull String getFunctionName() {
        return this.functionName;
    }

    /**
     * @return the file name of the script
     */
    public @NotNull String getFileName() {
        return this.fileName;
    }

    /**
     * @return the line the frame runs, from 1
     */
    public int getLine() {
        return this.line;
    }

    /**
     * @return the column the frame runs, from 1
     */
    public int getColumn() {
        return this.column;
    }
}
