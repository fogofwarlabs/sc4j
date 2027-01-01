package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.permission.ClosedToMods;
import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.fogofwarlabs.sc4j.engine.app.control.ClientControl;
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
import java.util.concurrent.locks.LockSupport;

/**
 * Runs a mod's client on a window of a {@link ClientPlatform}: the engine's main loop of every mod with a client.
 * <p>
 * It opens the platform's host and a window titled with the manifest's name in the user's locale, at the size and in the display mode of the
 * run's engine settings ({@link EngineSettings}), the window's {@link ClientDisplay}, the {@link DeviceCanvas} of the window's
 * {@link GraphicsDevice}, the platform's audio (or silence without a usable output), the window's cursor surface and the window input (with the
 * client's double-press detector and input clock, {@link SceneClient#getDoublePresses}, {@link SceneClient#readInputTime}). A hidden client
 * ({@link LaunchRequest#isHidden()}) keeps its window hidden and is silent. It starts the mod's first scene on a {@link SceneClient}, which
 * also runs the input script of the launch request ({@link LaunchRequest#findInputScript()}), and runs the frames on the {@link ClientHost}
 * until the window is closed or a scene asks the client to end. Then it closes the scenes, the cursor surface, the audio, the canvas, the
 * display and the host in reverse order.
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
 * that draws no frame (minimized) is not counted; it updates the scenes and waits a short time for window events.
 * <p>
 * If the client has a control ({@link SceneClient#findControl()}), the shell prints the WebSocket address of the control to the standard output
 * after the client started. The {@link FrameDriver} of the client determines how the shell waits between two frames ({@link FrameDriver#getWait}).
 */
public final class ClientShell implements HostApplication {
    /**
     * The name of the profile section of a frame's present, which includes the wait for the vertical sync.
     */
    public static final @NotNull String PRESENT_SECTION = "present";

    private static final @NotNull Logger LOGGER = Logger.of(ClientShell.class);

    private static final double MILLIS_PER_SECOND = 1000.0;
    /**
     * The longest wait for a window event in seconds between two frames ({@link FrameDriver.Wait#EVENTS}).
     */
    private static final double EVENT_WAIT_SECONDS = 0.01;
    /**
     * The time between two frames for {@link FrameDriver.Wait#SHORT}.
     */
    private static final long SHORT_WAIT_NANOS = TimeUnit.MILLISECONDS.toNanos(1);

    private static final @NotNull String CONTROL_LINE_PREFIX = "SC4J control: ";

    /**
     * Runs the client until the window is closed or a scene asks it to end.
     *
     * @param platform the client platform of the window and the devices
     * @param run      the mod's run
     * @param request  the launch request of the run
     * @param factory  the mod's factory of the first scene
     * @param prompt   the prompt of the run, over which the window steps aside
     * @throws ModException             if the mod refuses the launch request
     * @throws IOException              if a scene resource or the input script cannot be read, or the control port cannot be opened
     * @throws IllegalArgumentException if a step of the input script is malformed
     * @throws IllegalStateException    if the window cannot be opened
     */
    @ClosedToMods("It takes the prompt that asks the user.")
    public static void run(@NotNull ClientPlatform platform, @NotNull ModRun run, @NotNull LaunchRequest request, @NotNull ClientFactory factory,
                           @NotNull ClientUserPrompt prompt) throws ModException, IOException {
        ModContext context = run.getContext();
        SettingValues settings = context.getSettings();
        String title = context.getManifest().getName().get(context.getLocale().toLanguageTag());
        int width = settings.get(EngineSettings.WINDOW_WIDTH);
        int height = settings.get(EngineSettings.WINDOW_HEIGHT);
        WindowSettings windowSettings = new WindowSettings.Builder(title, width, height)
                .setScaledToMonitor(true)
                .setHidden(request.isHidden())
                .build();

        try (ClientHost host = platform.createHost()) {
            HostWindow window = host.createWindow(windowSettings);
            GraphicsDevice device = window.getGraphicsDevice();

            LOGGER.info("GRAPHICS: {0} on {1}", device.getCapabilities().getDescription(), platform.getName());

            try (ClientDisplay display = new ClientDisplay(window, settings);
                 DeviceCanvas canvas = device.createCanvas();
                 AudioMixer audio = new AudioMixer(openAudio(platform, request));
                 CursorSurface cursor = window.createCursorSurface();
                 SceneClient client = new SceneClient(platform, run, request, display, canvas, audio, cursor)) {
                WindowInput input = window.createInput(client::handleWindowInput, client.getDoublePresses(), client::readInputTime);
                ClientShell shell = new ClientShell(host, display, input, client, prompt);

                client.setDisplayScale(DisplayScale.of(window.getContentScale(), client.getDisplayScale().getUserScale()));
                client.start(factory);
                printControlAddress(client);

                if (display.getAppliedDisplayMode() == DisplayMode.WINDOWED) {
                    window.center();
                }

                window.show();
                host.run(window, shell);
            }
        }
    }

