package org.fogofwarlabs.sc4j.engine.client.host;

import org.fogofwarlabs.sc4j.base.work.NoWaitSection;
import org.fogofwarlabs.sc4j.engine.client.platform.HeadlessClientHost;
import org.fogofwarlabs.sc4j.engine.client.platform.HeadlessPlatform;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests how the frame loop of a client host ends and that code in it cannot wait for the user.
 */
final class ClientHostTest {
    private static final @NotNull String TITLE = "host test";
    private static final int WIDTH = 8;
    private static final int HEIGHT = 6;

    private static final int CLOSING_FRAME = 2;
    private static final int LAST_FRAME = 5;

    /**
     * Asks its window to close in one frame, keeps it open for a number of requests and ends with the frame {@link #LAST_FRAME}.
     */
    private static final class ClosingApplication implements HostApplication {
        private final @NotNull HostWindow window;
        private final @NotNull HostProfile profile;
        private final int closingFrame;
        private final int refusedRequests;

        private int frames;
        private int closeRequests;
        private int unguardedCalls;

        private ClosingApplication(@NotNull HostWindow window, int closingFrame, int refusedRequests) {
            this.window          = window;
            this.profile         = HostProfile.createDetached();
            this.closingFrame    = closingFrame;
            this.refusedRequests = refusedRequests;

            this.frames         = 0;
            this.closeRequests  = 0;
            this.unguardedCalls = 0;
        }

        private void checkGuarded() {
            if (!NoWaitSection.isActive()) {
                this.unguardedCalls++;
            }
        }

        /**
         * Called at the start of every frame, before the window events are polled.
         */
        @Override
        public void beginFrame() {
            this.checkGuarded();
        }

        /**
         * Runs one frame: input, simulation, drawing and presenting.
         *
         * @return the outcome of the frame
         */
        @Override
        public @NotNull FrameResult runFrame() {
            this.checkGuarded();
            this.frames++;

            if (this.frames >= this.closingFrame) {
                this.window.requestClose();
            }

            return this.frames >= LAST_FRAME ? FrameResult.LAST : FrameResult.PRESENTED;
        }

        /**
         * Called before the next frame when the window was asked to close.
         *
         * @return {@code true} to keep the window open, {@code false} to end the loop
         */
        @Override
        public boolean handleCloseRequest() {
            this.checkGuarded();
            this.closeRequests++;

            return this.closeRequests <= this.refusedRequests;
        }

        /**
         * Returns the frame rate limit of the frame just run; the host reads it after a presented frame.
         *
         * @return {@code 0} to present without waiting
         */
        @Override
        public int getFrameRateLimit() {
            return 0;
        }

        /**
         * Returns the profile of the application's frames.
         *
         * @return the detached profile of the test
         */
        @Override
        public @NotNull HostProfile getProfile() {
            return this.profile;
        }
    }

    /**
     * Fails in its first frame.
     */
    private static final class FailingApplication implements HostApplication {
        /**
         * Runs one frame: input, simulation, drawing and presenting.
         *
         * @return never
         * @throws IOException always
         */
        @Override
        public @NotNull FrameResult runFrame() throws IOException {
            throw new IOException("no frame");
        }

        /**
         * Returns the frame rate limit of the frame just run; the host reads it after a presented frame.
         *
         * @return {@code 0} to present without waiting
         */
        @Override
        public int getFrameRateLimit() {
            return 0;
        }

        /**
         * Returns the profile of the application's frames.
         *
         * @return a detached profile
         */
        @Override
        public @NotNull HostProfile getProfile() {
            return HostProfile.createDetached();
        }
    }

    private @NotNull HeadlessClientHost host;
    private @NotNull HostWindow window;

    @BeforeEach
    void createHost() {
        this.host   = new HeadlessPlatform().createHost();
        this.window = this.host.createWindow(new WindowSettings.Builder(TITLE, WIDTH, HEIGHT).build());
    }

    @AfterEach
    void closeHost() {
        this.host.close();
    }

    @Test
    void a_close_request_ends_the_loop_before_the_next_frame() throws IOException {
        ClosingApplication application = new ClosingApplication(this.window, CLOSING_FRAME, 0);

        this.host.run(this.window, application);

        Assertions.assertEquals(CLOSING_FRAME, application.frames);
        Assertions.assertEquals(1, application.closeRequests);
        Assertions.assertTrue(this.window.isCloseRequested());
    }

    @Test
    void an_application_that_keeps_the_window_open_is_asked_again_at_every_request() throws IOException {
        ClosingApplication application = new ClosingApplication(this.window, CLOSING_FRAME, 2);

        this.host.run(this.window, application);

        Assertions.assertEquals(CLOSING_FRAME + 2, application.frames);
        Assertions.assertEquals(3, application.closeRequests);
    }

    @Test
    void the_last_frame_ends_the_loop_without_a_question() throws IOException {
        ClosingApplication application = new ClosingApplication(this.window, LAST_FRAME, 1);

        this.host.run(this.window, application);

        Assertions.assertEquals(LAST_FRAME, application.frames);
        Assertions.assertEquals(0, application.closeRequests);
    }

    @Test
    void the_loop_is_a_section_that_does_not_wait_for_the_user() throws IOException {
        ClosingApplication application = new ClosingApplication(this.window, CLOSING_FRAME, 1);

        this.host.run(this.window, application);

        Assertions.assertEquals(0, application.unguardedCalls);
        Assertions.assertFalse(NoWaitSection.isActive());
        Assertions.assertThrows(IOException.class,
                                () -> this.host.run(this.host.createWindow(new WindowSettings.Builder(TITLE, WIDTH, HEIGHT).build()),
                                                    new FailingApplication()));
        Assertions.assertFalse(NoWaitSection.isActive(), "a failed frame ends the section too");
    }
}
