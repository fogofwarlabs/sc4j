package org.fogofwarlabs.sc4j.engine.client.platform;

import org.fogofwarlabs.sc4j.engine.client.audio.AudioDevice;
import org.fogofwarlabs.sc4j.engine.client.audio.SilentAudioDevice;
import org.fogofwarlabs.sc4j.engine.client.host.*;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.fogofwarlabs.sc4j.engine.client.video.VideoDecoder;
import org.fogofwarlabs.sc4j.engine.resource.audio.SoundCodecs;
import org.fogofwarlabs.sc4j.engine.resource.test.TestFontUtils;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.fogofwarlabs.sc4j.engine.resource.text.AwtOutlineFont;
import org.fogofwarlabs.sc4j.engine.resource.text.OutlineFont;
import org.fogofwarlabs.sc4j.manifest.settings.VsyncMode;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests that the headless platform runs frames without a screen, takes posted input inside the pointer clip, draws through its software device
 * and has silent audio, the WAVE decoder, no video and no extras.
 */
final class HeadlessPlatformTest {
    private static final @NotNull String TITLE = "headless test";
    private static final int WIDTH = 8;
    private static final int HEIGHT = 6;
    private static final int FRAMES = 3;
    private static final int RGBA_BYTES = 4;
    private static final int POINTER_X = 2;
    private static final int POINTER_Y = 3;
    private static final long AUDIO_TIME = 42L;
    private static final int OPAQUE_WHITE = -1;

    /**
     * Presents a number of frames, then ends.
     */
    private static final class CountingApplication implements HostApplication {
        private final @NotNull HeadlessHostWindow window;
        private final @NotNull HostProfile profile;

        private int frames;

        private CountingApplication(@NotNull HeadlessHostWindow window) {
            this.window  = window;
            this.profile = HostProfile.createDetached();

            this.frames = 0;
        }

        /**
         * Runs one frame: input, simulation, drawing and presenting.
         *
         * @return the outcome of the frame
         */
        @Override
        public @NotNull FrameResult runFrame() {
            this.frames++;
            this.window.present();

            return this.frames >= FRAMES ? FrameResult.LAST : FrameResult.PRESENTED;
        }

        /**
         * Returns the frame rate limit of the frame just run; the host reads it after a presented frame.
         *
         * @return the frames per second the host paces to, or {@code 0} to present without waiting
         */
        @Override
        public int getFrameRateLimit() {
            return 0;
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

    @Test
    void host_runs_frames_on_a_window_without_a_screen() throws IOException {
        HeadlessPlatform platform = new HeadlessPlatform();

        try (HeadlessClientHost host = platform.createHost()) {
            HeadlessHostWindow window = host.createWindow(new WindowSettings.Builder(TITLE, WIDTH, HEIGHT).build());
            CountingApplication application = new CountingApplication(window);

            window.setVsync(VsyncMode.ON);
            host.run(window, application);

            Assertions.assertEquals(FRAMES, window.getPresentedFrameCount());
            Assertions.assertEquals(VsyncMode.ON, window.findVsync());
            Assertions.assertEquals(WIDTH, window.getFramebufferWidth());
            Assertions.assertTrue(window.isFocused());
            Assertions.assertTrue(host.getTime() >= 0);
        }
    }

    @Test
    void window_delivers_posted_input_and_moves_its_pointer() {
        try (HeadlessClientHost host = new HeadlessPlatform().createHost()) {
            HeadlessHostWindow window = host.createWindow(new WindowSettings.Builder(TITLE, WIDTH, HEIGHT).build());
            List<InputEvent> events = new ArrayList<>();

            window.createInput(events::add);
            window.post(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.A, 0));
            window.post(InputEvent.createPointerMoved(POINTER_X, POINTER_Y));

            Assertions.assertEquals(2, events.size());
            Assertions.assertEquals(POINTER_X, window.getPointerX());
            Assertions.assertTrue(window.isPointerInside());
            Assertions.assertFalse(window.getTextInputMethod().isEnabled());
        }
    }

