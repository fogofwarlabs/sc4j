package org.fogofwarlabs.sc4j.engine.client.lwjgl.glfw;

import org.fogofwarlabs.sc4j.engine.client.cursor.CursorSurface;
import org.fogofwarlabs.sc4j.engine.client.display.DetailSet;
import org.fogofwarlabs.sc4j.engine.client.host.*;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.HiddenWindowScenario;
import org.fogofwarlabs.sc4j.engine.client.platform.GammaControl;
import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Picture;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelStorage;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.fogofwarlabs.sc4j.manifest.settings.DisplayMode;
import org.fogofwarlabs.sc4j.manifest.settings.VsyncMode;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11C;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests that the GLFW host runs the frame loop on a hidden window and serves its vertical sync, input, cursor, window services and shared
 * contexts.
 */
final class GlfwClientHostTest {
    private static final @NotNull String RENDER_SMOKE_PROPERTY = "sc4j.render.smoke";
    private static final @NotNull String RENDER_SMOKE_MESSAGE = "Pass -Psc4j.render.smoke=true to run the OpenGL check.";
    private static final @NotNull String TITLE = "engine host test";

    private static final int WIDTH = 64;
    private static final int HEIGHT = 48;

    private static final int FRAME_LIMIT = 4;
    private static final int CLOSING_FRAME = 2;
    private static final int FRAMES_PER_SECOND = 500;

    private static final float CLEAR_RED = 1;
    private static final float CLEAR_GREEN = 0.5f;
    private static final float CLEAR_BLUE = 0;

    /**
     * Counts the frames of a test application.
     */
    private static final class CountingApplication implements HostApplication {
        private final @NotNull GlfwHostWindow window;
        private final boolean closeAfterSecondFrame;
        private final @NotNull HostProfile profile;

        private int begunFrames;
        private int frames;

        private CountingApplication(@NotNull GlfwHostWindow window, boolean closeAfterSecondFrame) {
            this.window                = window;
            this.closeAfterSecondFrame = closeAfterSecondFrame;
            this.profile               = HostProfile.createDetached();

            this.begunFrames = 0;
            this.frames      = 0;
        }

        /**
         * Called at the start of every frame, before the window events are polled.
         */
        @Override
        public void beginFrame() {
            this.begunFrames++;
        }

        /**
         * Runs one frame: input, simulation, drawing and presenting.
         *
         * @return the outcome of the frame
         */
        @Override
        public @NotNull FrameResult runFrame() {
            this.frames++;

            if (this.frames == 1) {
                return FrameResult.SKIPPED;
            }

            clearWindow(this.window);
            this.window.present();

            if (this.closeAfterSecondFrame && this.frames == CLOSING_FRAME) {
                this.window.requestClose();
            }

            return this.frames >= FRAME_LIMIT ? FrameResult.LAST : FrameResult.PRESENTED;
        }

        /**
         * Returns the frame rate limit of the frame just run; the host reads it after a presented frame.
         *
         * @return the frames per second the host paces to, or {@code 0} to present without waiting
         */
        @Override
        public int getFrameRateLimit() {
            return FRAMES_PER_SECOND;
        }

        /**
         * Returns the profile of the application's frames, in which the host measures each pass of its loop as a frame with the
         * {@value ClientHost#EVENTS_SECTION} and {@value ClientHost#PACE_SECTION} sections ({@link ClientHost#run}). The host reads it once per
         * run. An application that reads no profile holds a detached one ({@link HostProfile#createDetached()}).
         *
         * @return the detached profile of the test
         */
        @Override
        public @NotNull HostProfile getProfile() {
            return this.profile;
        }
    }

    private static void clearWindow(@NotNull GlfwHostWindow window) {
        RenderPass pass = window.getGraphicsDevice().beginPass(window.getGraphicsDevice().getWindowTarget());

        pass.clear(0, CLEAR_RED, CLEAR_GREEN, CLEAR_BLUE, 1);
        pass.end();
    }

    @Test
    void run_should_end_after_the_last_frame() throws Exception {
        Assumptions.assumeTrue(Boolean.getBoolean(RENDER_SMOKE_PROPERTY), RENDER_SMOKE_MESSAGE);

        try (GlfwClientHost host = HiddenWindowScenario.initializeHost()) {
            GlfwHostWindow window = host.createWindow(new WindowSettings.Builder(TITLE, WIDTH, HEIGHT).setDecorated(false).build());

            window.setVsync(VsyncMode.OFF);

            CountingApplication application = new CountingApplication(window, false);

            host.run(window, application);

            Assertions.assertEquals(FRAME_LIMIT, application.frames);
            Assertions.assertEquals(FRAME_LIMIT, application.begunFrames);
            Assertions.assertNull(window.findDisplayMode());
        }
    }

