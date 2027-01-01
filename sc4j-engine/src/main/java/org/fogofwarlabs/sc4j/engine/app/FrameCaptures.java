package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.work.WorkLane;
import org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelStorage;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PngCodec;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Holds the pending captures of a {@link SceneClient}. Each capture passes the next drawn frame, encoded as an opaque PNG picture with the rows from
 * top to bottom, to an output.
 */
final class FrameCaptures {
    private static final @NotNull Logger LOGGER = Logger.of(FrameCaptures.class);
    private static final @NotNull String CAPTURE_TASK_NAME = "save-frame";

    private static final int WINDOW_COLOR_TARGET = 0;

    private static final int RGBA_BYTES = 4;
    private static final int GREEN_OFFSET = 1;
    private static final int BLUE_OFFSET = 2;
    private static final int OPAQUE_ARGB = 0xFF000000;

    /**
     * Receives the encoded picture of a capture.
     *
     * @param <T> the type of the output's result
     */
    @FunctionalInterface
    interface Output<T> {
        /**
         * Writes the PNG bytes of the picture.
         *
         * @param picture the PNG bytes
         * @return the result of the output, such as the written file
         * @throws IOException if the picture cannot be written
         */
        @NotNull T write(byte @NotNull [] picture) throws IOException;
    }

    /**
     * Represents a requested picture of one frame.
     *
     * @param <T> the type of the output's result
     */
    private static final class Capture<T> {
        private final @NotNull String target;
        private final @NotNull Output<T> output;
        private final @NotNull CompletableFuture<@NotNull T> written;

        private Capture(@NotNull String target, @NotNull Output<T> output) {
            this.target  = target;
            this.output  = output;
            this.written = new CompletableFuture<>();
        }

        private void write(@NotNull ByteBuffer pixels, int width, int height) {
            T result;

            try {
                result = this.output.write(PngCodec.write(toPicture(pixels, width, height)));
            } catch (IOException | RuntimeException exception) {
                LOGGER.warning("FRAME NOT CAPTURED: {0}: {1}", this.target, exception.getMessage());
                this.written.completeExceptionally(exception);

                return;
            }

            this.written.complete(result);
        }
    }

    private static @NotNull PixelStorage toPicture(@NotNull ByteBuffer pixels, int width, int height) {
        int[] colors = new int[width * height];

        for (int pixel = 0; pixel < colors.length; pixel++) {
            int offset = pixel * RGBA_BYTES;

            colors[pixel] = OPAQUE_ARGB | Byte.toUnsignedInt(pixels.get(offset)) << Short.SIZE |
                            Byte.toUnsignedInt(pixels.get(offset + GREEN_OFFSET)) << Byte.SIZE |
                            Byte.toUnsignedInt(pixels.get(offset + BLUE_OFFSET));
        }

        return PixelStorage.ofRgba(width, height, colors);
    }


    private final @NotNull GraphicsDevice device;
    private final @NotNull WorkLane lane;

    private final @NotNull List<@NotNull Capture<?>> pending;

    /**
     * Creates a {@link FrameCaptures} instance without captures.
     *
     * @param device the device that draws the frames
     * @param lane   the lane that encodes the pictures and runs the outputs
     */
    FrameCaptures(@NotNull GraphicsDevice device, @NotNull WorkLane lane) {
        this.device = device;
        this.lane   = lane;

        this.pending = new ArrayList<>();
    }


    /**
     * Adds a capture of the next drawn frame.
     *
     * @param target the name of the output in log messages
     * @param output the output that receives the picture
     * @param <T>    the type of the output's result
     * @return the future of the output's result, which is cancelled by {@link #cancel}
     */
    <T> @NotNull CompletableFuture<@NotNull T> add(@NotNull String target, @NotNull Output<T> output) {
        Capture<T> capture = new Capture<>(target, output);

        this.pending.add(capture);

        return capture.written;
    }

    /**
     * Reads the pixels of the drawn frame and passes them to every pending capture. Does nothing if no capture is pending.
     *
     * @param framebufferWidth  the framebuffer width in pixels
     * @param framebufferHeight the framebuffer height in pixels
     */
    void write(int framebufferWidth, int framebufferHeight) {
        if (this.pending.isEmpty()) {
            return;
        }

        List<Capture<?>> drawn = List.copyOf(this.pending);
        ByteBuffer pixels = ByteBuffer.allocateDirect(Math.multiplyExact(Math.multiplyExact(framebufferWidth, framebufferHeight), RGBA_BYTES));

        // The captures stay pending until the pixels are read, so cancel completes them if the read fails.
        this.device.getWindowTarget().readPixels(WINDOW_COLOR_TARGET, 0, 0, framebufferWidth, framebufferHeight, pixels);
        this.pending.clear();

        // The scope of the lane waits for durable tasks when it closes, so the last frame is written too.
        for (Capture<?> capture : drawn) {
            this.lane.executeDurable(CAPTURE_TASK_NAME, () -> capture.write(pixels, framebufferWidth, framebufferHeight));
        }
    }

    /**
     * Cancels the futures of the pending captures.
     */
    void cancel() {
        for (Capture<?> capture : this.pending) {
            capture.written.cancel(false);
        }
    }
}
