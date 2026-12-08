package org.fogofwarlabs.sc4j.engine.script;

import org.jetbrains.annotations.NotNull;

/**
 * Represents the outcome of code that a {@link ScriptDebugger} ran: the value it returned or the value it threw.
 */
public final class ScriptDebugResult {
    private final @NotNull ScriptDebugValue value;
    private final boolean thrown;

    /**
     * Creates a {@link ScriptDebugResult} instance.
     *
     * @param value  the returned or thrown value
     * @param thrown {@code true} if the code threw the value
     */
    ScriptDebugResult(@NotNull ScriptDebugValue value, boolean thrown) {
        this.value  = value;
        this.thrown = thrown;
    }

    /**
     * @return the value the code returned, or the value it threw
     */
    public @NotNull ScriptDebugValue getValue() {
        return this.value;
    }

    /**
     * @return {@code true} if the code threw the value, {@code false} otherwise
     */
    public boolean isThrown() {
        return this.thrown;
    }
}
