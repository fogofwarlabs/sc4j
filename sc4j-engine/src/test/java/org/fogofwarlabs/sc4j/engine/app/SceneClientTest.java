package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.permission.PermissionDeniedException;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.engine.client.audio.AudioBus;
import org.fogofwarlabs.sc4j.engine.client.audio.AudioMixer;
import org.fogofwarlabs.sc4j.engine.client.audio.SilentAudioDevice;
import org.fogofwarlabs.sc4j.engine.client.cursor.HeadlessCursorSurface;
import org.fogofwarlabs.sc4j.engine.client.display.DisplayScale;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.host.FrameResult;
import org.fogofwarlabs.sc4j.engine.client.host.PointerClip;
import org.fogofwarlabs.sc4j.engine.client.host.TextComposition;
import org.fogofwarlabs.sc4j.engine.client.input.*;
import org.fogofwarlabs.sc4j.engine.client.platform.HeadlessHostWindow;
import org.fogofwarlabs.sc4j.engine.client.platform.HeadlessPlatform;
import org.fogofwarlabs.sc4j.engine.client.platform.HeadlessTextInputMethod;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.render.RenderPass;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.client.ui.TextInput;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ModFiles;
import org.fogofwarlabs.sc4j.engine.mod.ModRun;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PictureCodecs;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelStorage;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.manifest.settings.*;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesFile;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * Tests the scene flow of an engine-only client without a window: scene switches and the last frame, pointer input at a display scale,
 * scene render passes, frame limits and display overrides, skipped and hidden frames, the frame lane, saved settings, text composition and dropped
 * files, saved frames, client-wide input handlers, bus volumes, input scripts and the pointer clip of a running drag.
 */
final class SceneClientTest {
    private static final int RED = 0xFF0000FF;
    private static final int BLUE = 0x0000FFFF;

    private static final long FRAME_TIME = 16;
    private static final int LOGICAL_WIDTH = 800;
    private static final int LOGICAL_HEIGHT = 480;
    private static final int SQUARE_LEFT = 100;
    private static final int SQUARE_SIZE = 50;

    private static final float POINTER_X = 120;
    private static final float POINTER_Y = 80;
    private static final float TOLERANCE = 0.01f;

    private static final int CLIP_LEFT = 50;
    private static final int CLIP_TOP = 40;
    private static final int CLIP_RIGHT = 300;
    private static final int CLIP_BOTTOM = 200;

    private static final int GAME_FRAME_LIMIT = 120;
    private static final int MENU_FRAME_LIMIT = 30;
    private static final int DOUBLE_PRESS_INTERVAL = 300;
    private static final long INPUT_TIME = 1234;
    private static final int LOADING_STEPS = 2;

    private static final int MUSIC_VOLUME = 30;
    private static final int SOUND_VOLUME = 60;
    private static final int FULL_VOLUME = 100;
    private static final int CHANGED_VOICE_VOLUME = 30;
    private static final float PERCENT = 100f;
    private static final float HALF_FADE = 0.5f;

    private static final int OPTION_VOLUME_DEFAULT = 70;
    private static final int CHANGED_OPTION_VOLUME = 40;
    private static final @NotNull SettingKey<Integer> OPTION_VOLUME = SettingKey.of("musicVolume", Integer.class);
    private static final @NotNull SettingKey<Boolean> OPTION_ENABLED = SettingKey.of("music", Boolean.class);

    private static final @NotNull String INSTALL_FOLDER = "install";
    private static final @NotNull String CONTENTS = "contents";

    private static final int TEXT_LIMIT = 16;
    private static final float TEXT_INPUT_SIZE = 40;
    /**
     * A composed Hangul syllable.
     */
    private static final @NotNull String COMPOSED = "\uD55C";

    private static final @NotNull HeadlessPlatform PLATFORM = new HeadlessPlatform();

    /**
     * Fills a square of fixed logical size and records the pointer positions it receives; it needs a logical area of a given size.
     */
    private static final class SquareScene implements ClientScene {
        private final int minimumWidth;
        private final int minimumHeight;

        private final @NotNull List<float @NotNull []> pointers;

        private SquareScene(int minimumWidth, int minimumHeight) {
            this.minimumWidth  = minimumWidth;
            this.minimumHeight = minimumHeight;

            this.pointers = new ArrayList<>();
        }

        @Override
        public int getMinimumWidth() {
            return this.minimumWidth;
        }

        @Override
        public int getMinimumHeight() {
            return this.minimumHeight;
        }

        @Override
        public void open(@NotNull SceneClient context) {
        }

        @Override
        public void update(long time) {
        }

        @Override
        public void draw(@NotNull Canvas surface) {
            surface.fillRectangle(SQUARE_LEFT, SQUARE_LEFT, SQUARE_SIZE, SQUARE_SIZE, RED);
        }

        @Override
        public boolean handleInput(@NotNull InputEvent event) {
            this.pointers.add(new float[]{event.getX(), event.getY()});

            return true;
        }

        @Override
        public void close() {
        }
    }

    /**
     * Records what the client does with a scene and fills the frame with its colour.
     */
    private static final class RecordingScene implements ClientScene {
        private final @NotNull String name;
        private final int color;
        private final @NotNull List<@NotNull String> events;

        private RecordingScene(@NotNull String name, int color, @NotNull List<@NotNull String> events) {
            this.name   = name;
            this.color  = color;
            this.events = events;
        }

        @Override
        public void open(@NotNull SceneClient context) {
            this.events.add(this.name + " open");
        }

        @Override
        public void update(long time) {
            this.events.add(this.name + " update " + time);
        }

        @Override
        public void draw(@NotNull Canvas surface) {
            surface.fillRectangle(0, 0, surface.getWidth(), surface.getHeight(), this.color);
        }

        @Override
        public boolean handleInput(@NotNull InputEvent event) {
            this.events.add(this.name + " input " + event.getKey());

            return true;
        }

        @Override
        public void close() {
            this.events.add(this.name + " close");
        }
    }

    /**
     * Takes text while asked to and records the composition events and file drops it receives; it shows a composition while asked to.
     */
    private static final class TypingScene implements ClientScene {
        private final @NotNull List<@NotNull String> events;

        private boolean takingText;
        private boolean showing;

        private TypingScene(@NotNull List<@NotNull String> events) {
            this.events = events;

            this.takingText = false;
            this.showing    = true;
        }

        @Override
        public void open(@NotNull SceneClient context) {
        }

        @Override
        public void update(long time) {
        }

        @Override
        public void draw(@NotNull Canvas surface) {
        }

        @Override
        public boolean handleInput(@NotNull InputEvent event) {
            switch (event.getType()) {
                case COMPOSITION_CHANGED -> {
                    TextComposition composition = event.findComposition();

                    this.events.add("changed " + (composition != null ? composition.getText() : ""));

                    return this.showing;
                }
                case COMPOSITION_COMMITTED -> this.events.add("committed " + event.getText());
                case COMPOSITION_CANCELLED -> this.events.add("cancelled");
                case FILES_DROPPED -> {
                    List<String> names = event.getFiles().stream().map(LocalFile::getName).toList();

                    this.events.add("dropped " + names + " at " + (int) event.getX() + "," + (int) event.getY());
                }
                default -> {
                    return false;
                }
            }

            return true;
        }

        @Override
        public boolean isTakingText() {
            return this.takingText;
        }

        @Override
        public void close() {
        }
    }

    /**
     * Renders the frame with a pass of its own, shows a game, and loads in its first update for a few steps, presenting a frame after each.
     */
    private static final class RenderedScene implements ClientScene {
        private final @NotNull List<@NotNull String> events;
        private final @NotNull List<@NotNull GraphicsDevice> devices;

        private @Nullable SceneClient client;
        private boolean loaded;

