package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.client.audio.AudioDevice;
import org.fogofwarlabs.sc4j.engine.client.audio.AudioMixer;
import org.fogofwarlabs.sc4j.engine.client.audio.SilentAudioDevice;
import org.fogofwarlabs.sc4j.engine.client.cursor.CursorSurface;
import org.fogofwarlabs.sc4j.engine.client.display.DisplayScale;
import org.fogofwarlabs.sc4j.engine.client.host.*;
import org.fogofwarlabs.sc4j.engine.client.platform.ClientPlatform;
import org.fogofwarlabs.sc4j.engine.client.render.DeviceCanvas;
import org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ModRun;
import org.fogofwarlabs.sc4j.engine.profile.ProfileSection;
import org.fogofwarlabs.sc4j.manifest.settings.DisplayMode;
import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

/**
 * Runs a mod's client on a window of a {@link ClientPlatform}: the engine's main loop of every mod with a client.
 * <p>
 * It opens the platform's host and a window titled with the manifest's name in the user's locale, at the size and in the display mode of the
 * run's engine settings ({@link EngineSettings}), the window's {@link ClientDisplay}, the {@link DeviceCanvas} of the window's
 * {@link GraphicsDevice}, the platform's audio (or silence without a usable output), the window's cursor surface and the window input (with the
 * client's double-press detector and input clock, {@link SceneClient#getDoublePresses}, {@link SceneClient#readInputTime}). It starts the mod's
 * first scene on a {@link SceneClient}, which also runs the input script of the launch request ({@link LaunchRequest#getInputScript()}), and
 * runs the frames on the {@link ClientHost} until the window is closed or a scene asks the client to end. Then it closes the scenes, the cursor
 * surface, the audio, the canvas, the display and the host in reverse order.
 * <p>
 * Each frame hands the polled input to the scenes, runs the client's frame on the framebuffer and presents it, at the vertical sync and under
 * the frame limit in effect ({@link ClientDisplay#getAppliedVsync}, {@link ClientDisplay#getAppliedFrameLimit}). A frame the scene skipped
 * ({@link SceneClient#skipFrame}) is neither presented nor paced; the next frame polls the window events and runs at once. A scene that works
 * for longer than a frame presents frames of its own in between ({@link SceneClient#presentFrame}).
 * <p>
 * The client's display scale is the window's content scale, read every frame, times the interface scale of the settings.
 * <p>
 * The host measures each pass in the client's profile ({@link SceneClient#getProfile()}); the shell times the present in its
 * {@value #PRESENT_SECTION} section and sets the profile's budget to the frame time of the frame limit in effect, none without a limit. A pass
 * that only waited for window events (minimized) is not counted.
 */
public final class ClientShell implements HostApplication {
    /**
     * The name of the profile section of a frame's present, which includes the wait for the vertical sync.
     */
    public static final @NotNull String PRESENT_SECTION = "present";

    private static final @NotNull Logger LOGGER = Logger.of(ClientShell.class);

    private static final double MILLISECONDS_PER_SECOND = 1000.0;
    /**
     * The longest wait for a window event in seconds while the window has no framebuffer (minimized).
     */
    private static final double MINIMIZED_WAIT_SECONDS = 0.1;

    /**
     * Runs the client until the window is closed or a scene asks it to end.
     *
     * @param platform the client platform of the window and the devices
     * @param run      the mod's run
     * @param request  the launch request of the run
     * @param factory  the mod's factory of the first scene
     * @throws ModException             if the mod refuses the launch request
     * @throws IOException              if a scene cannot read a resource it opens or draws, or the input script cannot be read
     * @throws IllegalArgumentException if a step of the input script is malformed
     * @throws IllegalStateException    if the window cannot be opened
     */
    public static void run(@NotNull ClientPlatform platform, @NotNull ModRun run, @NotNull LaunchRequest request, @NotNull ClientFactory factory) throws ModException, IOException {
        ModContext context = run.getContext();
        SettingValues settings = context.getSettings();
        String title = context.getManifest().getName().get(context.getLocale().toLanguageTag());
        int width = settings.get(EngineSettings.WINDOW_WIDTH);
        int height = settings.get(EngineSettings.WINDOW_HEIGHT);
        WindowSettings windowSettings = WindowSettings.builder(title, width, height).setScaledToMonitor(true).build();

        try (ClientHost host = platform.createHost()) {
            HostWindow window = host.createWindow(windowSettings);
            GraphicsDevice device = window.getGraphicsDevice();

            LOGGER.info("GRAPHICS: {0} on {1}", device.getCapabilities().getDescription(), platform.getName());

            try (ClientDisplay display = new ClientDisplay(window, settings);
                 DeviceCanvas canvas = device.createCanvas();
                 AudioMixer audio = new AudioMixer(openAudio(platform));
                 CursorSurface cursor = window.createCursorSurface();
                 SceneClient client = new SceneClient(platform, run, request, display, canvas, audio, cursor)) {
                WindowInput input = window.createInput(client::handleInput, client.getDoublePresses(), client::readInputTime);
                ClientShell shell = new ClientShell(host, display, input, client);

                client.setDisplayScale(DisplayScale.of(window.getContentScale(), client.getDisplayScale().getUserScale()));
                client.start(factory);

                if (display.getDisplayMode() == DisplayMode.WINDOWED) {
                    window.center();
                }

                window.show();
                host.run(window, shell);
            }
        }
    }