    @Test
    void window_keeps_posted_pointer_events_inside_its_pointer_clip_in_every_pointer_mode() {
        try (HeadlessClientHost host = new HeadlessPlatform().createHost()) {
            HeadlessHostWindow window = host.createWindow(new WindowSettings.Builder(TITLE, WIDTH, HEIGHT).build());
            List<InputEvent> events = new ArrayList<>();

            window.createInput(events::add);
            window.setPointerClip(PointerClip.of(1, 1, POINTER_X + 1, POINTER_Y + 1));

            for (PointerMode mode : PointerMode.values()) {
                window.setPointerMode(mode);
                window.post(InputEvent.createPointerMoved(WIDTH - 1, 0));

                InputEvent event = events.getLast();

                Assertions.assertEquals(POINTER_X, event.getX(), "a pointer right of the clip moves to its last column");
                Assertions.assertEquals(1, event.getY(), "and above it to its first row");
                Assertions.assertEquals(POINTER_X, window.getPointerX());
            }

            window.setPointerClip(null);
            window.post(InputEvent.createButtonPressed(PointerButton.LEFT, 0, WIDTH - 1, 0, false));

            Assertions.assertEquals(WIDTH - 1, events.getLast().getX(), "without a clip the pointer moves freely");
        }
    }

    @Test
    void window_keeps_its_clipboard_text_and_records_a_taken_back_close_request_and_yielding() {
        try (HeadlessClientHost host = new HeadlessPlatform().createHost()) {
            HeadlessHostWindow window = host.createWindow(new WindowSettings.Builder(TITLE, WIDTH, HEIGHT).build());

            Assertions.assertNull(window.findClipboardText());

            window.setClipboardText(TITLE);

            Assertions.assertEquals(TITLE, window.findClipboardText());

            window.requestClose();

            Assertions.assertTrue(window.isCloseRequested());

            window.cancelCloseRequest();

            Assertions.assertFalse(window.isCloseRequested());
            Assertions.assertFalse(window.isYielding());

            window.setYielding(true);

            Assertions.assertTrue(window.isYielding());
        }
    }

    @Test
    void window_device_draws_into_the_window_picture_and_targets() {
        try (HeadlessClientHost host = new HeadlessPlatform().createHost()) {
            HeadlessHostWindow window = host.createWindow(new WindowSettings.Builder(TITLE, WIDTH, HEIGHT).build());
            GraphicsDevice device = window.getGraphicsDevice();
            ByteBuffer pixels = ByteBuffer.allocate(WIDTH * HEIGHT * RGBA_BYTES);

            try (DeviceCanvas canvas = device.createCanvas();
                 Texture texture = device.createTexture(WIDTH, HEIGHT, TexelFormat.RGBA8, TextureSampling.NEAREST);
                 RenderTarget target = device.createRenderTarget()) {
                target.setColorTarget(0, texture);
                canvas.begin(target, WIDTH, HEIGHT);
                canvas.end();
                canvas.begin(WIDTH, HEIGHT);
                canvas.drawTexture(texture, 0, 0, WIDTH, HEIGHT, OPAQUE_WHITE);
                canvas.end();

                RenderPass pass = device.beginPass(target);

                Assertions.assertThrows(IllegalStateException.class, () -> device.beginPass(target), "one pass runs at a time");

                pass.clear(0, 0, 0, 0, 1);
                pass.end();
                device.getWindowTarget().readPixels(0, 0, 0, WIDTH, HEIGHT, pixels);

                Assertions.assertEquals(WIDTH, target.getWidth());
                Assertions.assertTrue(device.getWindowTarget().isWindow());
                Assertions.assertNull(device.createSharedContext());
                Assertions.assertFalse(device.getCapabilities().isNative(TexelFormat.BC1));
            }
        }
    }

    @Test
    void platform_has_silent_audio_wave_sounds_no_video_and_no_extras() {
        HeadlessPlatform platform = new HeadlessPlatform(() -> AUDIO_TIME);

        try (AudioDevice audio = platform.openAudio()) {
            Assertions.assertInstanceOf(SilentAudioDevice.class, audio);
            Assertions.assertEquals(AUDIO_TIME, audio.getTime());
        }

        Assertions.assertSame(SoundCodecs.WAVE, platform.getSoundCodecs());
        Assertions.assertSame(VideoDecoder.NONE, platform.getVideoDecoder());
        Assertions.assertSame(PlatformExtras.NONE, platform.getExtras());
        Assertions.assertNull(platform.getExtras().findPointerSpeed());
        Assertions.assertNull(platform.getExtras().findTickClock());
    }

    @Test
    void platform_reads_outline_fonts_with_the_jdk() throws IOException {
        try (OutlineFont font = new HeadlessPlatform().getOutlineFontReader().read(TestFontUtils.createFont())) {
            Assertions.assertInstanceOf(AwtOutlineFont.class, font);
            Assertions.assertEquals(TestFontUtils.A_ADVANCE, font.getAdvance(TestFontUtils.LETTER_A));
        }
    }
}
