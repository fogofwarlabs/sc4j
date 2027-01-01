package org.fogofwarlabs.sc4j.engine.script.console;

import org.fogofwarlabs.sc4j.engine.script.ScriptMachine;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Represents the promise of one call of a promise function ({@link ScriptConsoleOperation}). It is settled on the owner's thread, outside the
 * host functions of the console; only the first settling has an effect. The script jobs that depend on the promise run within the settling
 * call. If they exceed a limit, the error is sent to the clients.
 */
public final class ScriptConsolePromise {
    private final @NotNull ScriptConsole console;
    private final int id;

    private boolean settled;

    /**
     * Creates a {@link ScriptConsolePromise} instance that is not settled.
     *
     * @param console the console
     * @param id      the id of the promise in the machine
     */
    ScriptConsolePromise(@NotNull ScriptConsole console, int id) {
        this.console = console;
        this.id      = id;

        this.settled = false;
    }

    /**
     * @return {@code true} if the promise was resolved or rejected, {@code false} otherwise
     */
    public boolean isSettled() {
        return this.settled;
    }


    /**
     * Resolves the promise; does nothing if it is settled or the console is closed.
     *
     * @param value the value, a plain value of {@link ScriptMachine}, or {@code null} for {@code undefined}
     * @throws IllegalArgumentException if the value is no plain value
     * @throws IllegalStateException    if a host function of the console calls this method
     */
    public void resolve(@Nullable Object value) {
        this.settle(false, value);
    }

    /**
     * Rejects the promise with an error; does nothing if it is settled or the console is closed.
     *
     * @param message the message of the error
     * @throws IllegalStateException if a host function of the console calls this method
     */
    public void reject(@NotNull String message) {
        this.settle(true, message);
    }

    private void settle(boolean failed, @Nullable Object value) {
        if (this.settled) {
            return;
        }

        this.console.settle(this.id, failed, value);
        this.settled = true;
    }
}
