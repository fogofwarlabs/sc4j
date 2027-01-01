package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.console.ScriptConsolePromise;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * Settles a promise of script code.
 */
final class PromiseReply implements ControlReply {
    private final @NotNull ScriptInspector inspector;
    private final @NotNull ScriptConsolePromise promise;

    /**
     * Creates a {@link PromiseReply} instance.
     *
     * @param inspector the inspector whose connections run the script code
     * @param promise   the promise
     */
    PromiseReply(@NotNull ScriptInspector inspector, @NotNull ScriptConsolePromise promise) {
        this.inspector = inspector;
        this.promise   = promise;
    }

    /**
     * Returns whether the inspector has a connection. A promise does not belong to a single connection.
     *
     * @return {@code true} if the answer can still be delivered, {@code false} otherwise
     */
    @Override
    public boolean isConnected() {
        return this.inspector.isConnected();
    }


    /**
     * Answers with a result.
     * <p>
     * An empty result resolves the promise with {@code undefined}.
     *
     * @param result the result, whose values are strings, booleans, numbers or maps of such values
     */
    @Override
    public void succeed(@NotNull Map<@NotNull String, @Nullable Object> result) {
        this.promise.resolve(result.isEmpty() ? null : result);
    }

    /**
     * Answers with an error.
     *
     * @param message the message
     */
    @Override
    public void fail(@NotNull String message) {
        this.promise.reject(message);
    }

    /**
     * Answers with the exception that the condition of an advance threw.
     * <p>
     * Rejects the promise with an error that has the message of the exception.
     *
     * @param failure the exception that the condition threw
     * @param result  the result of the advance up to the exception
     */
    @Override
    public void failCondition(@NotNull ScriptException failure, @NotNull Map<@NotNull String, @Nullable Object> result) {
        this.promise.reject(String.valueOf(failure.getMessage()));
    }
}
