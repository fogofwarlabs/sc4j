package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * Receives the single result or error of a {@link ControlOperation} and answers a request ({@link RequestReply}) or settles a promise of script
 * code ({@link PromiseReply}) with it.
 */
interface ControlReply {
    /**
     * @return {@code true} if the answer can still be delivered, {@code false} otherwise
     */
    boolean isConnected();


    /**
     * Answers with a result.
     *
     * @param result the result, whose values are strings, booleans, numbers or maps of such values
     */
    void succeed(@NotNull Map<@NotNull String, @Nullable Object> result);

    /**
     * Answers with an error.
     *
     * @param message the message
     */
    void fail(@NotNull String message);

    /**
     * Answers with the exception that the condition of an advance threw.
     *
     * @param failure the exception that the condition threw
     * @param result  the result of the advance up to the exception
     */
    void failCondition(@NotNull ScriptException failure, @NotNull Map<@NotNull String, @Nullable Object> result);
}
