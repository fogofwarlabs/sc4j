package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.permission.PermissionStore;
import org.fogofwarlabs.sc4j.base.work.WorkLane;
import org.fogofwarlabs.sc4j.base.work.WorkQueue;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.engine.app.control.ClientControl;
import org.fogofwarlabs.sc4j.engine.app.control.ControlledFrameDriver;
import org.fogofwarlabs.sc4j.engine.client.audio.AudioBus;
import org.fogofwarlabs.sc4j.engine.client.audio.AudioMixer;
import org.fogofwarlabs.sc4j.engine.client.audio.MusicPlaylist;
import org.fogofwarlabs.sc4j.engine.client.audio.VolumeSource;
import org.fogofwarlabs.sc4j.engine.client.cursor.CursorController;
import org.fogofwarlabs.sc4j.engine.client.cursor.CursorSurface;
import org.fogofwarlabs.sc4j.engine.client.cursor.HeadlessCursorSurface;
import org.fogofwarlabs.sc4j.engine.client.display.DisplayScale;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.host.*;
import org.fogofwarlabs.sc4j.engine.client.input.*;
import org.fogofwarlabs.sc4j.engine.client.platform.ClientPlatform;
import org.fogofwarlabs.sc4j.engine.client.platform.HeadlessPlatform;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.client.render.upload.UploadService;
import org.fogofwarlabs.sc4j.engine.client.render.upload.UploadSettings;
import org.fogofwarlabs.sc4j.engine.client.scene.SceneSwitcher;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayerStack;
import org.fogofwarlabs.sc4j.engine.client.ui.model.WindowClipboard;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ModFiles;
import org.fogofwarlabs.sc4j.engine.mod.ModRun;
import org.fogofwarlabs.sc4j.engine.profile.Profile;
import org.fogofwarlabs.sc4j.engine.profile.ProfileSection;
import org.fogofwarlabs.sc4j.engine.session.GameStage;
import org.fogofwarlabs.sc4j.engine.session.SimulationEnd;
import org.fogofwarlabs.sc4j.engine.session.TickWatch;
import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.LongSupplier;

/**
 * Runs the scenes of a mod's client, independent of the window: the shared services its {@link ClientScene}s open with (the mod's run with its
 * context, settings and files, the launch request, the display of the window ({@link ClientDisplay}: display mode, window size, vertical sync, frame
 * limit), the canvas, the audio mixer, the music ({@link MusicPlaylist}, which plays across the scenes), the cursor surface, the scene switcher and
 * the layer stack of its popups and dialogs) and the frame of its main loop. The interface scale, the volumes and the double-press interval follow
 * the run's engine settings ({@link EngineSettings}), at the start and whenever they change: the master gain of the mixer is the sound volume times
 * the fade factor the scenes set ({@link #setAudioFade}), the music follows the music volume, and a mixer bus the mod binds to a volume of its own
 * follows that volume ({@link #bindVolume}), for example a volume setting of the run's settings or of its in-game options with an on/off switch
 * ({@link SettingVolume}). Each frame ({@link #runFrame}) applies the requested scene switch, takes the current scene's frame context for the
 * display's frame limit, updates the mixer ({@link AudioMixer#update}), the music and the scene, lets the scene's {@link FrameRenderer} render
 * its own passes into the frame, draws the scene and then the layers on the canvas, over a black background for a scene without a renderer, and
 * saves the run's settings and options that changed. Input events go to the client-wide input handlers first ({@link #addInputHandler}), then
 * to the layers, then to the current scene ({@link #handleInput}). A scene that works for longer than a frame, for example a blocking load,
 * presents frames in between with {@link #presentFrame}; a scene with a draw throttle of its own skips the drawing and the present of a frame
 * with {@link #skipFrame}. A scene asks the client to end with {@link #requestQuit}; the frame that follows is the last.
 * <p>
 * Work that finished on another thread comes back to the scenes on the frame lane ({@link #getFrameLane()}). While the window is minimized the frames
 * go on without drawing.
 * <p>
 * The window input stamps button presses with the client's input clock ({@link #readInputTime}, the Java virtual machine's monotonic clock
 * unless a scene sets another, {@link #setInputClock}) and pairs them into double presses with the client's detector
 * ({@link #getDoublePresses}).
 * <p>
 * An input script ({@link InputScript}, the launch request's {@link LaunchRequest#findInputScript()} or {@link #runInputScript}) feeds input
 * events through the same route each frame; the keys it holds down count as down for {@link #isKeyDown}, with those of the window.
 * <p>
 * The client has a {@link GameStage} ({@link #getStage()}), on which the scenes show their games and whose listeners receive the ticks and the ends
 * of the games. A {@link FrameDriver} determines the client time of the frames.
 * <p>
 * If the launch request has a control port ({@link LaunchRequest#findControlPort()}), the client has a {@link ClientControl}, through which an
 * external program holds and advances the shown game. In a client with a control the frames of an advance are not drawn, except its last one, window
 * input reaches the scenes only while the client time follows the host time, and a drag does not clip the window's pointer.
 * <p>
 * The client connects the window's input method and file drops to the scenes: the composition events of the input method
 * ({@link InputEvent#isCompositionEvent}) go to the layers when one takes text ({@link UiLayerStack#isTakingText}), else to the current scene
 * when it takes text ({@link ClientScene#isTakingText}) and the layers pass the keys on; a composition that nothing shows is cancelled. Text
 * input is enabled only while a layer or the scene takes text; otherwise keys reach the scenes as plain keys. Dropped files arrive as one
 * {@link InputEvent.Type#FILES_DROPPED} event at the pointer, routed like a press; the mod may read them for the rest of the run.
 * <p>
 * Scenes work in logical units only: each frame makes the interface surface ({@link UiSurface}) of the framebuffer at the client's display scale
 * ({@link #setDisplayScale}), fitted to the logical area the current scene and the open layers need and the engine minimum
 * ({@link ClientScene#getMinimumWidth}, {@link UiLayerStack#getMinimumWidth}, {@link UiSurface#fitTo}), begins the canvas on it, and the pointer
 * positions of the input events are converted from framebuffer pixels to logical units before a scene sees them. The cursor surface shows the
 * pointer pictures at the whole number nearest the scale.
 * <p>
 * While a drag that keeps the pointer in a rectangle runs ({@link PointerCapture#findClip}: the engine's selection box and minimap drags), the
 * client sets the rectangle as the window's pointer clip ({@link HostWindow#setPointerClip}), cut to a clip that was set on the window before or
 * during the drag; that clip holds alone where the two do not overlap and comes back when the drag ends.
 * <p>
 * The client owns a work scope under the run's ({@link #getWork()}): the tasks and threads of its scenes, which end after the last scene closes,
 * before the window and its shared graphics contexts are destroyed.
 * <p>
 * The client's frame profile ({@link #getProfile()}, loop {@value #PROFILE_LOOP_NAME}) holds the engine sections in this order:
 * {@value ClientHost#EVENTS_SECTION}, {@value #UPDATE_SECTION} (the input script, the scene switch and the updates of the mixer, the
 * music and the scenes), {@value #DRAW_SECTION} (the renderer's passes, the scene and the layers), {@value ClientShell#PRESENT_SECTION} and
 * {@value ClientHost#PACE_SECTION}. A mod adds its own sections under them once at its start, for example its world drawing under
 * {@link #getDrawSection()}. A scene that shows a game starts a session of the profile and ends it when the game ends
 * ({@link Profile#startSession()}, {@link Profile#endSession()}); the client's close ends a session still running.
 * <p>
 * The {@link ClientShell} runs it on a window of a client platform; an offscreen run (a test, a screenshot) drives the same frames on an
 * {@link ImageCanvas} of the {@link HeadlessPlatform}.
 */
public final class SceneClient implements AutoCloseable {
    /**
     * The name of the client's loop in its profile's reports.
     */
    public static final @NotNull String PROFILE_LOOP_NAME = "client";
    /**
     * The name of the profile section of a frame's update.
     */
    public static final @NotNull String UPDATE_SECTION = "update";
    /**
     * The name of the profile section of a frame's drawing.
     */
    public static final @NotNull String DRAW_SECTION = "draw";

