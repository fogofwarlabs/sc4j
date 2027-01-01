package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.jetbrains.annotations.NotNull;

import java.util.concurrent.CompletableFuture;

/**
 * Captures the frames of a client as PNG pictures and stores the framebuffer size of the current frame.
 */
final class FramePictures {
    private final @NotNull SceneClient client;

    private int width;
    private int height;

    /**
     * Creates a {@link FramePictures} instance without a framebuffer.
     *
     * @param client the client
     */
    FramePictures(@NotNull SceneClient client) {
        this.client = client;

        this.width  = 0;
        this.height = 0;
    }

    /**
     * @return the framebuffer width of the frame in pixels
     */
    int getWidth() {
        return this.width;
    }

    /**
     * @return the framebuffer height of the frame in pixels
     */
    int getHeight() {
        return this.height;
    }

    /**
     * @return {@code true} if the window of the frame is minimized and has no framebuffer, {@code false} otherwise
     */
    boolean isMinimized() {
        return this.width <= 0 || this.height <= 0;
    }

    /**
     * Sets the framebuffer size of the frame that begins.
     *
     * @param width  the width in pixels, {@code 0} while the window is minimized
     * @param height the height in pixels, {@code 0} while the window is minimized
     */
    void setSize(int width, int height) {
        this.width  = width;
        this.height = height;
    }


    /**
     * Captures the next drawn frame ({@link SceneClient#captureFrame()}).
     *
     * @return the future of the bytes of the PNG file
     */
    @NotNull CompletableFuture<byte @NotNull []> capture() {
        return this.client.captureFrame();
    }
}
