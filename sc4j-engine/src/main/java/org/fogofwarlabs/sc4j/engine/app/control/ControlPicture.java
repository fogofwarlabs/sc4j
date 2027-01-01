package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * Captures the next drawn frame as a PNG picture. During an advance this is the frame drawn after its last tick, or an earlier one that is drawn
 * while a tick of a network game is delayed.
 */
final class ControlPicture extends ControlOperation {
    private static final @NotNull String MINIMIZED_MESSAGE = "The window is minimized.";
    private static final @NotNull String CANCELLED_MESSAGE = "The picture was cancelled.";

    /**
     * Receives a captured picture.
     */
    @FunctionalInterface
    interface Receiver {
        /**
         * Receives the picture and returns the result of the operation.
         *
         * @param picture {@code data} (the PNG file as Base64), {@code width}, {@code height} and {@code tick}
         * @return the result of the operation
         */
        @NotNull Map<@NotNull String, @Nullable Object> receive(@NotNull Map<@NotNull String, @Nullable Object> picture);
    }


    private final @NotNull ControlledGame game;
    private final @NotNull FramePictures pictures;
    private final @NotNull Receiver receiver;

    private @Nullable CompletableFuture<byte @NotNull []> picture;

    private boolean drawn;
    private int width;
    private int height;
    private int tick;

    /**
     * Creates a {@link ControlPicture} instance that is not started.
     *
     * @param game     the game operations
     * @param pictures the pictures of the client
     * @param reply    the reply that receives the result
     * @param receiver the receiver of the picture
     */
    ControlPicture(@NotNull ControlledGame game, @NotNull FramePictures pictures, @NotNull ControlReply reply, @NotNull Receiver receiver) {
        super(reply);

        this.game     = game;
        this.pictures = pictures;
        this.receiver = receiver;

        this.picture = null;

        this.drawn  = false;
        this.width  = 0;
        this.height = 0;
        this.tick   = 0;
    }

    /**
     * Returns whether the operation requires a drawn frame.
     *
     * @return {@code true} if the frame must be drawn, {@code false} otherwise
     */
    @Override
    boolean isDrawRequired() {
        return !this.drawn;
    }


    /**
     * Starts the operation. Called on the client thread while no script code runs.
     */
    @Override
    void start() {
        if (this.pictures.isMinimized()) {
            this.fail(MINIMIZED_MESSAGE);

            return;
        }

        this.picture = this.pictures.capture();
    }

    /**
     * Cancels the operation before its start.
     */
    @Override
    void cancel() {
        this.fail(CANCELLED_MESSAGE);
    }

    /**
     * Continues the started operation at the end of a frame.
     *
     * @param drawn {@code true} if the frame was drawn, {@code false} otherwise
     */
    @Override
    void endFrame(boolean drawn) {
        CompletableFuture<byte[]> started = this.picture;

        if (started == null) {
            return;
        }

        if (!this.drawn && this.pictures.isMinimized()) {
            started.cancel(false);
            this.fail(MINIMIZED_MESSAGE);

            return;
        }

        if (!this.drawn && drawn) {
            this.drawn  = true;
            this.width  = this.pictures.getWidth();
            this.height = this.pictures.getHeight();
            this.tick   = this.game.getTick();
        }

        if (this.drawn && started.isDone()) {
            this.answer(started);
        }
    }

    private void answer(@NotNull CompletableFuture<byte @NotNull []> started) {
        byte[] data;

        try {
            data = started.join();
        } catch (CompletionException exception) {
            this.fail(Exceptions.format("The picture was not captured: {0}", exception.getCause().getMessage()));

            return;
        }

        Map<String, Object> result = new LinkedHashMap<>();

        result.put("data", Base64.getEncoder().encodeToString(data));
        result.put("width", this.width);
        result.put("height", this.height);
        result.put("tick", this.tick);

        this.succeed(this.receiver.receive(result));
    }
}