    private static final @NotNull Logger LOGGER = Logger.of(SceneClient.class);
    private static final @NotNull String WORK_SCOPE_NAME = "client";

    private static final int BACKGROUND_COLOR = 0x000000FF;

    private static final float SILENT = 0f;
    private static final float FULL = 1f;

    private static final long NANOS_PER_MILLI = 1_000_000L;

    /**
     * The time of a frame after which no further task of the frame lane starts.
     */
    private static final @NotNull Duration FRAME_WORK_BUDGET = Duration.ofMillis(4);

    /**
     * Logs the switches of the client's scenes and reports the start and the result of each opening to the {@link GameStage}.
     */
    private final class SwitchListener implements SceneSwitcher.Listener<ClientScene> {
        /**
         * Called before the switcher opens a scene. {@link #onSwitched} or {@link #onCoveredSwitched} follows if the scene opens, and
         * {@link #onOpenFailed} if it does not; a first scene that does not open is only reported by the exception of
         * {@link SceneSwitcher#start}.
         *
         * @param scene the scene that is opened next
         */
        @Override
        public void onOpening(@NotNull ClientScene scene) {
            SceneClient.this.stage.beginOpening();
        }

        /**
         * Called after a scene became current: the switcher opened it and closed the left scene unless it stays open. A scene that covers the
         * current scene ({@link SceneSwitcher#cover}) becomes current with the covered scene as the left scene, which stays open; when it is
         * taken off ({@link SceneSwitcher#uncover}), the covered scene, which is open, becomes current again.
         *
         * @param previous the left scene, or {@code null} for the first scene
         * @param next     the new current scene
         */
        @Override
        public void onSwitched(@Nullable ClientScene previous, @NotNull ClientScene next) {
            LOGGER.info("SCENE: {0}", next.getClass().getSimpleName());

            SceneClient.this.stage.endOpening();
        }

        /**
         * Called after a switch while a scene covers the current scene: the switcher opened the next covered scene and closed the left one
         * unless it stays open. The covering scene stays current.
         *
         * @param previous the left covered scene
         * @param next     the new covered scene
         */
        @Override
        public void onCoveredSwitched(@NotNull ClientScene previous, @NotNull ClientScene next) {
            LOGGER.info("COVERED SCENE: {0}", next.getClass().getSimpleName());

            SceneClient.this.stage.endOpening();
        }

        /**
         * Called when a scene the switcher switches to fails to open; the current scene stays.
         *
         * @param scene     the scene that failed
         * @param exception what its open threw
         */
        @Override
        public void onOpenFailed(@NotNull ClientScene scene, @NotNull Exception exception) {
            LOGGER.exception(LogLevel.ERROR, exception, "SCENE OPEN FAILED: {0}", scene.getClass().getSimpleName());

            SceneClient.this.stage.failOpening(SimulationEnd.ofFailure(exception));
        }
    }

    /**
     * Keeps a mixer bus at the gain of the volume it follows while it is bound.
     */
    private static final class BusVolume implements VolumeSource.Listener {
        private final @NotNull AudioBus bus;
        private final @NotNull VolumeSource volume;

        private BusVolume(@NotNull AudioBus bus, @NotNull VolumeSource volume) {
            this.bus    = bus;
            this.volume = volume;
        }

        /**
         * Called after the gain of a volume changed: the bus takes the new gain.
         *
         * @param volume the volume, which gives the new gain
         */
        @Override
        public void onGainChanged(@NotNull VolumeSource volume) {
            this.bus.setGain(volume.getGain());
        }

        /**
         * Starts following the volume: the bus takes its gain at once and at every change.
         */
        private void bind() {
            this.volume.addListener(this);
            this.bus.setGain(this.volume.getGain());
        }

        /**
         * Stops following the volume; the bus keeps its gain.
         */
        private void unbind() {
            this.volume.removeListener(this);
        }
    }

    /**
     * Hands the composition events of the window's input method to the client as input events; a changed composition that nothing shows is
     * cancelled.
     */
    private final class CompositionRoute implements TextCompositionListener {
        /**
         * Handles composed text that is final: the client hands it on as a {@link InputEvent.Type#COMPOSITION_COMMITTED} event.
         *
         * @param text the result text, possibly empty
         */
        @Override
        public void onCompositionCommitted(@NotNull String text) {
            SceneClient.this.handleWindowInput(InputEvent.createCompositionCommitted(text));
        }

        /**
         * Handles a changed composition: the client hands it on as a {@link InputEvent.Type#COMPOSITION_CHANGED} event and cancels a composition
         * with text that nothing shows.
         *
         * @param composition the composition; an empty text ends it
         */
        @Override
        public void onCompositionChanged(@NotNull TextComposition composition) {
            boolean shown = SceneClient.this.handleWindowInput(InputEvent.createCompositionChanged(composition));

            if (!shown && !composition.getText().isEmpty()) {
                SceneClient.this.inputMethod.cancelComposition();
            }
        }

        /**
         * Handles the end of a composition without text, for example when the platform cannot report the composition. The client hands it on
         * as a {@link InputEvent.Type#COMPOSITION_CANCELLED} event.
         */
        @Override
        public void onCompositionCancelled() {
            SceneClient.this.handleWindowInput(InputEvent.createCompositionCancelled());
        }
    }

    /**
     * Passes the events of the input script to the client's {@link InjectedInput} and saves the frame that a {@code shot} step requests.
     */
    private final class ScriptRoute implements InputScript.Sink {
        private int framebufferWidth;
        private int framebufferHeight;

        private @Nullable CompletableFuture<?> pendingShot;

        private ScriptRoute() {
            this.framebufferWidth  = 0;
            this.framebufferHeight = 0;

            this.pendingShot = null;
        }

        /**
         * @return the framebuffer width
         */
        @Override
        public int getFramebufferWidth() {
            return this.framebufferWidth;
        }

        /**
         * @return the framebuffer height
         */
        @Override
        public int getFramebufferHeight() {
            return this.framebufferHeight;
        }

        /**
         * Sets the framebuffer size of the frame whose steps run next.
         *
         * @param framebufferWidth  the framebuffer width in pixels
         * @param framebufferHeight the framebuffer height in pixels
         */
        private void setFramebufferSize(int framebufferWidth, int framebufferHeight) {
            this.framebufferWidth  = framebufferWidth;
            this.framebufferHeight = framebufferHeight;
        }

        /**
         * Handles a scripted key event.
         *
         * @param event the key press, repeat or release
         */
        @Override
        public void onKeyEvent(@NotNull InputEvent event) {
            InjectedInput input = SceneClient.this.injectedInput;

            switch (event.getType()) {
                case KEY_PRESSED -> input.pressKey(event.getKey(), event.getModifiers());
                case KEY_REPEATED -> input.repeatKey(event.getKey(), event.getModifiers());
                case KEY_RELEASED -> input.releaseKey(event.getKey(), event.getModifiers());
                default -> throw Exceptions.newIllegalArgumentException("Not a key event: {0}", event.getType());
            }
        }

        /**
         * Handles a scripted character input.
         *
         * @param codePoint the typed code point
         */
        @Override
        public void onCharacterTyped(int codePoint) {
            SceneClient.this.injectedInput.typeCharacter(codePoint);
        }

        /**
         * Moves the pointer to the scripted framebuffer position.
         *
         * @param horizontal the framebuffer column
         * @param vertical   the framebuffer row
         */
        @Override
        public void onPointerMoved(float horizontal, float vertical) {
            SceneClient.this.injectedInput.movePointer(horizontal, vertical);
        }

