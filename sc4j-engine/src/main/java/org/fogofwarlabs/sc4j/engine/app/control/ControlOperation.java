package org.fogofwarlabs.sc4j.engine.app.control;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * Represents an operation of a request or of script code, such as an advance, a press or a picture. {@link ControlOperations} starts it and calls
 * {@link #endFrame} at the end of each frame until the operation is done.
 */
abstract class ControlOperation {
    private final @NotNull ControlReply reply;

    private boolean done;

    /**
     * Creates a {@link ControlOperation} instance that is not started.
     *
     * @param reply the reply that receives the result
     */
    protected ControlOperation(@NotNull ControlReply reply) {
        this.reply = reply;

        this.done = false;
    }

    /**
     * @return the reply that receives the result
     */
    protected final @NotNull ControlReply getReply() {
        return this.reply;
    }

    /**
     * @return {@code true} if the operation is done, {@code false} otherwise
     */
    final boolean isDone() {
        return this.done;
    }

    /**
     * Returns whether the operation can advance the game. Such an operation does not start while a stopped advance is not done yet. The default is
     * {@code false}.
     *
     * @return {@code true} if the operation can advance the game, {@code false} otherwise
     */
    boolean isAdvancing() {
        return false;
    }

    /**
     * Returns whether the start of the operation cancels the pending operations that were added before it. The default is {@code false}.
     *
     * @return {@code true} if the start cancels the pending operations, {@code false} otherwise
     */
    boolean isCancelling() {
        return false;
    }

    /**
     * Returns whether the operation requires a drawn frame. The default is {@code false}.
     *
     * @return {@code true} if the frame must be drawn, {@code false} otherwise
     */
    boolean isDrawRequired() {
        return false;
    }


    /**
     * Starts the operation. Called on the client thread while no script code runs.
     */
    abstract void start();

    /**
     * Cancels the operation before its start.
     */
    abstract void cancel();

    /**
     * Aborts the operation after its connection closed or its start failed with an exception. The default does nothing.
     */
    void abort() {
    }

    /**
     * Continues the started operation at the end of a frame. The default does nothing.
     *
     * @param drawn {@code true} if the frame was drawn, {@code false} otherwise
     */
    void endFrame(boolean drawn) {
    }

    /**
     * Sends a result to the reply and marks the operation as done.
     *
     * @param result the result, whose values are strings, booleans, numbers or maps of such values
     */
    protected final void succeed(@NotNull Map<@NotNull String, @Nullable Object> result) {
        this.done = true;

        this.reply.succeed(result);
    }

    /**
     * Sends an error to the reply and marks the operation as done.
     *
     * @param message the message
     */
    protected final void fail(@NotNull String message) {
        this.done = true;

        this.reply.fail(message);
    }

    /**
     * Marks the operation as done. The caller sends the answer to the reply itself ({@link #getReply()}).
     */
    protected final void finish() {
        this.done = true;
    }
}