    @Test
    void run_should_stop_before_the_next_frame_when_the_window_is_asked_to_close() throws Exception {
        Assumptions.assumeTrue(Boolean.getBoolean(RENDER_SMOKE_PROPERTY), RENDER_SMOKE_MESSAGE);

        try (GlfwClientHost host = HiddenWindowScenario.initializeHost()) {
            GlfwHostWindow window = host.createWindow(new WindowSettings.Builder(TITLE, WIDTH, HEIGHT).setDecorated(false).build());
            CountingApplication application = new CountingApplication(window, true);

            host.run(window, application);

            Assertions.assertEquals(CLOSING_FRAME, application.frames);
            Assertions.assertTrue(window.isCloseRequested());
        }
    }

    @Test
    void a_yielding_window_should_free_the_pointer_and_keep_its_pointer_mode() {
        Assumptions.assumeTrue(Boolean.getBoolean(RENDER_SMOKE_PROPERTY), RENDER_SMOKE_MESSAGE);

        try (GlfwClientHost host = HiddenWindowScenario.initializeHost()) {
            GlfwHostWindow window = host.createWindow(new WindowSettings.Builder(TITLE, WIDTH, HEIGHT).setDecorated(false).build());

            window.setPointerMode(PointerMode.HIDDEN);
            window.setYielding(true);

            Assertions.assertEquals(GLFW.GLFW_CURSOR_NORMAL, GLFW.glfwGetInputMode(window.getHandle(), GLFW.GLFW_CURSOR));

            window.setYielding(false);

            Assertions.assertEquals(GLFW.GLFW_CURSOR_HIDDEN, GLFW.glfwGetInputMode(window.getHandle(), GLFW.GLFW_CURSOR));
        }
    }

    @Test
    void cancel_close_request_should_take_the_request_back() {
        Assumptions.assumeTrue(Boolean.getBoolean(RENDER_SMOKE_PROPERTY), RENDER_SMOKE_MESSAGE);

        try (GlfwClientHost host = HiddenWindowScenario.initializeHost()) {
            GlfwHostWindow window = host.createWindow(new WindowSettings.Builder(TITLE, WIDTH, HEIGHT).setDecorated(false).build());

            window.requestClose();
            window.cancelCloseRequest();

            Assertions.assertFalse(window.isCloseRequested());
        }
    }

    @Test
    void present_should_wait_for_the_previous_frame_without_errors() {
        Assumptions.assumeTrue(Boolean.getBoolean(RENDER_SMOKE_PROPERTY), RENDER_SMOKE_MESSAGE);

        try (GlfwClientHost host = HiddenWindowScenario.initializeHost()) {
            GlfwHostWindow window = host.createWindow(new WindowSettings.Builder(TITLE, WIDTH, HEIGHT).setDecorated(false).build());

            window.setVsync(VsyncMode.OFF);

            for (int frame = 0; frame < FRAME_LIMIT; frame++) {
                clearWindow(window);
                window.present();
            }

            Assertions.assertEquals(GL11C.GL_NO_ERROR, GL11C.glGetError());
        }
    }

    @Test
    void set_vsync_should_make_the_window_context_current() {
        Assumptions.assumeTrue(Boolean.getBoolean(RENDER_SMOKE_PROPERTY), RENDER_SMOKE_MESSAGE);

        try (GlfwClientHost host = HiddenWindowScenario.initializeHost()) {
            GlfwHostWindow window = host.createWindow(new WindowSettings.Builder(TITLE, WIDTH, HEIGHT).setDecorated(false).build());
            GlfwHostWindow other = host.createWindow(new WindowSettings.Builder(TITLE, WIDTH, HEIGHT).setDecorated(false).build());

            window.getGraphicsDevice();
            other.getGraphicsDevice();
            window.setVsync(VsyncMode.OFF);

            Assertions.assertEquals(window.getHandle(), GLFW.glfwGetCurrentContext());
        }
    }

    @Test
    void create_input_and_create_cursor_surface_should_serve_the_window() {
        Assumptions.assumeTrue(Boolean.getBoolean(RENDER_SMOKE_PROPERTY), RENDER_SMOKE_MESSAGE);

        try (GlfwClientHost host = HiddenWindowScenario.initializeHost()) {
            GlfwHostWindow window = host.createWindow(new WindowSettings.Builder(TITLE, WIDTH, HEIGHT).setDecorated(false).build());
            List<InputEvent> events = new ArrayList<>();
            WindowInput input = window.createInput(events::add);

            Assertions.assertEquals(window.getFramebufferWidth(), input.toFramebufferX(WIDTH));
            Assertions.assertEquals(window.getFramebufferHeight(), input.toFramebufferY(HEIGHT));
            Assertions.assertTrue(events.isEmpty());

            try (CursorSurface cursor = window.createCursorSurface()) {
                cursor.showDefault();
                cursor.show(DetailSet.of(new Picture(PixelStorage.ofRgba(2, 2, new int[]{0xFF000000, 0, 0, 0xFFFFFFFF}), null, 1, 1, 0, 0, 0, 0)));
                cursor.hide();
                cursor.showDefault();

                Assertions.assertTrue(cursor.isAvailable());
            }
        }
    }