        /**
         * Handles a scripted pointer button event.
         *
         * @param button    the button
         * @param pressed   whether the button goes down, else up
         * @param modifiers the modifier mask ({@link KeyModifier#getMask()} bits)
         */
        @Override
        public void onPointerButton(@NotNull PointerButton button, boolean pressed, int modifiers) {
            if (pressed) {
                SceneClient.this.injectedInput.pressButton(button, modifiers);
            } else {
                SceneClient.this.injectedInput.releaseButton(button, modifiers);
            }
        }

        /**
         * Handles a scripted vertical wheel movement.
         *
         * @param offset the vertical wheel offset
         */
        @Override
        public void onWheelScrolled(double offset) {
            SceneClient.this.injectedInput.scrollWheel(0, offset);
        }

        /**
         * Saves the next drawn frame to the requested PNG file.
         *
         * @param file the PNG file the next drawn frame is saved to, as the script names it
         */
        @Override
        public void captureNext(@NotNull String file) {
            // The user named the file in a script of the command line; a script of the mod writes where the mod may.
            LocalFile target = SceneClient.this.inputScriptTyped ? LocalFile.of(Path.of(file).toAbsolutePath().normalize())
                                                                 : SceneClient.this.run.getContext().getFiles().getFile(file);

            this.pendingShot = SceneClient.this.captureFrame(target);
        }

        /**
         * Returns whether the frame a {@link #captureNext} call asked for is not saved yet.
         *
         * @return {@code true} if the asked frame is not saved yet, {@code false} otherwise
         */
        @Override
        public boolean isCapturePending() {
            return this.pendingShot != null && !this.pendingShot.isDone();
        }

        /**
         * Closes the client without a question to the player.
         */
        @Override
        public void exit() {
            SceneClient.this.requestQuit();
        }
    }

    /**
     * Cuts the clip of a drag to the window's own clip.
     *
     * @param dragClip   the clip of the drag in framebuffer pixels
     * @param windowClip the window's own clip, or {@code null} for none
     * @return the area both clips hold, the drag's clip without own clip, or the own clip if the two do not overlap
     */
    private static @NotNull PointerClip cutClip(@NotNull PointerClip dragClip, @Nullable PointerClip windowClip) {
        if (windowClip == null) {
            return dragClip;
        }

        float left = Math.max(dragClip.getLeft(), windowClip.getLeft());
        float top = Math.max(dragClip.getTop(), windowClip.getTop());
        float right = Math.min(dragClip.getRight(), windowClip.getRight());
        float bottom = Math.min(dragClip.getBottom(), windowClip.getBottom());

        return left < right && top < bottom ? PointerClip.of(left, top, right, bottom) : windowClip;
    }


    private final @NotNull ClientPlatform platform;
    private final @NotNull ModRun run;
    private final @NotNull LaunchRequest request;
    private final @NotNull WorkScope work;

    private final @NotNull ClientDisplay display;
    private final boolean ownsDisplay;

    private final @NotNull GraphicsDevice device;
    private final @NotNull UploadService uploads;
    private final @NotNull Canvas canvas;
    private final @NotNull AudioMixer audio;
    private final @NotNull CursorSurface cursor;
    private final @NotNull TextInputMethod inputMethod;

    private final @NotNull UiLayerStack layers;
    private final @NotNull SceneSwitcher<SceneClient, Canvas, ClientScene> scenes;

    private final @NotNull DoublePressDetector doublePresses;
    private final @NotNull List<@NotNull InputHandler> inputHandlers;
    private final @NotNull InjectedInput injectedInput;
    private final @NotNull ScriptRoute scriptRoute;

    private final @NotNull GameStage stage;
    private final @NotNull FrameDriver driver;
    private final @NotNull TickWatch tickWatch;

    private final @NotNull List<@NotNull FrameListener> frameListeners;
    private final @NotNull FrameCaptures captures;

    private final @NotNull WorkQueue frameQueue;
    private final @NotNull WorkLane frameLane;

    private final @NotNull Profile profile;
    private final @NotNull ProfileSection updateSection;
    private final @NotNull ProfileSection drawSection;
    private final @NotNull ProfileSection presentSection;
    private final @NotNull HostProfile hostProfile;

    private final @NotNull MusicPlaylist music;
    private final @NotNull SettingVolume soundVolume;
    private final @NotNull SettingVolume musicVolume;
    private final @NotNull Map<@NotNull AudioBus, @NotNull BusVolume> volumes;

    private final SettingValues.@NotNull Listener settingsListener;

    private @NotNull LongSupplier inputClock;

    private @Nullable InputScript inputScript;
    private long inputScriptFrame;
    private boolean inputScriptTyped;

    private @NotNull DisplayScale displayScale;
    private @Nullable UiSurface surface;
    private int width;
    private int height;

    /**
     * The size of the last framebuffer that had pixels.
     */
    private int framebufferWidth;
    private int framebufferHeight;

    /**
     * The clip the client set on the window for the running drag, or {@code null} while no drag clips the pointer.
     */
    private @Nullable PointerClip dragClip;
    /**
     * The window's own clip that comes back after the drag's clip, or {@code null} for none.
     */
    private @Nullable PointerClip windowClip;

    private boolean frameSkipped;
    private boolean quitRequested;

    private float audioFade;

    /**
     * Creates a {@link SceneClient} instance of an offscreen client without scenes: on the {@link HeadlessPlatform}, with an offscreen display
     * of the canvas's size that the client closes, without window pointer (its cursor surface shows nothing). The scenes' renderers render
     * through the canvas's device.
     *
     * @param run     the mod's run
     * @param request the launch request of the run
     * @param canvas  the canvas the scenes draw on
     * @param audio   the audio mixer of the scenes' sounds
     * @throws IllegalArgumentException if the run's settings hold no engine settings
     */
    @OpenToMods("The window of the game itself.")
    public SceneClient(@NotNull ModRun run, @NotNull LaunchRequest request, @NotNull ImageCanvas canvas, @NotNull AudioMixer audio) {
        this(new HeadlessPlatform(), run, request, canvas, audio);
    }

    private SceneClient(@NotNull HeadlessPlatform platform, @NotNull ModRun run, @NotNull LaunchRequest request, @NotNull ImageCanvas canvas,
                        @NotNull AudioMixer audio) {
        this(platform, run, request, ClientDisplay.createOffscreen(platform, run.getContext().getSettings(), canvas.getWidth(), canvas.getHeight()),
             true, canvas.getDevice(), canvas, audio, new HeadlessCursorSurface());
    }

    /**
     * Creates a {@link SceneClient} instance without scenes. The scenes' renderers render through the graphics device of the display's window.
     *
     * @param platform the client platform of the run: its decoders and extras
     * @param run      the mod's run
     * @param request  the launch request of the run
     * @param display  the display of the client's window, closed by the caller
     * @param canvas   the canvas the scenes draw on, of the graphics device of the display's window
     * @param audio    the audio mixer of the scenes' sounds
     * @param cursor   the surface that shows the window's pointer, closed by the caller
     * @throws IllegalArgumentException if the run's settings hold no engine settings
     */
    @OpenToMods("The window of the game itself.")
    public SceneClient(@NotNull ClientPlatform platform, @NotNull ModRun run, @NotNull LaunchRequest request, @NotNull ClientDisplay display,
                       @NotNull Canvas canvas, @NotNull AudioMixer audio, @NotNull CursorSurface cursor) {
        this(platform, run, request, display, false, display.getWindow().getGraphicsDevice(), canvas, audio, cursor);
    }

