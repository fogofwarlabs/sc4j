package org.fogofwarlabs.sc4j.engine.client.host;

import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.fogofwarlabs.sc4j.base.work.NoWaitSection;
import org.fogofwarlabs.sc4j.engine.profile.Profile;
import org.fogofwarlabs.sc4j.engine.profile.ProfileSection;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Runs a client on a window system: creates windows with their graphics devices, runs the frame loop of a {@link HostApplication} and
 * releases everything in reverse order. {@link org.fogofwarlabs.sc4j.engine.client.platform.ClientPlatform#createHost} creates it.
 * <p>
 * One host exists per process and is used from the thread that created it.
 */
@OpenToMods("The window of the game itself.")
public interface ClientHost extends AutoCloseable {
    /**
     * The name of the profile section of the window events a frame polls.
     */
    @NotNull String EVENTS_SECTION = "events";
    /**
     * The name of the profile section of the wait under the frame rate limit, the idle section of the profile.
     */
    @NotNull String PACE_SECTION = "pace";

    /**
     * @return the seconds since the host was created
     */
    double getTime();


    /**
     * Creates a hidden window with its graphics device.
     *
     * @param settings the window settings
     * @return the created {@link HostWindow} instance, closed by the host
     * @throws IllegalStateException if the window cannot be created
     */
    @NotNull HostWindow createWindow(@NotNull WindowSettings settings);

    /**
     * Polls the pending window events and runs their callbacks on the calling thread.
     */
    void pollEvents();

    /**
     * Waits for a window event or the timeout, then polls the pending events.
     *
     * @param timeoutSeconds the longest wait in seconds
     */
    void waitEvents(double timeoutSeconds);

    /**
     * Runs the frame loop of an application until the window is asked to close and the application lets it
     * ({@link HostApplication#handleCloseRequest}), or a frame returns {@link FrameResult#LAST}. The whole loop is a {@link NoWaitSection}: code
     * in it does not wait for the user.
     * <p>
     * Each frame calls {@link HostApplication#beginFrame}, polls the events and calls {@link HostApplication#runFrame}; a presented frame then
     * waits under {@link HostApplication#getFrameRateLimit} ({@link FramePacer}).
     * <p>
     * In the application's profile ({@link HostApplication#getProfile}) each pass begins a frame of the profile ({@link Profile#beginFrame}), the
     * polls run in its {@value #EVENTS_SECTION} section and the wait in its {@value #PACE_SECTION} section, the profile's idle section; a
     * presented frame ends the profile's frame after the wait, while a pass that presented nothing goes on into the next pass's frame.
     *
     * @param window      the main window
     * @param application the application
     * @throws IOException if a frame cannot read or write a file it needs
     */
    default void run(@NotNull HostWindow window, @NotNull HostApplication application) throws IOException {
        FramePacer pacer = new FramePacer();
        HostProfile frames = application.getProfile();
        Profile profile = frames.getProfile();
        ProfileSection events = frames.getEventsSection();
        ProfileSection pace = frames.getPaceSection();
        Runnable poll = this::pollEvents;

        try (var ignored = NoWaitSection.enter()) {
            while (this.isKeptOpen(window, application)) {
                profile.beginFrame();
                application.beginFrame();
                events.measure(poll);

                FrameResult result = application.runFrame();

                if (!result.isPresented()) {
                    continue;
                }

                int limit = application.getFrameRateLimit();

                if (limit > 0) {
                    pace.begin();

                    try {
                        pacer.waitForNextFrame(limit);
                    } finally {
                        pace.end();
                    }
                }

                profile.endFrame();

                if (result == FrameResult.LAST) {
                    break;
                }
            }
        }
    }

    /**
     * Asks the application about a close request of the window and takes the request back if the application keeps the window open.
     *
     * @param window      the window
     * @param application the application
     * @return {@code true} if the loop goes on, {@code false} if the window closes
     */
    private boolean isKeptOpen(@NotNull HostWindow window, @NotNull HostApplication application) {
        if (!window.isCloseRequested()) {
            return true;
        }

        if (!application.handleCloseRequest()) {
            return false;
        }

        window.cancelCloseRequest();

        return true;
    }


    /**
     * Disposes resources.
     * <p>
     * Destroys the windows in reverse creation order, then releases the window system. A failing step is logged and the later steps still run;
     * closing again does nothing.
     */
    @Override
    void close();
}