    @Test
    void show_should_leave_a_window_that_stays_hidden_out_of_sight() {
        Assumptions.assumeTrue(Boolean.getBoolean(RENDER_SMOKE_PROPERTY), RENDER_SMOKE_MESSAGE);

        try (GlfwClientHost host = HiddenWindowScenario.initializeHost()) {
            GlfwHostWindow window = host.createWindow(new WindowSettings.Builder(TITLE, WIDTH, HEIGHT).setDecorated(false).setHidden(true).build());

            window.setDisplayMode(DisplayMode.FULLSCREEN, WIDTH, HEIGHT);
            window.show();

            Assertions.assertEquals(GLFW.GLFW_FALSE, GLFW.glfwGetWindowAttrib(window.getHandle(), GLFW.GLFW_VISIBLE));
            Assertions.assertEquals(DisplayMode.WINDOWED, window.findDisplayMode());
            Assertions.assertEquals(WIDTH, window.getWidth());
        }
    }

    @Test
    void window_services_report_the_hidden_window_and_take_requests() {
        Assumptions.assumeTrue(Boolean.getBoolean(RENDER_SMOKE_PROPERTY), RENDER_SMOKE_MESSAGE);

        try (GlfwClientHost host = HiddenWindowScenario.initializeHost()) {
            GlfwHostWindow window = host.createWindow(new WindowSettings.Builder(TITLE, WIDTH, HEIGHT).setDecorated(false).build());

            Assertions.assertEquals(WIDTH, window.getWidth());
            Assertions.assertEquals(HEIGHT, window.getHeight());
            Assertions.assertFalse(window.isFocused(), "a hidden window has no focus");
            Assertions.assertFalse(window.isMinimized());
            Assertions.assertFalse(window.isPointerInside());
            Assertions.assertFalse(window.isKeyDown(Key.A));
            Assertions.assertFalse(window.isKeyDown(Key.UNKNOWN));

            window.setPointerMode(PointerMode.HIDDEN);
            window.setPointerMode(PointerMode.NORMAL);

            // A window without the focus holds no pointer clip in any pointer mode: a position outside it stays as reported.
            window.setPointerMode(PointerMode.CAPTURED);
            window.setPointerClip(PointerClip.of(WIDTH / 4f, HEIGHT / 4f, WIDTH / 2f, HEIGHT / 2f));

            Assertions.assertFalse(window.confinePointer(0, 0));

            window.setPointerMode(PointerMode.NORMAL);

            Assertions.assertFalse(window.confinePointer(0, 0));

            window.setPointerClip(null);

            window.setFileDropListener(files -> Assertions.fail("nothing is dropped"));
            window.setFileDropListener(null);

            GlfwGammaControl gamma = window.findGammaControl();

            if (gamma != null) {
                gamma.apply(new short[GammaControl.RAMP_SIZE * GammaControl.RAMP_CHANNEL_COUNT]);
                gamma.apply(null);

                Assertions.assertThrows(IllegalArgumentException.class, () -> gamma.apply(new short[1]));
            }
        }
    }

    @Test
    void shared_context_uploads_a_texture_on_a_loader_thread() throws InterruptedException {
        Assumptions.assumeTrue(Boolean.getBoolean(RENDER_SMOKE_PROPERTY), RENDER_SMOKE_MESSAGE);

        try (GlfwClientHost host = HiddenWindowScenario.initializeHost()) {
            GlfwHostWindow window = host.createWindow(new WindowSettings.Builder(TITLE, WIDTH, HEIGHT).setDecorated(false).build());
            GraphicsDevice device = window.getGraphicsDevice();
            SharedGraphicsContext shared = device.createSharedContext();
            Texture[] uploaded = new Texture[1];
            long textureBytes = device.getMemory().getTextureBytes();

            Assertions.assertNotNull(shared);

            Thread loader = new Thread(() -> {
                shared.attach();

                try {
                    Texture texture = shared.getDevice().createTexture(2, 2, TexelFormat.RGBA8, TextureSampling.NEAREST);

                    texture.writeArgb(new int[]{-1, 0, 0, -1});
                    uploaded[0] = texture;
                } finally {
                    shared.detach();
                }
            });

            loader.start();
            loader.join();

            Texture texture = uploaded[0];

            Assertions.assertNotNull(texture);
            Assertions.assertEquals(textureBytes + texture.getLayout().getStoredSize(), device.getMemory().getTextureBytes());

            try (DeviceCanvas canvas = device.createCanvas()) {
                canvas.begin(WIDTH, HEIGHT);
                canvas.drawTexture(texture, 0, 0, 2, 2, -1);
                canvas.end();
            }

            Assertions.assertEquals(GL11C.GL_NO_ERROR, GL11C.glGetError());

            texture.close();
            shared.close();
        }
    }
}