    private SceneClient(@NotNull ClientPlatform platform, @NotNull ModRun run, @NotNull LaunchRequest request,
                        @NotNull ClientDisplay display, boolean ownsDisplay,
                        @NotNull GraphicsDevice device, @NotNull Canvas canvas, @NotNull AudioMixer audio, @NotNull CursorSurface cursor) {
        this.platform = platform;
        this.run      = run;
        this.request  = request;
        this.work     = run.getContext().getWork().openChild(WORK_SCOPE_NAME);

        this.display     = display;
        this.ownsDisplay = ownsDisplay;

        this.device      = device;
        this.uploads     = UploadService.open(device, this.work, UploadSettings.createDefault());
        this.canvas      = canvas;
        this.audio       = audio;
        this.cursor      = cursor;
        this.inputMethod = display.getWindow().getTextInputMethod();

        this.layers = new UiLayerStack(new WindowClipboard(display::getWindow));
        this.scenes = new SceneSwitcher<>(this, new SwitchListener(), this.layers.getPointerCapture());

        this.doublePresses = new DoublePressDetector();
        this.inputHandlers = new CopyOnWriteArrayList<>();
        this.injectedInput = new InjectedInput(this::handleInput, this.doublePresses, this::readInputTime);
        this.scriptRoute   = new ScriptRoute();

        Integer controlPort = request.findControlPort();

        this.stage  = new GameStage();
        this.driver = controlPort != null ? new ControlledFrameDriver(this, controlPort) : new HostFrameDriver(request.isHidden());

        // The control is the first listener of the stage.
        this.tickWatch = new TickWatch(this.stage, this.driver::getTickTimeLimit);

        this.frameListeners = new CopyOnWriteArrayList<>();
        this.captures       = new FrameCaptures(this.device, this.work.getBlocking());

        this.frameQueue = new WorkQueue();
        this.frameLane  = this.frameQueue.getLane(this.work);

        // The engine's sections in the order of a frame.
        Profile frames = new Profile(PROFILE_LOOP_NAME, Profile.DEFAULT_REPORT_INTERVAL);
        ProfileSection eventsSection = frames.addSection(ClientHost.EVENTS_SECTION);

        this.profile        = frames;
        this.updateSection  = frames.addSection(UPDATE_SECTION);
        this.drawSection    = frames.addSection(DRAW_SECTION);
        this.presentSection = frames.addSection(ClientShell.PRESENT_SECTION);
        this.hostProfile    = new HostProfile(frames, eventsSection, frames.addSection(ClientHost.PACE_SECTION));

        this.music       = new MusicPlaylist(audio, platform.getSoundCodecs(), this.work.getBackground());
        this.soundVolume = new SettingVolume(run.getContext().getSettings(), EngineSettings.SOUND_VOLUME);
        this.musicVolume = new SettingVolume(run.getContext().getSettings(), EngineSettings.MUSIC_VOLUME);
        this.volumes     = new LinkedHashMap<>();

        this.settingsListener = this::applySetting;

        this.inputClock = () -> System.nanoTime() / NANOS_PER_MILLI;

        this.inputScript      = null;
        this.inputScriptFrame = 0;
        this.inputScriptTyped = false;

        this.displayScale = DisplayScale.ONE;
        this.surface      = null;
        this.width        = canvas.getWidth();
        this.height       = canvas.getHeight();

        this.framebufferWidth  = canvas.getWidth() > 0 ? canvas.getWidth() : UiSurface.MINIMUM_WIDTH;
        this.framebufferHeight = canvas.getHeight() > 0 ? canvas.getHeight() : UiSurface.MINIMUM_HEIGHT;

        this.dragClip   = null;
        this.windowClip = null;

        this.frameSkipped  = false;
        this.quitRequested = false;

        this.audioFade = FULL;

        SettingValues settings = run.getContext().getSettings();

        this.applySetting(EngineSettings.UI_SCALE);
        this.applySetting(EngineSettings.SOUND_VOLUME);
        this.applySetting(EngineSettings.MUSIC_VOLUME);
        this.applySetting(EngineSettings.DOUBLE_PRESS_INTERVAL);
        settings.addListener(this.settingsListener);

        this.inputMethod.setListener(new CompositionRoute());
        display.getWindow().setFileDropListener(this::dropFiles);
    }

    /**
     * @return the client platform of the run: its sound and video decoders and operating system extras
     */
    public @NotNull ClientPlatform getPlatform() {
        return this.platform;
    }

    /**
     * @return the mod's run: its context (settings, files, locale, logger, translator), identity, game definition, resources, formats and services
     */
    public @NotNull ModRun getRun() {
        return this.run;
    }

    /**
     * Returns the work scope of the client: the tasks and threads of its scenes, such as loads, which end when the client closes, after its
     * scenes. A game session's scope is its child.
     *
     * @return the work scope of the client
     */
    public @NotNull WorkScope getWork() {
        return this.work;
    }

    /**
     * Returns the lane of the frame thread, for work that finished on another thread: its tasks run in the update of a frame, before the scenes, also
     * while the window is minimized. A task the frame thread waits for never runs.
     *
     * @return the lane, whose waiting tasks are dropped when the client closes
     */
    public @NotNull WorkLane getFrameLane() {
        return this.frameLane;
    }

    /**
     * Returns the lane of the frame thread for the work of a scene ({@link #getFrameLane()}).
     *
     * @param scope the scope of the tasks
     * @return the lane, whose waiting tasks are dropped when the scope closes
     */
    public @NotNull WorkLane getFrameLane(@NotNull WorkScope scope) {
        return this.frameQueue.getLane(scope);
    }

    /**
     * @return the launch request of the run: a requested replay or game to join
     */
    public @NotNull LaunchRequest getLaunchRequest() {
        return this.request;
    }

    /**
     * @return the display of the client's window: its display mode, window size, vertical sync and frame limit, and the window itself
     */
    public @NotNull ClientDisplay getDisplay() {
        return this.display;
    }

    /**
     * @return the graphics device of the client's window and canvas, which the scenes' renderers render through
     */
    public @NotNull GraphicsDevice getGraphicsDevice() {
        return this.device;
    }

    /**
     * @return the upload service of the graphics device, whose uploads the client commits at the start of each frame's update
     */
    public @NotNull UploadService getUploads() {
        return this.uploads;
    }

    /**
     * @return the canvas the scenes draw on; a scene uploads its textures to it
     */
    public @NotNull Canvas getCanvas() {
        return this.canvas;
    }

    /**
     * @return the audio mixer of the scenes' sounds
     */
    public @NotNull AudioMixer getAudio() {
        return this.audio;
    }

    /**
     * @return the fade factor of the master gain from {@code 0} to {@code 1}, which the scenes set; {@code 1} until a scene sets another
     */
    public float getAudioFade() {
        return this.audioFade;
    }

    /**
     * Sets the fade factor of the master gain, for example to fade the sound out and in around a scene change: the master gain of the mixer is
     * the sound volume ({@link EngineSettings#SOUND_VOLUME}) times the factor, at once and whenever the volume changes. The factor stays across
     * scene switches until a scene sets another.
     *
     * @param audioFade the factor from {@code 0} (silent) to {@code 1} (the sound volume)
     * @throws IllegalArgumentException if the factor is not from {@code 0} to {@code 1}
     */
    public void setAudioFade(float audioFade) {
        if (!(audioFade >= SILENT && audioFade <= FULL)) {
            throw Exceptions.newIllegalArgumentException("Invalid audio fade: {0}", audioFade);
        }

        this.audioFade = audioFade;

        this.applyMasterGain();
    }

    /**
     * @return the music, which plays across the scenes on its own bus under the audio mixer's master bus
     */
    public @NotNull MusicPlaylist getMusic() {
        return this.music;
    }

    /**
     * @return the surface that shows the window's pointer, for a scene's {@link CursorController}
     */
    public @NotNull CursorSurface getCursor() {
        return this.cursor;
    }

    /**
     * @return the layer stack of the popups, dialogs and overlays over the scene, with the pointer capture of the running drag
     */
    public @NotNull UiLayerStack getLayers() {
        return this.layers;
    }

    /**
     * @return the scene switcher: a scene requests the next ({@link SceneSwitcher#replace}) or covers the current one ({@link SceneSwitcher#cover})
     */
    public @NotNull SceneSwitcher<SceneClient, Canvas, ClientScene> getScenes() {
        return this.scenes;
    }

