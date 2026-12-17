package org.fogofwarlabs.sc4j.engine.script;

import org.jetbrains.annotations.NotNull;

/**
 * Represents a breakpoint of a {@link ScriptDebugger}: a line of a script file, at which the code pauses when it starts to run the line.
 */
public final class ScriptBreakpoint {
    private final int id;
    private final @NotNull String fileName;
    private final int line;

    /**
     * Creates a {@link ScriptBreakpoint} instance.
     *
     * @param id       the id of the breakpoint in the debug build
     * @param fileName the file name of the script
     * @param line     the line, from 1
     */
    ScriptBreakpoint(int id, @NotNull String fileName, int line) {
        this.id       = id;
        this.fileName = fileName;
        this.line     = line;
    }

    int getId() {
        return this.id;
    }

    /**
     * @return the file name of the script, as the machine evaluated it
     */
    public @NotNull String getFileName() {
        return this.fileName;
    }

    /**
     * @return the line, from 1
     */
    public int getLine() {
        return this.line;
    }
}