        private RenderedScene(@NotNull List<@NotNull String> events) {
            this.events  = events;
            this.devices = new ArrayList<>();

            this.client = null;
            this.loaded = false;
        }

        @Override
        public @NotNull FrameContext getFrameContext() {
            return FrameContext.GAME;
        }

        @Override
        public @NotNull FrameRenderer findFrameRenderer() {
            return (device, surface) -> {
                RenderPass pass = device.beginPass(device.getWindowTarget());

                pass.clear(0, 0, 0, 1, 1);
                pass.end();

                this.devices.add(device);
                this.events.add("render " + surface.getFramebufferWidth());
            };
        }

        @Override
        public void open(@NotNull SceneClient context) {
            this.client = context;
        }

        @Override
        public void update(long time) {
            SceneClient current = this.client;

            if (this.loaded || current == null) {
                return;
            }

            this.loaded = true;

            for (int step = 0; step < LOADING_STEPS; step++) {
                this.events.add("load " + step);

                try {
                    current.presentFrame();
                } catch (IOException exception) {
                    throw Exceptions.newUncheckedIOException(exception);
                }
            }
        }

        @Override
        public void draw(@NotNull Canvas surface) {
            this.events.add("draw");
        }

        @Override
        public void close() {
        }
    }

    /**
     * Records its updates and draws, and skips the drawing and the present of every second frame, as a scene with a draw throttle of its own.
     */
    private static final class ThrottledScene implements ClientScene {
        private final @NotNull List<@NotNull String> events;

        private @Nullable SceneClient client;
        private int updates;

        private ThrottledScene(@NotNull List<@NotNull String> events) {
            this.events = events;

            this.client  = null;
            this.updates = 0;
        }

        @Override
        public void open(@NotNull SceneClient context) {
            this.client = context;
        }

        @Override
        public void update(long time) {
            SceneClient current = this.client;

            this.updates++;
            this.events.add("update " + time);

            if (current != null && this.updates % 2 == 0) {
                current.skipFrame();
            }
        }

        @Override
        public void draw(@NotNull Canvas surface) {
            this.events.add("draw");
        }

        @Override
        public void close() {
        }
    }

    /**
     * Keeps the pointer in a rectangle and ends on any release.
     */
    private static final class ClippedDrag implements PointerDrag {
        private final @Nullable PointerClip clip;

        private ClippedDrag(@Nullable PointerClip clip) {
            this.clip = clip;
        }

        @Override
        public @Nullable PointerClip findClip() {
            return this.clip;
        }

        @Override
        public void move(float x, float y) {
        }

        @Override
        public boolean release(@NotNull InputEvent event) {
            return true;
        }

        @Override
        public void cancel() {
        }
    }

    /**
     * Begins a drag in the client's pointer capture on each press.
     */
    private static final class DraggingScene implements ClientScene {
        private final @NotNull PointerDrag drag;

        private @Nullable SceneClient client;

        private DraggingScene(@NotNull PointerDrag drag) {
            this.drag = drag;

            this.client = null;
        }

        @Override
        public void open(@NotNull SceneClient context) {
            this.client = context;
        }

        @Override
        public void update(long time) {
        }

        @Override
        public void draw(@NotNull Canvas surface) {
        }

        @Override
        public boolean handleInput(@NotNull InputEvent event) {
            SceneClient current = this.client;

            if (current == null || event.getType() != InputEvent.Type.BUTTON_PRESSED) {
                return false;
            }

            current.getLayers().getPointerCapture().begin(this.drag);

            return true;
        }

        @Override
        public void close() {
        }
    }

    /**
     * Creates the in-game options of a run: a music volume and its on/off switch, on by default.
     */
    private static @NotNull SettingValues createOptions() throws SettingValuesException {
        return SettingValues.ofDefaults(SettingsSchema.of(List.of(
                new IntegerSetting(OPTION_VOLUME.getName(), LocalizedText.of(Map.of("en", "Music volume")), null, false, OPTION_VOLUME_DEFAULT, null,
                                   0, FULL_VOLUME),
                new BooleanSetting(OPTION_ENABLED.getName(), LocalizedText.of(Map.of("en", "Music")), null, false, true, null)
        )));
    }

    /**
     * Creates a client-wide input handler that records the keys it sees and takes those of one key.
     */
    private static @NotNull InputHandler createHandler(@NotNull List<@NotNull String> events, @NotNull String name, @Nullable Key taken) {
        return event -> {
            events.add(name + " " + event.getKey());

            return taken != null && event.getKey() == taken;
        };
    }

    private static void runToTheEnd(@NotNull SceneClient client) throws IOException {
        long time = 0;

        while (client.runFrame(time, LOGICAL_WIDTH, LOGICAL_HEIGHT) != FrameResult.LAST) {
            time += FRAME_TIME;
        }
    }