    /**
     * Returns the detector that pairs the window's button presses into double presses, at the interval
     * {@link EngineSettings#DOUBLE_PRESS_INTERVAL} and the detector's own distance ({@link DoublePressDetector#setDistanceLimit}). Without a
     * control the injected presses of an input script use the same detector. With a control ({@link #findControl()}) all injected presses use a
     * separate detector with the same interval and distance.
     *
     * @return the double-press detector
     */
    public @NotNull DoublePressDetector getDoublePresses() {
        return this.doublePresses;
    }

    /**
     * @return the injected input of the client, which the input script and the control use
     */
    @ApiStatus.Internal
    public @NotNull InjectedInput getInjectedInput() {
        return this.injectedInput;
    }

    /**
     * Returns the stage of the client. A {@link org.fogofwarlabs.sc4j.engine.app.scene.ShownSession} shows its games on it. A scene that does not use
     * one must call {@link GameStage#show}, {@link GameStage#leave} and {@link GameStage#end}; the client calls the methods of the frame loop.
     *
     * @return the stage, the same for the whole run
     */
    public @NotNull GameStage getStage() {
        return this.stage;
    }

    /**
     * Returns the watch of the ticks of the games shown on the stage ({@link #getStage()}). It runs from the start of the client ({@link #start})
     * until the client closes. A game can add a listener, for example to store the replay while a tick stalls. The ticks have a time limit only in
     * a client with a control ({@link #findControl()}).
     *
     * @return the watch, the same for the whole run
     */
    public @NotNull TickWatch getTickWatch() {
        return this.tickWatch;
    }

    /**
     * @return the control of the client, or {@code null} if the launch request has no control port ({@link LaunchRequest#findControlPort()})
     */
    public @Nullable ClientControl findControl() {
        return this.driver.findControl();
    }

    /**
     * @return the client-wide input handlers in the order they see the input events, a read-only copy
     */
    public @NotNull List<@NotNull InputHandler> getInputHandlers() {
        return List.copyOf(this.inputHandlers);
    }

    /**
     * Sets the clock the window input stamps button presses with, for example the host's tick clock that a game's own timing follows; the next
     * press reads it. A client with a control ({@link #findControl()}) uses its client time instead.
     *
     * @param inputClock the clock in milliseconds
     */
    public void setInputClock(@NotNull LongSupplier inputClock) {
        this.inputClock = inputClock;
    }

    /**
     * @return the profile of the client's frames, in which the host, the shell and the client measure the engine sections
     */
    public @NotNull Profile getProfile() {
        return this.profile;
    }

    /**
     * @return the profile section of a frame's update, the parent of a mod's sections of its update
     */
    public @NotNull ProfileSection getUpdateSection() {
        return this.updateSection;
    }

    /**
     * @return the profile section of a frame's drawing, the parent of a mod's sections of its drawing
     */
    public @NotNull ProfileSection getDrawSection() {
        return this.drawSection;
    }

    /**
     * @return the profile section of a frame's present, which the shell measures ({@link ClientShell#PRESENT_SECTION})
     */
    public @NotNull ProfileSection getPresentSection() {
        return this.presentSection;
    }

    /**
     * @return the client's profile with the sections the host measures each pass of its loop in ({@link ClientHost#run})
     */
    public @NotNull HostProfile getHostProfile() {
        return this.hostProfile;
    }

    /**
     * Returns the current client time. It is constant during a frame, except in a client with a control ({@link #findControl()}), where a game that
     * is shown changes it to the start time of the game.
     *
     * @return the client time in milliseconds
     */
    public long getTime() {
        return this.driver.getTime();
    }

    /**
     * Returns whether the client time is held. A held client time changes only through an advance of the control ({@link #findControl()}); otherwise
     * the client time follows the host time.
     *
     * @return {@code true} if the client time is held, {@code false} otherwise
     */
    public boolean isTimeHeld() {
        return this.driver.isTimeHeld();
    }

    /**
     * Returns whether the client may clip and move the pointer of its window. A client whose window stays hidden ({@link LaunchRequest#isHidden()})
     * and a client with a control ({@link #findControl()}) must not change the pointer of the user. The client applies the result to the clips of its
     * drags; a game that clips or moves the pointer itself ({@link HostWindow#setPointerClip}) must call this method first.
     *
     * @return {@code true} if the client may clip and move the pointer, {@code false} otherwise
     */
    public boolean canClipPointer() {
        return this.driver.canClipPointer();
    }

    /**
     * @return the display scale the frames are drawn at
     */
    public @NotNull DisplayScale getDisplayScale() {
        return this.displayScale;
    }

    /**
     * Sets the display scale the next frames are drawn at; the {@link ClientShell} sets it from the window's content scale when it changes,
     * keeping the user's interface scale.
     *
     * @param displayScale the display scale
     */
    public void setDisplayScale(@NotNull DisplayScale displayScale) {
        this.displayScale = displayScale;
    }

    /**
     * Sets the user's interface scale for the next frames, drawn at the window's content scale times the given user scale. The client sets it
     * from the interface scale of the run's engine settings ({@link EngineSettings#UI_SCALE}); an options screen changes that setting instead.
     *
     * @param userScale the user's interface scale, {@code 1} for the operating system's scale
     * @throws IllegalArgumentException if the scale is not positive and finite
     */
    public void setUserScale(float userScale) {
        this.displayScale = DisplayScale.of(this.displayScale.getContentScale(), userScale);
    }

    /**
     * @return the interface surface of the current frame, or {@code null} before the first frame
     */
    public @Nullable UiSurface findSurface() {
        return this.surface;
    }

    /**
     * @return the width of the current frame in logical units
     */
    public int getWidth() {
        return this.width;
    }

    /**
     * @return the height of the current frame in logical units
     */
    public int getHeight() {
        return this.height;
    }

    /**
     * @return {@code true} if a scene asked the client to end, {@code false} otherwise
     */
    public boolean isQuitRequested() {
        return this.quitRequested;
    }

    /**
     * @return {@code true} if an input script feeds the client's input ({@link #runInputScript}), also after its last step, {@code false} otherwise
     */
    public boolean isInputScripted() {
        return this.inputScript != null;
    }

    /**
     * Returns whether a key is down for the client: down in the client's window, or pressed by the input script or the control and not released
     * since. The keys of the window are ignored while a control holds the client time.
     *
     * @param key the key
     * @return {@code true} if the key is down, {@code false} otherwise; {@link Key#UNKNOWN} is never down
     */
    public boolean isKeyDown(@NotNull Key key) {
        boolean windowKeyDown = this.driver.isWindowInputAccepted() && this.display.getWindow().isKeyDown(key);

        return windowKeyDown || this.injectedInput.isKeyDown(key);
    }

    /**
     * @return the driver of the frames
     */
    @NotNull FrameDriver getDriver() {
        return this.driver;
    }


    /**
     * Creates the first scene with the mod's factory and opens it; the input script of the launch request ({@link LaunchRequest#findInputScript()})
     * runs from the first frame on ({@link #runInputScript}). If the launch request has a control port, the port opens before the factory creates
     * the scene, and the script console of the control opens after that, before the scene opens ({@link ClientControl#addConsoleApi}).
     *
     * @param factory the mod's factory of the first scene
     * @throws ModException             if the mod refuses the launch request or a prelude of the script console fails
     * @throws IOException              if the first scene cannot be opened, the input script cannot be read or the control port cannot be opened
     * @throws IllegalArgumentException if a step of the input script is malformed
     * @throws IllegalStateException    if the client was started already
     */
    @OpenToMods("Reads the input script and opens the control port that the user typed.")
    public void start(@NotNull ClientFactory factory) throws ModException, IOException {
        if (this.scenes.findScene() != null) {
            throw Exceptions.newIllegalStateException("The client was started already.");
        }

        Path inputScriptFile = this.request.findInputScript();

        if (inputScriptFile != null) {
            this.startInputScript(InputScript.load(inputScriptFile), true);
        }

        this.driver.start();
        this.tickWatch.start(this.work);

        ClientScene first = factory.createFirstScene(this);

        this.driver.openConsole();

        try {
            this.scenes.start(first);
        } catch (IOException | RuntimeException exception) {
            this.stage.failOpening(SimulationEnd.ofFailure(exception));

            throw exception;
        }
    }

