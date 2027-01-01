package org.fogofwarlabs.sc4j.engine.script.console;

import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.jetbrains.annotations.NotNull;

/**
 * Represents a condition of a {@link ScriptConsole}: a script function whose result is read as a boolean.
 */
public final class ScriptConsoleCondition implements AutoCloseable {
    private final @NotNull ScriptConsole console;
    private final int id;

    /**
     * Creates a {@link ScriptConsoleCondition} instance.
     *
     * @param console the console
     * @param id      the id of the condition in the machine
     */
    ScriptConsoleCondition(@NotNull ScriptConsole console, int id) {
        this.console = console;
        this.id      = id;
    }


    /**
     * Tests the condition.
     *
     * @return {@code true} if the condition returns a truthy value, {@code false} otherwise
     * @throws ScriptException       if the condition throws, runs out of memory or budget, returns a promise or is closed
     * @throws IllegalStateException if the console is closed
     */
    public boolean test() throws ScriptException {
        return this.console.testCondition(this.id);
    }


    /**
     * Removes the condition from the machine; does nothing if the console is closed.
     */
    @Override
    public void close() {
        this.console.removeCondition(this.id);
    }
}