    /**
     * Prints the WebSocket address of the client's control as one line on the standard output. Does nothing without a control.
     */
    private static void printControlAddress(@NotNull SceneClient client) {
        ClientControl control = client.findControl();

        if (control != null) {
            System.out.println(CONTROL_LINE_PREFIX + control.getSocketUrl());
            System.out.flush();
        }
    }

    private static @NotNull AudioDevice openAudio(@NotNull ClientPlatform platform, @NotNull LaunchRequest request) {
        if (request.isHidden()) {
            return new SilentAudioDevice(System::nanoTime);
        }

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

    private final @NotNull ClientUserPrompt prompt;

    private ClientShell(@NotNull ClientHost host, @NotNull ClientDisplay display, @NotNull WindowInput input, @NotNull SceneClient client,
                        @NotNull ClientUserPrompt prompt) {
        this.host    = host;
        this.display = display;
        this.input   = input;

        this.client         = client;
        this.presentSection = client.getPresentSection();

        this.prompt = prompt;
    }

    /**
     * Returns the frame rate limit of the frame just run; the host reads it after a presented frame.
     *
     * @return the frame limit in effect ({@link ClientDisplay#getAppliedFrameLimit}), {@code 0} for {@link FrameDriver.Wait#NONE} and {@link FrameDriver.Wait#SHORT} or without a limit
     */
    @Override
    public int getFrameRateLimit() {
        return switch (this.client.getDriver().getWait(false)) {
            case NONE, SHORT -> 0;
            case EVENTS, FRAME_LIMIT -> this.display.getAppliedFrameLimit();
        };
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
     * Called when the window was asked to close, before the next frame. The current scene decides ({@link ClientScene#handleCloseRequest}).
     *
     * @return {@code true} to keep the window open, for example to ask the player first, {@code false} to end the loop
     */
    @Override
    public boolean handleCloseRequest() {
        return this.client.handleCloseRequest();
    }

    /**
     * Runs one frame: input, simulation, drawing and presenting.
     * <p>
     * The window first steps aside for a waiting question of the mod or comes back after its answer ({@link ClientUserPrompt#update}). The window
     * events were polled before; the client runs its frame on the framebuffer, which the window presents unless the scene skipped the frame
     * ({@link SceneClient#skipFrame}). While the window has no framebuffer (minimized) the client runs its frame without drawing. After the
     * frame the shell waits shortly, for window events or a fixed time, if the driver of the frames requires it ({@link FrameDriver.Wait}).
     *
     * @return what the frame did
     * @throws IOException if the frame cannot read or write a file it needs
     */
    @OpenToMods("The window of the game itself.")
    @Override
    public @NotNull FrameResult runFrame() throws IOException {
        HostWindow window = this.display.getWindow();
        int width = window.getFramebufferWidth();
        int height = window.getFramebufferHeight();

        this.prompt.update(window);

        if (width <= 0 || height <= 0) {
            FrameResult result = this.client.runFrame(this.readTime(), width, height);

            this.waitForNextFrame(true);
            this.client.getProfile().cancelFrame();

            return result;
        }

        int limit = this.display.getAppliedFrameLimit();

        this.client.getProfile().setBudget(limit > 0 ? TimeUnit.SECONDS.toNanos(1) / limit : 0L);

        this.input.refreshSurfaceSize();
        this.updateDisplayScale();

        FrameResult result = this.client.runFrame(this.readTime(), width, height);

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
        } else {
            this.waitForNextFrame(false);
        }

        return result;
    }

    private void waitForNextFrame(boolean minimized) {
        switch (this.client.getDriver().getWait(minimized)) {
            case EVENTS -> this.host.waitEvents(EVENT_WAIT_SECONDS);
            case SHORT -> LockSupport.parkNanos(SHORT_WAIT_NANOS);
            case NONE, FRAME_LIMIT -> {
            }
        }
    }

    private long readTime() {
        return Math.round(this.host.getTime() * MILLIS_PER_SECOND);
    }

    private void updateDisplayScale() {
        float contentScale = this.display.getWindow().getContentScale();
        DisplayScale current = this.client.getDisplayScale();

        if (contentScale != current.getContentScale()) {
            this.client.setDisplayScale(DisplayScale.of(contentScale, current.getUserScale()));
        }
    }
}