    /**
     * Runs an input script from the next frame on, in place of one the client ran before: each frame ({@link #runFrame}) first runs the steps due
     * and hands their events to {@link #handleInput} as window input. A {@code wait} step counts the frames the client draws; a skipped frame
     * ({@link #skipFrame}) does not count. Pointer steps place the script's pointer, where its button and wheel events happen; button presses are
     * paired into double presses by the client's detector at the input clock ({@link #getDoublePresses}, {@link #readInputTime}); a {@code shot}
     * step saves the next drawn frame as a PNG file, a relative path in the mod's storage folder ({@link ModFiles#getFile}), and holds the following
     * steps until the file is written, and {@code exit} asks the client to end ({@link #requestQuit}).
     *
     * @param inputScript the script, not run yet
     */
    public void runInputScript(@NotNull InputScript inputScript) {
        this.startInputScript(inputScript, false);
    }

    /**
     * Runs an input script from the next frame on.
     *
     * @param inputScript the script, not run yet
     * @param typed       {@code true} if the user named the script on the command line, {@code false} if the mod gave it
     */
    private void startInputScript(@NotNull InputScript inputScript, boolean typed) {
        this.inputScript      = inputScript;
        this.inputScriptFrame = 0;
        this.inputScriptTyped = typed;
    }

    /**
     * Adds a client-wide input handler after the others. The client-wide handlers see every input event before the layers and the scenes
     * ({@link #handleInput}), in the order they were added, with its pointer position in logical units: a handler that takes an event (returns
     * {@code true}) ends its route, so no later handler, no layer and no scene sees it; a handler that only follows the input, for example the
     * pointer and button state or the key states a game records, returns {@code false} and the event goes on. A taken press or release is not
     * seen by a drag of the layers either. A handler added or removed while an event is handled takes part from the next event on. The client
     * holds its handlers until they are removed, across scene switches.
     *
     * @param handler the handler, for example of client-wide hotkeys
     */
    public void addInputHandler(@NotNull InputHandler handler) {
        this.inputHandlers.add(handler);
    }

    /**
     * Removes a client-wide input handler.
     *
     * @param handler the handler
     * @return {@code true} if the client held the handler, {@code false} otherwise
     */
    public boolean removeInputHandler(@NotNull InputHandler handler) {
        return this.inputHandlers.remove(handler);
    }

    /**
     * Adds a frame listener after the others. Each frame calls the listeners in the order they were added, after the requested scene switch and
     * the mixer and music updates and before the scenes update ({@link #runFrame}). A listener added or removed while they are called takes part
     * from the next frame on. The client holds its listeners until they are removed, across scene switches.
     *
     * @param listener the listener
     */
    public void addFrameListener(@NotNull FrameListener listener) {
        this.frameListeners.add(listener);
    }

    /**
     * Removes a frame listener.
     *
     * @param listener the listener
     * @return {@code true} if the client held the listener, {@code false} otherwise
     */
    public boolean removeFrameListener(@NotNull FrameListener listener) {
        return this.frameListeners.remove(listener);
    }

    /**
     * Binds the gain of a mixer bus to a volume setting the mod declares in its manifest, an {@code integer} setting in percent of the run's
     * settings with the mod's own default (for example the volume of the sound effects or of the voices), beside the engine's sound and music
     * volumes: the bus follows the setting's {@link SettingVolume} without on/off switch ({@link #bindVolume(AudioBus, VolumeSource)}), full gain
     * while the setting has no value.
     *
     * @param bus    a bus of the client's mixer ({@link AudioMixer#createBus}), not its master bus
     * @param volume the key of the volume setting in percent, {@code 0} silent to {@code 100} full
     * @throws IllegalArgumentException if the bus is the master bus or the run's settings have no setting of the key
     */
    public void bindVolume(@NotNull AudioBus bus, @NotNull SettingKey<Integer> volume) {
        this.bindVolume(bus, new SettingVolume(this.run.getContext().getSettings(), volume));
    }

    /**
     * Binds the gain of a mixer bus to a volume, for example a volume setting of the run's settings or of its in-game options with an on/off
     * switch ({@link SettingVolume}): the bus takes the volume's gain at once and at every change, silent while the switch is off. A bus follows
     * one volume; binding it again replaces its volume. The master bus follows the sound volume and the fade factor ({@link #setAudioFade}) and
     * binds to no volume. The client stops following the volumes when it closes.
     *
     * @param bus    a bus of the client's mixer ({@link AudioMixer#createBus}), not its master bus
     * @param volume the volume
     * @throws IllegalArgumentException if the bus is the master bus
     */
    public void bindVolume(@NotNull AudioBus bus, @NotNull VolumeSource volume) {
        if (bus.isMaster()) {
            throw Exceptions.newIllegalArgumentException("The master bus follows the sound volume: {0}", volume);
        }

        BusVolume binding = new BusVolume(bus, volume);

        this.unbindVolume(bus);
        this.volumes.put(bus, binding);
        binding.bind();
    }

    /**
     * Unbinds a mixer bus from its volume; the bus keeps its gain.
     *
     * @param bus the bus
     * @return {@code true} if the bus followed a volume, {@code false} otherwise
     */
    public boolean unbindVolume(@NotNull AudioBus bus) {
        BusVolume binding = this.volumes.remove(bus);

        if (binding == null) {
            return false;
        }

        binding.unbind();

        return true;
    }

    /**
     * Asks the client to end: the next frame is the last.
     */
    public void requestQuit() {
        this.quitRequested = true;
    }

    /**
     * Captures the next drawn frame as a PNG picture. The pixels are read once the frame is drawn; the picture is encoded on the blocking lane of the
     * client's scope, which also completes the future.
     *
     * @return the future of the PNG bytes, which is cancelled if the client closes before it draws a frame
     */
    public @NotNull CompletableFuture<byte @NotNull []> captureFrame() {
        return this.captures.add("memory", picture -> picture);
    }

    /**
     * Saves the next drawn frame as a PNG file. The pixels are read once the frame is drawn; the file is written on the blocking lane of the client's
     * scope, which also completes the future.
     *
     * @param file the file
     * @return the future of the saved file; it fails with an {@link IOException} if the file cannot be written and is cancelled if the client closes
     *         before it draws a frame
     */
    public @NotNull CompletableFuture<@NotNull LocalFile> captureFrame(@NotNull LocalFile file) {
        return this.captures.add(file.toString(), picture -> {
            file.write(picture);
            LOGGER.info("FRAME SAVED: {0}", file);

            return file;
        });
    }

    /**
     * Skips the drawing and the present of the frame that runs, for a scene with a draw throttle of its own that called it in its update: the
     * frame ends after the update ({@link FrameResult#SKIPPED}), the shell presents nothing, polls the window events and runs the next frame at
     * once, without waiting under the frame limit. The window keeps the last presented frame. The request holds for the running frame only; the
     * last frame of the client is drawn.
     */
    public void skipFrame() {
        this.frameSkipped = true;
    }

    /**
     * Reads the input clock: the time the window input stamps a button press with.
     * <p>
     * The time is the client time if the client has a control ({@link #findControl()}), else that of the clock a scene set
     * ({@link #setInputClock}) or of the Java virtual machine's monotonic clock.
     *
     * @return the time in milliseconds
     */
    public long readInputTime() {
        return this.driver.readInputTime(this.inputClock);
    }

    /**
     * Passes an input event of the window to {@link #handleInput}, unless the client has a control that does not accept it.
     *
     * @param event the event, its pointer position in framebuffer pixels
     * @return {@code true} if a client-wide handler, a layer or the scene used the event, {@code false} otherwise
     */
    boolean handleWindowInput(@NotNull InputEvent event) {
        return this.driver.acceptWindowInput(event) && this.handleInput(event);
    }