    private static @NotNull AudioDevice openAudio(@NotNull ClientPlatform platform) {
        try {
            return platform.openAudio();
        } catch (RuntimeException | LinkageError exception) {
            LOGGER.warning("SOUND DISABLED: {0}", exception.getMessage());

            return new SilentAudioDevice(System::nanoTime);
        }
    }


    private final @NotNull ClientHost host;
    private final @NotNull ClientDisplay display;
    private final @NotNull WindowInput input;

    private final @NotNull SceneClient client;
    private final @NotNull ProfileSection presentSection;

    private ClientShell(@NotNull ClientHost host, @NotNull ClientDisplay display, @NotNull WindowInput input, @NotNull SceneClient client) {
        this.host    = host;
        this.display = display;
        this.input   = input;

        this.client         = client;
        this.presentSection = client.getPresentSection();
    }

    /**
     * Returns the frame rate limit of the frame just run; the host reads it after a presented frame.
     *
     * @return the frame limit in effect ({@link ClientDisplay#getAppliedFrameLimit}), {@code 0} while only the vertical sync paces the frames
     */
    @Override
    public int getFrameRateLimit() {
        return this.display.getAppliedFrameLimit();
    }

    /**
     * Returns the profile of the application's frames, in which the host measures each pass of its loop as a frame with the
     * {@value ClientHost#EVENTS_SECTION} and {@value ClientHost#PACE_SECTION} sections ({@link ClientHost#run}). The host reads it once per
     * run.
     *
     * @return the client's profile with its host sections ({@link SceneClient#getHostProfile()})
     */
    @Override
    public @NotNull HostProfile getProfile() {
        return this.client.getHostProfile();
    }


    /**
     * Runs one frame: input, simulation, drawing and presenting.
     * <p>
     * The window events were polled before; the client runs its frame on the framebuffer, which the window presents unless the scene skipped
     * the frame ({@link SceneClient#skipFrame}). While the window has no framebuffer (minimized) the frame waits for window events and draws
     * nothing.
     *
     * @return what the frame did
     * @throws IOException if the frame cannot read or write a file it needs
     */
    @Override
    public @NotNull FrameResult runFrame() throws IOException {
        HostWindow window = this.display.getWindow();
        int width = window.getFramebufferWidth();
        int height = window.getFramebufferHeight();

        if (width <= 0 || height <= 0) {
            this.host.waitEvents(MINIMIZED_WAIT_SECONDS);
            this.client.getProfile().cancelFrame();

            return this.client.isQuitRequested() ? FrameResult.LAST : FrameResult.SKIPPED;
        }

        int limit = this.display.getAppliedFrameLimit();

        this.client.getProfile().setBudget(limit > 0 ? TimeUnit.SECONDS.toNanos(1) / limit : 0L);

        this.input.refreshSurfaceSize();
        this.updateDisplayScale();

        FrameResult result = this.client.runFrame(Math.round(this.host.getTime() * MILLISECONDS_PER_SECOND), width, height);

        if (result.isPresented()) {
            this.presentSection.begin();

            try {
                window.present();
            } finally {
                this.presentSection.end();
            }
        }

        if (result == FrameResult.LAST) {
            window.requestClose();
        }

        return result;
    }

    private void updateDisplayScale() {
        float contentScale = this.display.getWindow().getContentScale();
        DisplayScale current = this.client.getDisplayScale();

        if (contentScale != current.getContentScale()) {
            this.client.setDisplayScale(DisplayScale.of(contentScale, current.getUserScale()));
        }
    }
}