    @Test
    void scene_client_switches_and_ends_with_the_scenes_of_the_mod(@TempDir @NotNull Path storage) throws ManifestException,
                                                                                                          ModException,
                                                                                                          IOException {
        List<String> events = new ArrayList<>();
        RecordingScene menu = new RecordingScene("menu", RED, events);
        RecordingScene game = new RecordingScene("game", BLUE, events);
        ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of());
             SceneClient client = ClientLaunchScenario.createClient(host, canvas)) {
            client.start(started -> menu);

            Assertions.assertThrows(IllegalStateException.class, () -> client.start(started -> game));

            Assertions.assertEquals(FrameResult.PRESENTED, client.runFrame(FRAME_TIME, ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT));
            Assertions.assertTrue(client.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.ENTER, 0)));

            client.getScenes().replace(game);

            Assertions.assertSame(menu, client.getScenes().findScene(), "a requested scene waits for the next frame");

            client.runFrame(FRAME_TIME * 2, ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);

            Assertions.assertSame(game, client.getScenes().findScene());
            Assertions.assertEquals(FRAME_TIME * 2, client.getTime());

            client.requestQuit();

            Assertions.assertEquals(FrameResult.LAST, client.runFrame(FRAME_TIME * 3, ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT));
        }

        Assertions.assertEquals(List.of("menu open", "menu update 16", "menu input ENTER", "game open", "menu close", "game update 32",
                                        "game update 48", "game close"), events);
    }

    @ParameterizedTest
    @ValueSource(floats = {1.0f, 1.5f, 2.0f})
    void scene_client_takes_the_pointer_in_logical_units_at_a_display_scale(float scale, @TempDir @NotNull Path storage) throws ManifestException,
                                                                                                                                ModException,
                                                                                                                                IOException {
        int framebufferWidth = Math.round(LOGICAL_WIDTH * scale);
        int framebufferHeight = Math.round(LOGICAL_HEIGHT * scale);
        SquareScene scene = new SquareScene(0, 0);
        ImageCanvas canvas = new ImageCanvas(framebufferWidth, framebufferHeight);
        HeadlessCursorSurface cursor = new HeadlessCursorSurface();

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of());
             ClientDisplay display = ClientDisplay.createOffscreen(PLATFORM, host.getRun().getContext().getSettings(),
                                                                   framebufferWidth, framebufferHeight);
             SceneClient client = new SceneClient(PLATFORM, host.getRun(), LaunchRequest.CLIENT, display, canvas,
                                                  new AudioMixer(new SilentAudioDevice(() -> 0)), cursor)) {
            client.setDisplayScale(DisplayScale.of(scale, 1));
            client.start(started -> scene);
            client.runFrame(FRAME_TIME, framebufferWidth, framebufferHeight);

            Assertions.assertEquals(LOGICAL_WIDTH, client.getWidth());
            Assertions.assertEquals(LOGICAL_HEIGHT, client.getHeight());
            Assertions.assertEquals(Math.round(scale), cursor.getScale());

            client.handleInput(InputEvent.createPointerMoved(POINTER_X * scale, POINTER_Y * scale));
            client.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.ENTER, 0));
        }

        Assertions.assertEquals(POINTER_X, scene.pointers.getFirst()[0], TOLERANCE);
        Assertions.assertEquals(POINTER_Y, scene.pointers.getFirst()[1], TOLERANCE);
        Assertions.assertEquals(2, scene.pointers.size(), "a key event reaches the scene too");
    }

    @ParameterizedTest
    @CsvSource({"1280, 720, 1.0, 1232, 680", "1920, 1080, 2.0, 1232, 712", "1280, 720, 2.0, 1232, 712", "1280, 720, 3.0, 0, 0",
                "2560, 1440, 2.0, 1232, 712"})
    void scene_client_lowers_the_display_scale_until_the_scene_and_the_engine_minimum_fit(int framebufferWidth, int framebufferHeight,
                                                                                          float scale, int minimumWidth, int minimumHeight,
                                                                                          @TempDir @NotNull Path storage) throws ManifestException,
                                                                                                                                 ModException,
                                                                                                                                 IOException {
        SquareScene scene = new SquareScene(minimumWidth, minimumHeight);
        ImageCanvas canvas = new ImageCanvas(framebufferWidth, framebufferHeight);
        HeadlessCursorSurface cursor = new HeadlessCursorSurface();
        int neededWidth = Math.max(minimumWidth, UiSurface.MINIMUM_WIDTH);
        int neededHeight = Math.max(minimumHeight, UiSurface.MINIMUM_HEIGHT);
        int windowWidth = Math.round(framebufferWidth / scale);
        int windowHeight = Math.round(framebufferHeight / scale);

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of());
             ClientDisplay display = ClientDisplay.createOffscreen(PLATFORM, host.getRun().getContext().getSettings(),
                                                                   framebufferWidth, framebufferHeight);
             SceneClient client = new SceneClient(PLATFORM, host.getRun(), LaunchRequest.CLIENT, display, canvas,
                                                  new AudioMixer(new SilentAudioDevice(() -> 0)), cursor)) {
            client.setDisplayScale(DisplayScale.of(scale, 1));
            client.start(started -> scene);
            client.runFrame(FRAME_TIME, framebufferWidth, framebufferHeight);

            UiSurface surface = client.findSurface();

            Assertions.assertNotNull(surface);
            Assertions.assertTrue(client.getWidth() >= neededWidth && client.getHeight() >= neededHeight,
                                  "the logical area " + surface + " holds " + neededWidth + "x" + neededHeight);
            Assertions.assertTrue(client.getWidth() >= windowWidth && client.getHeight() >= windowHeight, "the scale is never raised");
            Assertions.assertTrue(client.getWidth() == Math.max(neededWidth, windowWidth) ||
                                  client.getHeight() == Math.max(neededHeight, windowHeight),
                                  "the scale is lowered no further than the scene needs: " + surface);
            Assertions.assertEquals(Math.round(scale), cursor.getScale(), "the pointer keeps the window's scale");

            client.handleInput(InputEvent.createPointerMoved(surface.toFramebufferX(POINTER_X), surface.toFramebufferY(POINTER_Y)));
        }

        Assertions.assertEquals(POINTER_X, scene.pointers.getFirst()[0], TOLERANCE);
        Assertions.assertEquals(POINTER_Y, scene.pointers.getFirst()[1], TOLERANCE);
    }

    @Test
    void scene_client_follows_the_engine_settings_of_the_run(@TempDir @NotNull Path storage) throws ManifestException, ModException, IOException {
        ImageCanvas canvas = new ImageCanvas(LOGICAL_WIDTH, LOGICAL_HEIGHT);

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of());
             SceneClient client = new SceneClient(host.getRun(), LaunchRequest.CLIENT, canvas, new AudioMixer(new SilentAudioDevice(() -> 0)))) {
            SettingValues settings = host.getRun().getContext().getSettings();
            ClientDisplay display = client.getDisplay();
            HeadlessHostWindow window = (HeadlessHostWindow) display.getWindow();

            Assertions.assertEquals(1, client.getDisplayScale().getUserScale(), TOLERANCE);
            Assertions.assertEquals(VsyncMode.OFF, window.findVsync());

            settings.set(EngineSettings.UI_SCALE, 150);
            settings.set(EngineSettings.DOUBLE_PRESS_INTERVAL, DOUBLE_PRESS_INTERVAL);
            display.setVsync(VsyncMode.ON);
            display.setDisplayMode(DisplayMode.BORDERLESS);
            display.setWindowSize(1600, 900);
            display.setFrameLimit(FrameContext.GAME, GAME_FRAME_LIMIT);

            Assertions.assertEquals(1.5f, client.getDisplayScale().getUserScale(), TOLERANCE);
            Assertions.assertEquals(DOUBLE_PRESS_INTERVAL, client.getDoublePresses().getTimeLimit());
            Assertions.assertEquals(VsyncMode.ON, window.findVsync());
            Assertions.assertEquals(DisplayMode.BORDERLESS, window.findDisplayMode());
            Assertions.assertEquals(1600, window.getWindowedWidth());
            Assertions.assertEquals(900, window.getWindowedHeight());
            Assertions.assertEquals(GAME_FRAME_LIMIT, display.getFrameLimit(FrameContext.GAME));
            Assertions.assertEquals(GAME_FRAME_LIMIT, settings.get(EngineSettings.GAME_FRAME_LIMIT));
            Assertions.assertEquals(DisplayMode.BORDERLESS, settings.get(EngineSettings.WINDOW_MODE));
            Assertions.assertThrows(IllegalArgumentException.class, () -> display.setFrameLimit(FrameContext.MENU, -1));

            client.setInputClock(() -> INPUT_TIME);

            Assertions.assertEquals(INPUT_TIME, client.readInputTime());
        }
    }

    @Test
    void scene_client_fades_the_master_gain_and_binds_buses_to_the_mods_own_volume_settings(@TempDir @NotNull Path storage) throws ModException,
                                                                                                                                   IOException {
        ImageCanvas canvas = new ImageCanvas(LOGICAL_WIDTH, LOGICAL_HEIGHT);
        AudioMixer mixer = new AudioMixer(new SilentAudioDevice(() -> 0));

        try (ModHost host = ClientLaunchScenario.openHostWithVoiceVolume(storage);
             SceneClient client = new SceneClient(host.getRun(), LaunchRequest.CLIENT, canvas, mixer)) {
            SettingValues settings = host.getRun().getContext().getSettings();
            AudioBus master = mixer.getMasterBus();
            AudioBus voices = mixer.createBus();

            settings.set(EngineSettings.SOUND_VOLUME, SOUND_VOLUME);
            client.setAudioFade(HALF_FADE);

            Assertions.assertEquals(HALF_FADE, client.getAudioFade());
            Assertions.assertEquals(SOUND_VOLUME / PERCENT * HALF_FADE, master.getGain(), TOLERANCE, "the sound volume times the fade");

            settings.set(EngineSettings.SOUND_VOLUME, FULL_VOLUME);

            Assertions.assertEquals(HALF_FADE, master.getGain(), TOLERANCE, "the fade stays when the volume changes");

            client.bindVolume(voices, ClientLaunchScenario.VOICE_VOLUME);

            Assertions.assertEquals(ClientLaunchScenario.VOICE_VOLUME_DEFAULT / PERCENT, voices.getGain(), TOLERANCE, "the mod's own default");

            settings.set(ClientLaunchScenario.VOICE_VOLUME, CHANGED_VOICE_VOLUME);

            Assertions.assertEquals(CHANGED_VOICE_VOLUME / PERCENT, voices.getGain(), TOLERANCE, "the bus follows the setting");
            Assertions.assertTrue(client.unbindVolume(voices));
            Assertions.assertFalse(client.unbindVolume(voices));

            settings.set(ClientLaunchScenario.VOICE_VOLUME, 0);

            Assertions.assertEquals(CHANGED_VOICE_VOLUME / PERCENT, voices.getGain(), TOLERANCE, "an unbound bus keeps its gain");
            Assertions.assertThrows(IllegalArgumentException.class, () -> client.bindVolume(master, ClientLaunchScenario.VOICE_VOLUME));
            Assertions.assertThrows(IllegalArgumentException.class, () -> client.bindVolume(voices, SettingKey.of("missing", Integer.class)));
            Assertions.assertThrows(IllegalArgumentException.class, () -> client.setAudioFade(2));
            Assertions.assertThrows(IllegalArgumentException.class, () -> client.setAudioFade(Float.NaN));
        }
    }

    @Test
    void the_input_script_of_the_launch_request_feeds_input_holds_keys_and_ends_the_client(@TempDir @NotNull Path storage) throws ManifestException,
                                                                                                                                  ModException,
                                                                                                                                  IOException {
        List<String> events = new ArrayList<>();
        ImageCanvas canvas = new ImageCanvas(LOGICAL_WIDTH, LOGICAL_HEIGHT);
        Path script = storage.resolve("steps.txt");

        Files.write(script, List.of("# held Shift", "keydown LEFT_SHIFT", "key ENTER", "wait 1", "keyup LEFT_SHIFT", "exit"));

        LaunchRequest request = new LaunchRequest.Builder().setInputScript(script).build();

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of());
             SceneClient client = new SceneClient(host.getRun(), request, canvas, new AudioMixer(new SilentAudioDevice(() -> 0)))) {
            client.start(started -> new RecordingScene("menu", RED, events));

            Assertions.assertTrue(client.isInputScripted());
            Assertions.assertEquals(FrameResult.PRESENTED, client.runFrame(FRAME_TIME, LOGICAL_WIDTH, LOGICAL_HEIGHT));
            Assertions.assertTrue(client.isKeyDown(Key.LEFT_SHIFT), "a scripted key stays down until the script releases it");
            Assertions.assertFalse(client.isKeyDown(Key.ENTER));
            Assertions.assertEquals(FrameResult.LAST, client.runFrame(FRAME_TIME * 2, LOGICAL_WIDTH, LOGICAL_HEIGHT));
            Assertions.assertFalse(client.isKeyDown(Key.LEFT_SHIFT));
        }

        Assertions.assertEquals(List.of("menu open", "menu input LEFT_SHIFT", "menu input ENTER", "menu input ENTER", "menu update 16",
                                        "menu input LEFT_SHIFT", "menu update 32", "menu close"), events);
    }

    @Test
    void a_wait_of_the_input_script_counts_only_the_drawn_frames(@TempDir @NotNull Path storage) throws ManifestException, ModException, IOException {
        List<String> events = new ArrayList<>();
        ImageCanvas canvas = new ImageCanvas(LOGICAL_WIDTH, LOGICAL_HEIGHT);

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of());
             SceneClient client = ClientLaunchScenario.createClient(host, canvas)) {
            client.start(started -> new ThrottledScene(events));
            client.runInputScript(InputScript.parse(List.of("wait 2", "exit")));

            Assertions.assertEquals(FrameResult.PRESENTED, client.runFrame(FRAME_TIME, LOGICAL_WIDTH, LOGICAL_HEIGHT));
            Assertions.assertEquals(FrameResult.SKIPPED, client.runFrame(FRAME_TIME * 2, LOGICAL_WIDTH, LOGICAL_HEIGHT));
            Assertions.assertEquals(FrameResult.PRESENTED, client.runFrame(FRAME_TIME * 3, LOGICAL_WIDTH, LOGICAL_HEIGHT),
                                    "the skipped frame does not count");
            Assertions.assertEquals(FrameResult.LAST, client.runFrame(FRAME_TIME * 4, LOGICAL_WIDTH, LOGICAL_HEIGHT));
        }
    }

    @Test
    void a_drag_clips_the_pointer_of_the_window_until_it_ends(@TempDir @NotNull Path storage) throws ManifestException, ModException, IOException {
        ImageCanvas canvas = new ImageCanvas(LOGICAL_WIDTH * 2, LOGICAL_HEIGHT * 2);
        InputEvent press = InputEvent.createButtonPressed(PointerButton.LEFT, 0, POINTER_X, POINTER_Y, false);
        PointerClip dragClip = PointerClip.of(CLIP_LEFT, CLIP_TOP, CLIP_RIGHT, CLIP_BOTTOM);
        PointerClip shownClip = PointerClip.of(CLIP_LEFT * 2, CLIP_TOP * 2, CLIP_RIGHT * 2, CLIP_BOTTOM * 2);
        PointerClip ownClip = PointerClip.of(0, 0, LOGICAL_WIDTH * 2, LOGICAL_HEIGHT * 2);
        PointerClip laterClip = PointerClip.of(0, 0, CLIP_RIGHT, CLIP_BOTTOM);
        PointerClip outsideClip = PointerClip.of(0, 0, CLIP_LEFT, CLIP_TOP);

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of());
             SceneClient client = ClientLaunchScenario.createClient(host, canvas)) {
            HeadlessHostWindow window = (HeadlessHostWindow) client.getDisplay().getWindow();

            client.setDisplayScale(DisplayScale.of(2, 1));
            client.start(started -> new DraggingScene(new ClippedDrag(dragClip)));
            client.runFrame(FRAME_TIME, LOGICAL_WIDTH * 2, LOGICAL_HEIGHT * 2);

            client.handleInput(press);

            Assertions.assertEquals(shownClip, window.findPointerClip(), "the rectangle is converted to framebuffer pixels");

            client.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, 0, POINTER_X, POINTER_Y));

            Assertions.assertNull(window.findPointerClip());

            window.setPointerClip(ownClip);
            client.handleInput(press);

            Assertions.assertEquals(shownClip, window.findPointerClip());

            client.getLayers().getPointerCapture().cancel();
            client.runFrame(FRAME_TIME * 2, LOGICAL_WIDTH * 2, LOGICAL_HEIGHT * 2);

            Assertions.assertEquals(ownClip, window.findPointerClip(), "the clip set before the drag comes back");

            client.handleInput(press);
            window.setPointerClip(laterClip);
            client.runFrame(FRAME_TIME * 3, LOGICAL_WIDTH * 2, LOGICAL_HEIGHT * 2);

            Assertions.assertEquals(PointerClip.of(CLIP_LEFT * 2, CLIP_TOP * 2, CLIP_RIGHT, CLIP_BOTTOM), window.findPointerClip(),
                                    "the drag's clip is cut to the window's own clip");

            window.setPointerClip(outsideClip);
            client.runFrame(FRAME_TIME * 4, LOGICAL_WIDTH * 2, LOGICAL_HEIGHT * 2);

            Assertions.assertEquals(outsideClip, window.findPointerClip(), "the window's own clip holds alone beside the drag's rectangle");

            window.setPointerClip(laterClip);

            client.getScenes().replace(new DraggingScene(new ClippedDrag(null)));
            client.runFrame(FRAME_TIME * 5, LOGICAL_WIDTH * 2, LOGICAL_HEIGHT * 2);

            Assertions.assertEquals(laterClip, window.findPointerClip(), "a scene switch gives back the clip set during the drag");

            client.handleInput(press);

            Assertions.assertTrue(client.getLayers().getPointerCapture().isCaptured());
            Assertions.assertEquals(laterClip, window.findPointerClip(), "a drag without a rectangle leaves the window's clip");
        }
    }

    @Test
    void a_hidden_and_a_controlled_client_do_not_clip_the_pointer(@TempDir @NotNull Path storage) throws ManifestException, ModException, IOException {
        ImageCanvas canvas = new ImageCanvas(LOGICAL_WIDTH, LOGICAL_HEIGHT);
        PointerClip dragClip = PointerClip.of(CLIP_LEFT, CLIP_TOP, CLIP_RIGHT, CLIP_BOTTOM);

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of())) {
            try (SceneClient client = ClientLaunchScenario.createClient(host, canvas)) {
                Assertions.assertTrue(client.canClipPointer());
            }

            for (LaunchRequest request : List.of(new LaunchRequest.Builder().setHidden(true).build(),
                                                 new LaunchRequest.Builder().setControlPort(0).build())) {
                try (SceneClient client = ClientLaunchScenario.createClient(host, request, canvas)) {
                    HeadlessHostWindow window = (HeadlessHostWindow) client.getDisplay().getWindow();

                    client.start(started -> new DraggingScene(new ClippedDrag(dragClip)));
                    client.runFrame(FRAME_TIME, LOGICAL_WIDTH, LOGICAL_HEIGHT);
                    client.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, POINTER_X, POINTER_Y, false));

                    Assertions.assertFalse(client.canClipPointer());
                    Assertions.assertNull(window.findPointerClip());
                }
            }
        }
    }

    @Test
    void closing_the_client_gives_the_window_its_own_clip_back(@TempDir @NotNull Path storage) throws ManifestException, ModException, IOException {
        ImageCanvas canvas = new ImageCanvas(LOGICAL_WIDTH, LOGICAL_HEIGHT);
        PointerClip dragClip = PointerClip.of(CLIP_LEFT, CLIP_TOP, CLIP_RIGHT, CLIP_BOTTOM);
        PointerClip ownClip = PointerClip.of(0, 0, LOGICAL_WIDTH, LOGICAL_HEIGHT);
        HeadlessHostWindow window;

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of());
             SceneClient client = ClientLaunchScenario.createClient(host, canvas)) {
            window = (HeadlessHostWindow) client.getDisplay().getWindow();

            window.setPointerClip(ownClip);
            client.start(started -> new DraggingScene(new ClippedDrag(dragClip)));
            client.runFrame(FRAME_TIME, LOGICAL_WIDTH, LOGICAL_HEIGHT);
            client.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, POINTER_X, POINTER_Y, false));

            Assertions.assertEquals(dragClip, window.findPointerClip());
        }

        Assertions.assertEquals(ownClip, window.findPointerClip());
    }

    @Test
    void a_scene_renders_its_own_passes_before_the_canvas_and_presents_frames_during_a_load(@TempDir @NotNull Path storage) throws ManifestException,
                                                                                                                                   ModException,
                                                                                                                                   IOException {
        List<String> events = new ArrayList<>();
        RenderedScene scene = new RenderedScene(events);
        ImageCanvas canvas = new ImageCanvas(LOGICAL_WIDTH, LOGICAL_HEIGHT);

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of());
             SceneClient client = ClientLaunchScenario.createClient(host, canvas)) {
            HeadlessHostWindow window = (HeadlessHostWindow) client.getDisplay().getWindow();

            client.start(started -> scene);
            client.runFrame(FRAME_TIME, LOGICAL_WIDTH, LOGICAL_HEIGHT);

            Assertions.assertEquals(LOADING_STEPS, window.getPresentedFrameCount(), "each loading step presents a frame");
            Assertions.assertSame(canvas.getDevice(), client.getGraphicsDevice());

            client.runFrame(FRAME_TIME * 2, LOGICAL_WIDTH, LOGICAL_HEIGHT);

            Assertions.assertEquals(LOADING_STEPS, window.getPresentedFrameCount(), "the frames of the main loop are the shell's to present");
        }

        String render = "render " + LOGICAL_WIDTH;

        Assertions.assertEquals(List.of("load 0", render, "draw", "load 1", render, "draw", render, "draw", render, "draw"), events);
        Assertions.assertTrue(scene.devices.stream().allMatch(device -> device == canvas.getDevice()));
    }

    @Test
    void display_overrides_last_until_lifted_and_leave_the_saved_settings(@TempDir @NotNull Path storage) throws ManifestException,
                                                                                                                 ModException,
                                                                                                                 IOException {
        ImageCanvas canvas = new ImageCanvas(LOGICAL_WIDTH, LOGICAL_HEIGHT);
        List<String> events = new ArrayList<>();

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of());
             SceneClient client = ClientLaunchScenario.createClient(host, canvas)) {
            SettingValues settings = host.getRun().getContext().getSettings();
            ClientDisplay display = client.getDisplay();
            HeadlessHostWindow window = (HeadlessHostWindow) display.getWindow();

            display.setFrameLimit(FrameContext.GAME, GAME_FRAME_LIMIT);
            display.setFrameLimit(FrameContext.MENU, MENU_FRAME_LIMIT);
            client.start(started -> new RecordingScene("menu", RED, events));
            client.runFrame(FRAME_TIME, LOGICAL_WIDTH, LOGICAL_HEIGHT);

            Assertions.assertEquals(FrameContext.MENU, display.getFrameContext());
            Assertions.assertEquals(MENU_FRAME_LIMIT, display.getAppliedFrameLimit());

            client.getScenes().replace(new RenderedScene(events));
            client.runFrame(FRAME_TIME * 2, LOGICAL_WIDTH, LOGICAL_HEIGHT);

            Assertions.assertEquals(FrameContext.GAME, display.getFrameContext());
            Assertions.assertEquals(GAME_FRAME_LIMIT, display.getAppliedFrameLimit());

            display.setDisplayModeOverride(DisplayMode.WINDOWED);
            display.setVsyncOverride(VsyncMode.OFF);
            display.setFrameLimitOverride(0);
            display.setDisplayMode(DisplayMode.BORDERLESS);
            display.setVsync(VsyncMode.ADAPTIVE);

            Assertions.assertEquals(DisplayMode.WINDOWED, window.findDisplayMode(), "the override stays over a changed setting");
            Assertions.assertEquals(DisplayMode.WINDOWED, display.findDisplayModeOverride());
            Assertions.assertEquals(DisplayMode.WINDOWED, display.getAppliedDisplayMode());
            Assertions.assertEquals(VsyncMode.OFF, window.findVsync(), "the override stays over a changed setting");
            Assertions.assertEquals(VsyncMode.OFF, display.getAppliedVsync());
            Assertions.assertEquals(0, display.getAppliedFrameLimit());
            Assertions.assertEquals(DisplayMode.BORDERLESS, settings.get(EngineSettings.WINDOW_MODE));
            Assertions.assertEquals(VsyncMode.ADAPTIVE, settings.get(EngineSettings.VSYNC));
            Assertions.assertEquals(GAME_FRAME_LIMIT, settings.get(EngineSettings.GAME_FRAME_LIMIT));
            Assertions.assertThrows(IllegalArgumentException.class, () -> display.setFrameLimitOverride(-1));

            display.setDisplayModeOverride(null);
            display.setVsyncOverride(null);
            display.setFrameLimitOverride(null);

            Assertions.assertEquals(DisplayMode.BORDERLESS, window.findDisplayMode());
            Assertions.assertEquals(DisplayMode.BORDERLESS, display.getAppliedDisplayMode());
            Assertions.assertEquals(VsyncMode.ADAPTIVE, window.findVsync());
            Assertions.assertEquals(GAME_FRAME_LIMIT, display.getAppliedFrameLimit());
        }
    }

    @Test
    void a_scene_skips_the_drawing_and_the_present_of_a_frame_but_not_of_the_last_frame(@TempDir @NotNull Path storage) throws ManifestException,
                                                                                                                               ModException,
                                                                                                                               IOException {
        List<String> events = new ArrayList<>();
        ImageCanvas canvas = new ImageCanvas(LOGICAL_WIDTH, LOGICAL_HEIGHT);

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of());
             SceneClient client = ClientLaunchScenario.createClient(host, canvas)) {
            client.start(started -> new ThrottledScene(events));

            Assertions.assertEquals(FrameResult.PRESENTED, client.runFrame(FRAME_TIME, LOGICAL_WIDTH, LOGICAL_HEIGHT));
            Assertions.assertEquals(FrameResult.SKIPPED, client.runFrame(FRAME_TIME * 2, LOGICAL_WIDTH, LOGICAL_HEIGHT));
            Assertions.assertEquals(FrameResult.PRESENTED, client.runFrame(FRAME_TIME * 3, LOGICAL_WIDTH, LOGICAL_HEIGHT));

            client.requestQuit();

            Assertions.assertEquals(FrameResult.LAST, client.runFrame(FRAME_TIME * 4, LOGICAL_WIDTH, LOGICAL_HEIGHT));
        }

        Assertions.assertEquals(List.of("update 16", "draw", "update 32", "update 48", "draw", "update 64", "draw"), events);
    }

    @Test
    void a_frame_without_a_framebuffer_updates_the_scene_and_draws_nothing(@TempDir @NotNull Path storage) throws ModException, IOException {
        List<String> events = new ArrayList<>();
        ImageCanvas canvas = new ImageCanvas(LOGICAL_WIDTH, LOGICAL_HEIGHT);

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of());
             SceneClient client = ClientLaunchScenario.createClient(host, canvas)) {
            client.start(started -> new ThrottledScene(events));
            client.runInputScript(InputScript.parse(List.of("wait 1", "exit")));

            Assertions.assertEquals(FrameResult.SKIPPED, client.runFrame(FRAME_TIME, 0, 0), "a client may start minimized");
            Assertions.assertEquals(FrameResult.SKIPPED, client.runFrame(FRAME_TIME * 2, 0, 0));
            Assertions.assertEquals(FrameResult.PRESENTED, client.runFrame(FRAME_TIME * 3, LOGICAL_WIDTH, LOGICAL_HEIGHT));
            Assertions.assertEquals(FrameResult.SKIPPED, client.runFrame(FRAME_TIME * 4, 0, 0));
            Assertions.assertEquals(FrameResult.SKIPPED, client.runFrame(FRAME_TIME * 5, 0, 0), "the input script waits");
            Assertions.assertEquals(LOGICAL_WIDTH, client.getWidth());
            Assertions.assertEquals(LOGICAL_HEIGHT, client.getHeight());

            client.requestQuit();

            Assertions.assertEquals(FrameResult.LAST, client.runFrame(FRAME_TIME * 6, 0, 0));
        }

        Assertions.assertEquals(List.of("update 16", "update 32", "update 48", "draw", "update 64", "update 80", "update 96"), events);
    }

    @Test
    void the_engine_saves_the_changed_settings_after_a_frame_and_at_the_end_of_the_run(@TempDir @NotNull Path storage) throws ManifestException,
                                                                                                                              ModException,
                                                                                                                              IOException,
                                                                                                                              SettingValuesException {
        ImageCanvas canvas = new ImageCanvas(LOGICAL_WIDTH, LOGICAL_HEIGHT);
        SettingValuesFile file;

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of());
             SceneClient client = ClientLaunchScenario.createClient(host, canvas)) {
            ModRun run = host.getRun();
            SettingValues settings = run.getContext().getSettings();

            file = new SettingValuesFile(ClientLaunchScenario.getModLayout(storage).getSettingsFile());
            client.start(started -> new RecordingScene("menu", RED, new ArrayList<>()));
            client.runFrame(FRAME_TIME, LOGICAL_WIDTH, LOGICAL_HEIGHT);

            Assertions.assertFalse(run.hasUnsavedSettings());

            settings.set(EngineSettings.UI_SCALE, 150);

            Assertions.assertTrue(run.hasUnsavedSettings());

            client.runFrame(FRAME_TIME * 2, LOGICAL_WIDTH, LOGICAL_HEIGHT);

            Assertions.assertFalse(run.hasUnsavedSettings());
            Assertions.assertEquals(Map.of("uiScale", 150L), file.read(), "the values at their defaults are not saved");

            settings.set(EngineSettings.MUSIC_VOLUME, MUSIC_VOLUME);
        }

        Assertions.assertEquals(Map.of("uiScale", 150L, "musicVolume", (long) MUSIC_VOLUME), file.read(), "the mod host saves the last change");
    }

    @Test
    void the_client_hands_the_composition_and_dropped_files_to_what_takes_them(@TempDir @NotNull Path storage) throws ManifestException,
                                                                                                                      ModException,
                                                                                                                      IOException {
        List<String> events = new ArrayList<>();
        TypingScene scene = new TypingScene(events);
        ImageCanvas canvas = new ImageCanvas(LOGICAL_WIDTH, LOGICAL_HEIGHT);
        TextComposition composition = new TextComposition(COMPOSED, 0, 1, 1);
        HeadlessTextInputMethod method;

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of());
             SceneClient client = ClientLaunchScenario.createClient(host, canvas)) {
            HeadlessHostWindow window = (HeadlessHostWindow) client.getDisplay().getWindow();

            method = window.getTextInputMethod();
            client.start(started -> scene);
            client.runFrame(FRAME_TIME, LOGICAL_WIDTH, LOGICAL_HEIGHT);

            Assertions.assertFalse(method.isEnabled(), "nothing takes text");
            Assertions.assertFalse(method.compose(composition));

            scene.takingText = true;
            client.runFrame(FRAME_TIME * 2, LOGICAL_WIDTH, LOGICAL_HEIGHT);

            Assertions.assertTrue(method.isEnabled());
            Assertions.assertTrue(method.compose(composition));
            Assertions.assertEquals(0, method.getCancelCount());

            scene.showing = false;
            method.compose(composition);

            Assertions.assertEquals(1, method.getCancelCount(), "a composition nothing shows is cancelled");

            method.commit(COMPOSED);
            method.cancel();

            UiLayer modal = new UiLayer("modal", Theme.EMPTY, true);

            client.getLayers().push(modal);
            client.runFrame(FRAME_TIME * 3, LOGICAL_WIDTH, LOGICAL_HEIGHT);

            Assertions.assertFalse(method.isEnabled(), "a modal layer keeps the keys from the scene");

            client.getLayers().remove(modal);

            UiLayer form = new UiLayer("form", Theme.EMPTY, false);
            TextInput input = new TextInput(TEXT_LIMIT);

            form.setBounds(0, 0, TEXT_INPUT_SIZE, TEXT_INPUT_SIZE);
            input.setBounds(0, 0, TEXT_INPUT_SIZE, TEXT_INPUT_SIZE);
            form.add(input);
            form.setFocused(input);
            client.getLayers().push(form);
            client.handleInput(InputEvent.createPointerMoved(POINTER_X, POINTER_Y));

            Assertions.assertTrue(method.isEnabled(), "an input event updates the text input at once");

            method.commit(COMPOSED);

            Assertions.assertEquals(COMPOSED, input.getText(), "a layer that takes text goes first");

            window.setPointerPosition(POINTER_X, POINTER_Y);
            window.dropFiles(List.of(Path.of("game.rep").toAbsolutePath()));
        }

        Assertions.assertFalse(method.isEnabled(), "the closed client disables text input");
        Assertions.assertEquals(List.of("changed " + COMPOSED, "changed " + COMPOSED, "committed " + COMPOSED, "cancelled",
                                        "dropped [game.rep] at " + (int) POINTER_X + "," + (int) POINTER_Y), events);
    }

    @Test
    void dropped_files_and_folders_may_be_read(@TempDir @NotNull Path directory) throws ModException, IOException {
        Path folder = Files.createDirectories(directory.resolve("dropped"));
        Path file = Files.writeString(directory.resolve("dropped.map"), CONTENTS);
        Path neighbour = Files.writeString(directory.resolve("other.map"), CONTENTS);
        List<InputEvent> drops = new ArrayList<>();
        ImageCanvas canvas = new ImageCanvas(LOGICAL_WIDTH, LOGICAL_HEIGHT);

        Files.writeString(folder.resolve("inside.map"), CONTENTS);

        try (ModHost host = ClientLaunchScenario.openHost(directory.resolve(INSTALL_FOLDER), List.of());
             SceneClient client = ClientLaunchScenario.createClient(host, canvas)) {
            client.addInputHandler(drops::add);
            ((HeadlessHostWindow) client.getDisplay().getWindow()).dropFiles(List.of(file, folder));

            LocalFile dropped = drops.getFirst().getFiles().getFirst();

            Assertions.assertEquals(CONTENTS, dropped.readText());
            Assertions.assertEquals(CONTENTS, drops.getFirst().getFolders().getFirst().getFile("inside.map").readText());
            Assertions.assertThrows(PermissionDeniedException.class, () -> dropped.writeText(""));
            Assertions.assertThrows(PermissionDeniedException.class,
                                    () -> host.getRun().getContext().getFiles().getFile(neighbour.toString()).readText());
        }

        Assertions.assertEquals(1, drops.size());
    }

    @Test
    void a_drop_leaves_out_relative_paths_and_files_of_sc4j(@TempDir @NotNull Path directory) throws ModException, IOException {
        Path install = Files.createDirectories(directory.resolve(INSTALL_FOLDER));
        Path own = Files.writeString(install.resolve("settings.json"), CONTENTS);
        Path file = Files.writeString(directory.resolve("dropped.map"), CONTENTS);
        List<String> drops = new ArrayList<>();
        ImageCanvas canvas = new ImageCanvas(LOGICAL_WIDTH, LOGICAL_HEIGHT);

        try (ModHost host = ClientLaunchScenario.openHost(install, List.of());
             SceneClient client = ClientLaunchScenario.createClient(host, canvas)) {
            HeadlessHostWindow window = (HeadlessHostWindow) client.getDisplay().getWindow();

            client.addInputHandler(event -> drops.add(event.getFiles().stream().map(LocalFile::getName).toList() + " " + event.getFolders().size()));
            window.dropFiles(List.of(Path.of("relative.map"), own, install));

            Assertions.assertEquals(List.of(), drops, "a drop of nothing the mod may read is no event");

            window.dropFiles(List.of(Path.of("relative.map"), own, install, file));
        }

        Assertions.assertEquals(List.of("[dropped.map] 0"), drops);
    }

    @Test
    void capture_frame_saves_the_next_drawn_frame(@TempDir @NotNull Path directory) throws ModException, IOException {
        ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);

        try (ModHost host = ClientLaunchScenario.openHost(directory.resolve(INSTALL_FOLDER), List.of());
             SceneClient client = ClientLaunchScenario.createClient(host, canvas)) {
            ModFiles files = host.getRun().getContext().getFiles();
            LocalFile own = files.getFile("shots/frame.png");

            client.start(started -> new RecordingScene("menu", RED, new ArrayList<>()));

            CompletableFuture<LocalFile> saved = client.captureFrame(own);
            CompletableFuture<LocalFile> denied = client.captureFrame(files.getFile(directory.resolve("frame.png").toString()));

            client.runFrame(FRAME_TIME, 0, 0);

            Assertions.assertFalse(saved.isDone() || denied.isDone(), "a frame that is not drawn completes no capture");

            client.runFrame(FRAME_TIME * 2, ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);

            PixelStorage picture = PictureCodecs.STANDARD.read(saved.join().readAllBytes());
            CompletionException failure = Assertions.assertThrows(CompletionException.class, denied::join);

            Assertions.assertEquals(own, saved.join());
            Assertions.assertEquals(ClientLaunchScenario.WIDTH, picture.getWidth());
            Assertions.assertEquals(ClientLaunchScenario.HEIGHT, picture.getHeight());
            Assertions.assertInstanceOf(PermissionDeniedException.class, failure.getCause());
        }

        Assertions.assertFalse(Files.exists(directory.resolve("frame.png")));
    }

    @Test
    void capture_frame_should_return_the_png_of_the_next_drawn_frame(@TempDir @NotNull Path directory) throws ModException, IOException {
        ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
        CompletableFuture<byte[]> undrawn;

        try (ModHost host = ClientLaunchScenario.openHost(directory, List.of());
             SceneClient client = ClientLaunchScenario.createClient(host, canvas)) {
            client.start(started -> new RecordingScene("menu", RED, new ArrayList<>()));

            CompletableFuture<byte[]> captured = client.captureFrame();

            client.runFrame(FRAME_TIME, 0, 0);

            Assertions.assertFalse(captured.isDone(), "a frame that is not drawn completes no capture");

            client.runFrame(FRAME_TIME * 2, ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);

            PixelStorage picture = PictureCodecs.STANDARD.read(captured.join());

            Assertions.assertEquals(ClientLaunchScenario.WIDTH, picture.getWidth());
            Assertions.assertEquals(ClientLaunchScenario.HEIGHT, picture.getHeight());

            undrawn = client.captureFrame();
        }

        Assertions.assertTrue(undrawn.isCancelled());
    }

    @Test
    void capture_frame_should_cancel_the_picture_when_the_frame_cannot_be_read(@TempDir @NotNull Path directory) throws ModException, IOException {
        ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
        CompletableFuture<byte[]> unread;

        try (ModHost host = ClientLaunchScenario.openHost(directory, List.of());
             SceneClient client = ClientLaunchScenario.createClient(host, canvas)) {
            client.start(started -> new RecordingScene("menu", RED, new ArrayList<>()));

            unread = client.captureFrame();

            // The canvas has a fixed size, so a larger framebuffer cannot be read.
            Assertions.assertThrows(IndexOutOfBoundsException.class,
                                    () -> client.runFrame(FRAME_TIME, ClientLaunchScenario.WIDTH * 2, ClientLaunchScenario.HEIGHT));
        }

        Assertions.assertTrue(unread.isCancelled());
    }

    @Test
    void the_input_script_and_the_injected_input_share_the_held_keys(@TempDir @NotNull Path storage) throws ModException, IOException {
        ImageCanvas canvas = new ImageCanvas(LOGICAL_WIDTH, LOGICAL_HEIGHT);

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of());
             SceneClient client = ClientLaunchScenario.createClient(host, canvas)) {
            client.start(started -> new SquareScene(0, 0));
            client.runInputScript(InputScript.parse(List.of("keydown a")));
            client.runFrame(FRAME_TIME, LOGICAL_WIDTH, LOGICAL_HEIGHT);

            Assertions.assertTrue(client.isKeyDown(Key.A));

            client.getInjectedInput().pressKey(Key.B, 0);

            Assertions.assertTrue(client.isKeyDown(Key.B));

            client.getInjectedInput().releaseAll();

            Assertions.assertFalse(client.isKeyDown(Key.A) || client.isKeyDown(Key.B));
        }
    }

    @Test
    void a_shot_of_a_script_of_the_mod_is_saved_where_the_mod_may_write(@TempDir @NotNull Path directory) throws ModException, IOException {
        Path outside = directory.resolve("outside.png");
        ImageCanvas canvas = new ImageCanvas(LOGICAL_WIDTH, LOGICAL_HEIGHT);

        try (ModHost host = ClientLaunchScenario.openHost(directory.resolve(INSTALL_FOLDER), List.of());
             SceneClient client = ClientLaunchScenario.createClient(host, canvas)) {
            client.start(started -> new SquareScene(0, 0));
            client.runInputScript(InputScript.parse(List.of("shot inside.png", "shot " + outside, "exit")));
            runToTheEnd(client);

            Assertions.assertTrue(host.getRun().getContext().getFiles().getFile("inside.png").exists());
        }

        Assertions.assertFalse(Files.exists(outside));
    }

    @Test
    void a_shot_of_a_script_of_the_launch_request_is_saved_where_the_script_says(@TempDir @NotNull Path directory) throws ModException, IOException {
        Path outside = directory.resolve("outside.png");
        Path script = Files.write(directory.resolve("script.txt"), List.of("shot " + outside, "exit"));
        LaunchRequest request = new LaunchRequest.Builder().setInputScript(script).build();
        ImageCanvas canvas = new ImageCanvas(LOGICAL_WIDTH, LOGICAL_HEIGHT);

        try (ModHost host = ClientLaunchScenario.openHost(directory.resolve(INSTALL_FOLDER), List.of());
             SceneClient client = new SceneClient(host.getRun(), request, canvas, new AudioMixer(new SilentAudioDevice(() -> 0)))) {
            client.start(started -> new SquareScene(0, 0));
            runToTheEnd(client);
        }

        Assertions.assertTrue(Files.exists(outside));
    }

    @Test
    void a_client_without_a_framebuffer_is_updated_without_drawing(@TempDir @NotNull Path storage) throws ModException, IOException {
        List<String> events = new ArrayList<>();
        ImageCanvas canvas = new ImageCanvas(LOGICAL_WIDTH, LOGICAL_HEIGHT);

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of());
             SceneClient client = ClientLaunchScenario.createClient(host, canvas)) {
            client.start(started -> new ThrottledScene(events));

            Assertions.assertEquals(FrameResult.SKIPPED, client.runFrame(FRAME_TIME, 0, 0));
            Assertions.assertEquals(FrameResult.SKIPPED, client.runFrame(FRAME_TIME * 2, 0, 0));
            Assertions.assertEquals(FrameResult.PRESENTED, client.runFrame(FRAME_TIME * 3, LOGICAL_WIDTH, LOGICAL_HEIGHT));

            client.requestQuit();

            Assertions.assertEquals(FrameResult.LAST, client.runFrame(FRAME_TIME * 4, 0, 0));
        }

        Assertions.assertEquals(List.of("update 16", "update 32", "update 48", "draw", "update 64"), events);
    }

    @Test
    void the_frame_lane_runs_its_tasks_in_order_before_the_scenes(@TempDir @NotNull Path storage) throws ModException, IOException {
        List<String> events = new ArrayList<>();
        ImageCanvas canvas = new ImageCanvas(LOGICAL_WIDTH, LOGICAL_HEIGHT);

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of());
             SceneClient client = ClientLaunchScenario.createClient(host, canvas)) {
            WorkScope scope = client.getWork().openChild("scene");

            client.start(started -> new RecordingScene("menu", RED, events));
            client.getFrameLane().execute(() -> events.add("first"));
            client.getFrameLane(scope).execute(() -> events.add("dropped"));
            client.getFrameLane().execute(() -> events.add("second"));
            scope.close();
            client.runFrame(FRAME_TIME, LOGICAL_WIDTH, LOGICAL_HEIGHT);
        }

        Assertions.assertEquals(List.of("menu open", "first", "second", "menu update 16", "menu close"), events);
    }

    @Test
    void input_handlers_see_every_event_before_the_layers_and_the_scenes_across_scene_switches(@TempDir @NotNull Path storage) throws ModException,
                                                                                                                                      IOException {
        List<String> events = new ArrayList<>();
        RecordingScene menu = new RecordingScene("menu", RED, events);
        RecordingScene game = new RecordingScene("game", BLUE, events);
        ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
        InputHandler recorder = createHandler(events, "recorder", null);
        InputHandler hotkeys = createHandler(events, "hotkeys", Key.ESCAPE);
        InputEvent enter = InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.ENTER, 0);
        InputEvent escape = InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.ESCAPE, 0);

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of());
             SceneClient client = ClientLaunchScenario.createClient(host, canvas)) {
            UiLayer modal = new UiLayer("modal", Theme.EMPTY, true);

            client.start(started -> menu);
            client.addInputHandler(recorder);
            client.addInputHandler(hotkeys);
            client.runFrame(FRAME_TIME, ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);

            Assertions.assertEquals(List.of(recorder, hotkeys), client.getInputHandlers());
            Assertions.assertTrue(client.handleInput(enter));
            Assertions.assertTrue(client.handleInput(escape), "a handler that takes the event used it");

            client.getLayers().push(modal);
            client.handleInput(enter);
            client.getLayers().remove(modal);

            client.getScenes().replace(game);
            client.runFrame(FRAME_TIME * 2, ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
            client.handleInput(enter);

            Assertions.assertTrue(client.removeInputHandler(recorder));
            Assertions.assertFalse(client.removeInputHandler(recorder));

            client.handleInput(escape);
        }

        Assertions.assertEquals(List.of("menu open", "menu update 16", "recorder ENTER", "hotkeys ENTER", "menu input ENTER", "recorder ESCAPE",
                                        "hotkeys ESCAPE", "recorder ENTER", "hotkeys ENTER", "game open", "menu close", "game update 32",
                                        "recorder ENTER", "hotkeys ENTER", "game input ENTER", "hotkeys ESCAPE", "game close"), events);
    }

    @Test
    void frame_listeners_run_after_the_scene_switch_and_before_the_scene_update(@TempDir @NotNull Path storage) throws ModException, IOException {
        List<String> events = new ArrayList<>();
        RecordingScene menu = new RecordingScene("menu", RED, events);
        RecordingScene game = new RecordingScene("game", BLUE, events);
        ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
        FrameListener first = time -> events.add("first " + time);
        FrameListener second = time -> events.add("second " + time);

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of());
             SceneClient client = ClientLaunchScenario.createClient(host, canvas)) {
            client.start(started -> menu);
            client.addFrameListener(first);
            client.addFrameListener(second);
            client.runFrame(FRAME_TIME, ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
            client.getScenes().replace(game);
            client.runFrame(FRAME_TIME * 2, ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);

            Assertions.assertTrue(client.removeFrameListener(first));
            Assertions.assertFalse(client.removeFrameListener(first));

            client.runFrame(FRAME_TIME * 3, ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
        }

        Assertions.assertEquals(List.of("menu open", "first 16", "second 16", "menu update 16", "game open", "menu close", "first 32", "second 32",
                                        "game update 32", "second 48", "game update 48", "game close"), events);
    }

    @Test
    void a_bus_follows_a_volume_with_a_switch_of_other_values_until_the_client_closes(@TempDir @NotNull Path storage) throws ModException,
                                                                                                                             IOException,
                                                                                                                             SettingValuesException {
        ImageCanvas canvas = new ImageCanvas(LOGICAL_WIDTH, LOGICAL_HEIGHT);
        AudioMixer mixer = new AudioMixer(new SilentAudioDevice(() -> 0));
        SettingValues options = createOptions();
        AudioBus music = mixer.createBus();

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of());
             SceneClient client = new SceneClient(host.getRun(), LaunchRequest.CLIENT, canvas, mixer)) {
            client.bindVolume(music, new SettingVolume(options, OPTION_VOLUME, OPTION_ENABLED));

            Assertions.assertEquals(OPTION_VOLUME_DEFAULT / PERCENT, music.getGain(), TOLERANCE, "the bus takes the volume at once");

            options.set(OPTION_ENABLED, false);
            options.set(OPTION_VOLUME, CHANGED_OPTION_VOLUME);

            Assertions.assertEquals(0, music.getGain(), TOLERANCE, "the switch silences the bus while it is off");

            options.set(OPTION_ENABLED, true);

            Assertions.assertEquals(CHANGED_OPTION_VOLUME / PERCENT, music.getGain(), TOLERANCE);
        }

        options.set(OPTION_VOLUME, FULL_VOLUME);

        Assertions.assertEquals(CHANGED_OPTION_VOLUME / PERCENT, music.getGain(), TOLERANCE, "the closed client follows no volume");
    }
}