    /**
     * Hands an input event to the client-wide input handlers ({@link #addInputHandler}), then, unless one of them took it, to the layers, then
     * to the current scene, its pointer position converted from framebuffer pixels to the logical units of the current frame's surface
     * (unchanged before the first frame). Past the client-wide handlers, a composition event goes only to what takes text: the layers when one
     * takes text, else the current scene when it takes text and the layers pass the keys on. Afterwards text input is enabled while a layer or
     * the scene takes text.
     *
     * @param event the event, its pointer position in framebuffer pixels
     * @return {@code true} if a client-wide handler, a layer or the scene used the event, {@code false} otherwise
     */
    public boolean handleInput(@NotNull InputEvent event) {
        UiSurface current = this.surface;
        InputEvent handed = event;

        if (current != null && !current.isPixelExact() && event.hasPosition()) {
            handed = event.createAt(current.toLogicalX(event.getX()), current.toLogicalY(event.getY()));
        }

        boolean used = this.routeClientInput(handed) || (handed.isCompositionEvent() ? this.routeComposition(handed) : this.routeEvent(handed));

        this.updateTextInput();
        this.updateDragClip();

        return used;
    }

    /**
     * Asks the current scene whether the window stays open, once the user closes it ({@link ClientScene#handleCloseRequest}).
     *
     * @return {@code true} to keep the window open, {@code false} to close it, also after {@link #requestQuit}
     */
    boolean handleCloseRequest() {
        ClientScene scene = this.scenes.findScene();

        return !this.quitRequested && scene != null && scene.handleCloseRequest();
    }

    /**
     * Runs one frame: runs the steps of the input script that are due ({@link #runInputScript}), applies the requested scene switch, takes the
     * current scene's frame context for the display's frame limit, calls the frame listeners ({@link #addFrameListener}), updates the scenes and
     * draws them, in the logical units of the framebuffer at the client's display scale, lowered where the scenes or the engine minimum need a larger
     * logical area. The current scene's renderer renders its passes first; without one the canvas draws a black background under the scene. A frame
     * whose update skipped it ({@link #skipFrame}) draws nothing; a drawn frame is passed to the pending captures ({@link #captureFrame}). At
     * the end of each frame the run's settings and options that changed are saved ({@link ModRun#saveChangedSettings}); a failure is logged. The
     * uploads due are committed after the steps of the input script ({@link UploadService#commitOnRenderThread}), then the tasks of the frame lane
     * run ({@link #getFrameLane()}).
     * <p>
     * A framebuffer without pixels, as a minimized window has, runs everything but the drawing and the input script, at the size of the last
     * framebuffer that had pixels.
     * <p>
     * If the client has a control ({@link #findControl()}), the frame first runs the pending requests and computes the client time from the given
     * host time; the scenes are updated with this client time. Finished operations are answered at the end of the frame.
     *
     * @param time              the client time in milliseconds, or the host time if the client has a control
     * @param framebufferWidth  the framebuffer width in pixels, {@code 0} while the window is minimized
     * @param framebufferHeight the framebuffer height in pixels, {@code 0} while the window is minimized
     * @return {@link FrameResult#LAST} once a scene asked the client to end, {@link FrameResult#SKIPPED} if the frame was not drawn,
     *         {@link FrameResult#PRESENTED} otherwise
     * @throws IOException if a scene cannot read a resource it draws
     */
    @OpenToMods("Writes the picture the input script names.")
    public @NotNull FrameResult runFrame(long time, int framebufferWidth, int framebufferHeight) throws IOException {
        this.frameSkipped = false;

        boolean hidden = framebufferWidth <= 0 || framebufferHeight <= 0;
        UiSurface current;

        this.updateSection.begin();

        try {
            this.driver.beginFrame(time, framebufferWidth, framebufferHeight);
            this.stage.beginUpdate();

            if (!hidden) {
                this.advanceInputScript(framebufferWidth, framebufferHeight);
            }

            this.uploads.commitOnRenderThread(this.uploads.getSettings().getFrameCommitBudget().toNanos());
            this.frameQueue.run(FRAME_WORK_BUDGET);

            this.cursor.setScale(this.displayScale.getWholeScale());
            this.scenes.applyPendingScene(this.getTime());

            ClientScene scene = this.scenes.findScene();

            current = this.placeSurface(framebufferWidth, framebufferHeight);

            this.display.setFrameContext(scene != null ? scene.getFrameContext() : FrameContext.MENU);

            // Showing a game while a scene opens changes the client time to the start time of the game.
            this.audio.update(this.getTime());
            this.music.update(this.getTime());

            for (FrameListener listener : this.frameListeners) {
                listener.onFrame(this.getTime());
            }

            this.scenes.update(this.getTime());
            this.updateTextInput();
            this.updateDragClip();

            this.stage.endUpdate();
            this.driver.endUpdate();
        } finally {
            this.updateSection.end();
        }

        boolean drawn = !hidden && (this.quitRequested || this.driver.isFrameDrawn(this.frameSkipped));

        if (!drawn) {
            this.driver.endFrame(false);
            this.saveChangedSettings();

            return this.quitRequested ? FrameResult.LAST : FrameResult.SKIPPED;
        }

        this.drawFrame(current);
        this.inputScriptFrame++;
        this.captures.write(framebufferWidth, framebufferHeight);

        this.driver.endFrame(true);
        this.saveChangedSettings();

        return this.quitRequested ? FrameResult.LAST : FrameResult.PRESENTED;
    }

    /**
     * Draws the current frame again and presents it on the window at once, for a scene that works for longer than a frame, for example one that
     * loads a game in one blocking call: each call shows the scene's progress. The current scene's renderer, the scene and the layers draw as
     * they are, at the surface of the last frame (before the first frame, of the window's framebuffer), without a scene update, a scene switch or
     * input. The mixer is updated at the time of the last frame ({@link AudioMixer#update}), so streamed sounds such as the music keep playing
     * while gain fades hold still. A scene calls it only inside its own long work; the shell presents the frames of its main loop by itself.
     *
     * @throws IOException if a scene cannot read a resource it draws
     */
    @OpenToMods("The window of the game itself.")
    public void presentFrame() throws IOException {
        HostWindow window = this.display.getWindow();
        UiSurface current = this.surface;

        if (current == null) {
            current = this.placeSurface(window.getFramebufferWidth(), window.getFramebufferHeight());
        }

        this.updateDragClip();
        this.audio.update(this.getTime());
        this.drawFrame(current);
        window.present();
    }

    private void advanceInputScript(int framebufferWidth, int framebufferHeight) {
        InputScript script = this.inputScript;

        if (script == null || script.isFinished()) {
            return;
        }

        this.scriptRoute.setFramebufferSize(framebufferWidth, framebufferHeight);
        script.advance(this.inputScriptFrame, this.scriptRoute);
    }

    private boolean routeClientInput(@NotNull InputEvent event) {
        for (InputHandler handler : this.inputHandlers) {
            if (handler.handleInput(event)) {
                return true;
            }
        }

        return false;
    }

    private boolean routeEvent(@NotNull InputEvent event) {
        return this.layers.handleInput(event) || this.scenes.handleInput(event);
    }

    private boolean routeComposition(@NotNull InputEvent event) {
        if (this.layers.isTakingText()) {
            return this.layers.handleInput(event);
        }

        return !this.layers.hasModal() && this.isSceneTakingText() && this.scenes.handleInput(event);
    }

    private boolean isSceneTakingText() {
        ClientScene scene = this.scenes.findScene();

        return scene != null && scene.isTakingText();
    }

    private void updateTextInput() {
        boolean takingText = this.layers.isTakingText() || !this.layers.hasModal() && this.isSceneTakingText();

        if (takingText != this.inputMethod.isEnabled()) {
            this.inputMethod.setEnabled(takingText);
        }
    }

