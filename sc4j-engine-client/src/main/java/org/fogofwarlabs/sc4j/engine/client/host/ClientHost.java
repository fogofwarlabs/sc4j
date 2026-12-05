package org.fogofwarlabs.sc4j.engine.client.host;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Runs a client on a window system: it creates the windows with their graphics devices, runs the frame loop of a {@link HostApplication} with
 * frame pacing ({@link FramePacer}) and releases everything in reverse order. One host exists per process; it is used from the thread that
 * created it. A {@link org.fogofwarlabs.sc4j.engine.client.platform.ClientPlatform} creates it
 * ({@link org.fogofwarlabs.sc4j.engine.client.platform.ClientPlatform#createHost}).
 * <p>
 * The frame loop runs until the main window is asked to close or a frame returns {@link FrameResult#LAST}. Each frame:
 * {@link HostApplication#beginFrame}, event polling, {@link HostApplication#runFrame}, then for a presented frame the wait under
 * {@link HostApplication#getFrameRateLimit}.
 */
public interface ClientHost extends AutoCloseable {
    /**
     * @return the seconds since the host was created
     */
    double getTime();


    /**
     * Creates a hidden window of the settings with its graphics device.
     *
     * @param settings the window settings
     * @return the created {@link HostWindow} instance, closed by the host
     * @throws IllegalStateException if the window cannot be created
     */
    @NotNull HostWindow createWindow(@NotNull WindowSettings settings);

    /**
     * Polls the pending window events; their callbacks run on this thread.
     */
    void pollEvents();

    /**
     * Waits for a window event or the timeout, then handles the pending events, for example while a window is minimized.
     *
     * @param timeoutSeconds the longest wait in seconds
     */
    void waitEvents(double timeoutSeconds);

    /**
     * Runs the frame loop of an application on a window until the window is asked to close or a frame is the last.
     *
     * @param window      the main window
     * @param application the application
     * @throws IOException if a frame cannot read or write a file it needs
     */
    default void run(@NotNull HostWindow window, @NotNull HostApplication application) throws IOException {
        FramePacer pacer = new FramePacer();

        while (!window.isCloseRequested()) {
            application.beginFrame();
            this.pollEvents();

            FrameResult result = application.runFrame();

            if (!result.isPresented()) {
                continue;
            }

            int limit = application.getFrameRateLimit();

            if (limit > 0) {
                pacer.waitForNextFrame(limit);
            }

            if (result == FrameResult.LAST) {
                break;
            }
        }
    }


    /**
     * Disposes resources: destroys the windows in reverse creation order and releases the window system. A failing step is logged and the
     * later steps still run. Closing again does nothing.
     */
    @Override
    void close();
}
