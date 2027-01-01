package org.fogofwarlabs.sc4j.engine.app.control;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.function.Supplier;

/**
 * Runs an action that completes at the start of the operation, such as the resume of a game or an input event. An {@link IllegalStateException}
 * of the action is answered as an error with its message.
 */
final class ControlAction extends ControlOperation {
    private static final @NotNull String CANCELLED_MESSAGE = "The operation was cancelled.";

    /**
     * Creates a {@link ControlAction} instance of an action without result, which is not started and cancels no operation.
     *
     * @param reply  the reply that receives an empty result
     * @param action the action
     * @return the created {@link ControlAction} instance
     */
    static @NotNull ControlAction of(@NotNull ControlReply reply, @NotNull Runnable action) {
        return new ControlAction(reply, false, () -> {
            action.run();

            return Map.of();
        });
    }


    private final boolean cancelling;
    private final @NotNull Supplier<@NotNull Map<@NotNull String, @Nullable Object>> action;

    /**
     * Creates a {@link ControlAction} instance that is not started.
     *
     * @param reply      the reply that receives the result
     * @param cancelling {@code true} if the start cancels the pending operations that were added before, {@code false} otherwise
     * @param action     the action, which returns the result
     */
    ControlAction(@NotNull ControlReply reply, boolean cancelling, @NotNull Supplier<@NotNull Map<@NotNull String, @Nullable Object>> action) {
        super(reply);

        this.cancelling = cancelling;
        this.action     = action;
    }

    /**
     * Returns whether the start of the operation cancels the pending operations that were added before it.
     *
     * @return {@code true} if the start cancels the pending operations, {@code false} otherwise
     */
    @Override
    boolean isCancelling() {
        return this.cancelling;
    }


    /**
     * Starts the operation. Called on the client thread while no script code runs.
     */
    @Override
    void start() {
        Map<String, Object> result;

        try {
            result = this.action.get();
        } catch (IllegalStateException exception) {
            this.fail(String.valueOf(exception.getMessage()));

            return;
        }

        this.succeed(result);
    }

    /**
     * Cancels the operation before its start.
     */
    @Override
    void cancel() {
        this.fail(CANCELLED_MESSAGE);
    }
}