    /**
     * Sets the window's pointer clip to the clip of the running drag within the window's own clip ({@link #cutClip}), and gives the window its
     * own clip back once no drag clips the pointer. A clip set on the window during the drag becomes its own clip. Does nothing if the client may not
     * clip the pointer ({@link #canClipPointer()}).
     */
    private void updateDragClip() {
        if (!this.canClipPointer()) {
            return;
        }

        PointerClip applied = this.dragClip;
        PointerClip wanted = this.findDragClip();

        if (applied == null && wanted == null) {
            return;
        }

        HostWindow window = this.display.getWindow();
        PointerClip current = window.findPointerClip();

        if (applied == null || !applied.equals(current)) {
            this.windowClip = current;
        }

        PointerClip clip = wanted != null ? cutClip(wanted, this.windowClip) : this.windowClip;

        if (!Objects.equals(clip, current)) {
            window.setPointerClip(clip);
        }

        this.dragClip = wanted != null ? clip : null;

        if (wanted == null) {
            this.windowClip = null;
        }
    }

    /**
     * Finds the clip of the running drag, converted from the logical units of the current frame's surface to framebuffer pixels.
     */
    private @Nullable PointerClip findDragClip() {
        PointerClip clip = this.layers.getPointerCapture().findClip();
        UiSurface current = this.surface;

        if (clip == null || current == null || current.isPixelExact()) {
            return clip;
        }

        return PointerClip.of(current.toFramebufferX(clip.getLeft()), current.toFramebufferY(clip.getTop()),
                              current.toFramebufferX(clip.getRight()), current.toFramebufferY(clip.getBottom()));
    }

    /**
     * Hands dropped files and folders to the scenes. The drop allows the mod to read them for the rest of the run; a path that no permission can name
     * and a place of SC4J itself are left out. A drop while a control holds the client time does nothing.
     *
     * @param paths the dropped paths
     */
    private void dropFiles(@NotNull List<Path> paths) {
        if (!this.driver.isWindowInputAccepted()) {
            return;
        }

        PermissionStore permissions = this.run.getContext().getPermissionStore();
        List<LocalFile> files = new ArrayList<>();
        List<LocalFolder> folders = new ArrayList<>();

        for (Path path : paths) {
            boolean isFolder = Files.isDirectory(path);
            Permission permission;

            try {
                permission = isFolder ? Permission.ofReadFolder(path.toString()) : Permission.ofReadFile(path.toString());
            } catch (IllegalArgumentException exception) {
                LOGGER.warning("DROP: {0} is left out: {1}", path, exception.getMessage());

                continue;
            }

            // A place that belongs to SC4J itself is not granted.
            if (!permissions.grant(permission)) {
                continue;
            }

            if (isFolder) {
                folders.add(LocalFolder.of(path, permissions));
            } else {
                files.add(LocalFile.of(path, permissions));
            }
        }

        if (files.isEmpty() && folders.isEmpty()) {
            return;
        }

        HostWindow window = this.display.getWindow();
        float x = (float) (window.getPointerX() * window.getFramebufferWidth() / Math.max(window.getWidth(), 1));
        float y = (float) (window.getPointerY() * window.getFramebufferHeight() / Math.max(window.getHeight(), 1));

        this.handleInput(InputEvent.createFilesDropped(files, folders, x, y));
    }

    /**
     * Makes the interface surface of a frame.
     *
     * @param framebufferWidth  the framebuffer width in pixels
     * @param framebufferHeight the framebuffer height in pixels
     * @return the surface of the framebuffer, or of the last one that had pixels if this one has none
     */
    private @NotNull UiSurface placeSurface(int framebufferWidth, int framebufferHeight) {
        if (framebufferWidth > 0 && framebufferHeight > 0) {
            this.framebufferWidth  = framebufferWidth;
            this.framebufferHeight = framebufferHeight;
        }

        UiSurface current = UiSurface.of(this.framebufferWidth, this.framebufferHeight, this.displayScale)
                                     .fitTo(this.findMinimumWidth(), this.findMinimumHeight());

        this.surface = current;
        this.width   = current.getWidth();
        this.height  = current.getHeight();

        return current;
    }

    private void drawFrame(@NotNull UiSurface current) throws IOException {
        ClientScene scene = this.scenes.findScene();
        FrameRenderer renderer = scene != null ? scene.findFrameRenderer() : null;

        this.drawSection.begin();

        try {
            this.layers.place(this.width, this.height);

            if (renderer != null) {
                renderer.render(this.device, current);
            }

            this.canvas.begin(current);

            if (renderer == null) {
                this.canvas.fillRectangle(0, 0, this.width, this.height, BACKGROUND_COLOR);
            }

            try {
                this.scenes.draw(this.canvas);
                this.layers.draw(this.canvas);
            } finally {
                this.canvas.end();
            }
        } finally {
            this.drawSection.end();
        }
    }

    private void saveChangedSettings() {
        try {
            this.run.saveChangedSettings();
        } catch (IOException exception) {
            LOGGER.warning("SETTINGS NOT SAVED: {0}", exception.getMessage());
        }
    }

    private int findMinimumWidth() {
        ClientScene current = this.scenes.findScene();
        int width = Math.max(UiSurface.MINIMUM_WIDTH, current != null ? current.getMinimumWidth() : 0);

        return Math.max(width, this.layers.getMinimumWidth());
    }

    private int findMinimumHeight() {
        ClientScene current = this.scenes.findScene();
        int height = Math.max(UiSurface.MINIMUM_HEIGHT, current != null ? current.getMinimumHeight() : 0);

        return Math.max(height, this.layers.getMinimumHeight());
    }

    private void applySetting(@NotNull SettingKey<?> key) {
        SettingValues settings = this.run.getContext().getSettings();

        if (key.equals(EngineSettings.UI_SCALE)) {
            this.setUserScale(DisplayScale.toUserScale(settings.get(EngineSettings.UI_SCALE)));
        } else if (key.equals(EngineSettings.SOUND_VOLUME)) {
            this.applyMasterGain();
        } else if (key.equals(EngineSettings.MUSIC_VOLUME)) {
            this.music.setVolume(this.musicVolume.getGain());
        } else if (key.equals(EngineSettings.DOUBLE_PRESS_INTERVAL)) {
            this.doublePresses.setTimeLimit(settings.get(EngineSettings.DOUBLE_PRESS_INTERVAL));
        }
    }

    /**
     * Sets the master gain of the mixer: the sound volume times the fade factor.
     */
    private void applyMasterGain() {
        this.audio.getMasterBus().setGain(this.soundVolume.getGain() * this.audioFade);
    }

    /**
     * Stops following the volumes of the bound buses; the buses keep their gains.
     */
    private void unbindVolumes() {
        for (BusVolume binding : this.volumes.values()) {
            binding.unbind();
        }

        this.volumes.clear();
    }

    /**
     * Disposes resources: stops taking the window's file drops and composition events and disables text input, then closes the layers, then
     * every scene, then reports the end of a game that is not reported yet, then stops the watch of the ticks, then closes the control, which sends
     * the pending game ends and answers the pending operations with an error, then gives the window back its own pointer clip if a drag ran, then
     * ends a session of the profile still running, then closes the upload service, then stops the music and closes its tracks, then cancels the
     * captures of frames that were not drawn, then closes the client's work scope, stops following the bound volumes and the run's settings, and
     * closes an offscreen display the client made.
     */
    @OpenToMods("The window of the game itself.")
    @Override
    public void close() {
        HostWindow window = this.display.getWindow();

        IgnoreException.execute(
                () -> window.setFileDropListener(null),
                () -> this.inputMethod.setListener(null),
                () -> this.inputMethod.setEnabled(false),
                this.layers::close,
                this.scenes::close,
                this.stage::endOpening,
                this.tickWatch::close,
                this.driver::close,
                this::updateDragClip,
                this.profile::endSession,
                this.uploads::close,
                this.music::close,
                this.captures::cancel,
                this.work::close,
                this::unbindVolumes,
                () -> this.run.getContext().getSettings().removeListener(this.settingsListener)
        );

        if (this.ownsDisplay) {
            IgnoreException.execute(
                    this.display::close
            );
        }
    }
}
