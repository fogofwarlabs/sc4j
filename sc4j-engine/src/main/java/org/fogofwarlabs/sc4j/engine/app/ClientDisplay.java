package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.fogofwarlabs.sc4j.engine.client.host.ClientHost;
import org.fogofwarlabs.sc4j.engine.client.host.HostWindow;
import org.fogofwarlabs.sc4j.engine.client.host.WindowSettings;
import org.fogofwarlabs.sc4j.engine.client.platform.ClientPlatform;
import org.fogofwarlabs.sc4j.engine.client.platform.HeadlessPlatform;
import org.fogofwarlabs.sc4j.engine.mod.ModRun;
import org.fogofwarlabs.sc4j.manifest.settings.DisplayMode;
import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.fogofwarlabs.sc4j.manifest.settings.VsyncMode;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Controls how a client's window occupies the screen: its display mode, its size in windowed mode, its vertical sync and the frame limits of
 * the client's main loop in menus and in games. The run's engine settings ({@link EngineSettings}) hold them; the display applies them to the
 * window when it is created and whenever they change. A scene changes them through the setters here or through the settings; the changes are
 * saved with the run's settings ({@link ModRun#saveChangedSettings}).
 * <p>
 * The frame limit in effect is the one of the current scene's frame context ({@link #getFrameContext}, set by the client each frame from
 * {@link ClientScene#getFrameContext}). A mod or a scene may override the display mode, the vertical sync and the frame limit
 * ({@link #setDisplayModeOverride}, {@link #setVsyncOverride}, {@link #setFrameLimitOverride}), for example to open a run in a window, to
 * throttle its drawing or to draw unpaced during a load: an override applies at once, does not change the saved settings and stays until it
 * is lifted with {@code null}. The values in effect are {@link #getAppliedDisplayMode}, {@link #getAppliedVsync} and
 * {@link #getAppliedFrameLimit}.
 */
public final class ClientDisplay implements AutoCloseable {
    /**
     * The title of the window of an offscreen display.
     */
    private static final @NotNull String OFFSCREEN_TITLE = "offscreen";

    /**
     * Creates a {@link ClientDisplay} instance of an offscreen client: a window of a fixed size on a new host of the platform, never shown. The
     * display closes that host with itself.
     *
     * @param platform the platform of the offscreen client, for example the {@link HeadlessPlatform}
     * @param settings the run's settings, the engine settings among them
     * @param width    the width of the offscreen window in pixels
     * @param height   the height of the offscreen window in pixels
     * @return the created {@link ClientDisplay} instance
     * @throws IllegalArgumentException if the settings hold no engine settings
     */
    @OpenToMods("The window of the game itself.")
    public static @NotNull ClientDisplay createOffscreen(@NotNull ClientPlatform platform, @NotNull SettingValues settings, int width, int height) {
        ClientHost host = platform.createHost();
        HostWindow window = host.createWindow(new WindowSettings.Builder(OFFSCREEN_TITLE, width, height).build());

        return new ClientDisplay(window, settings, host);
    }


    private final @NotNull HostWindow window;
    private final @NotNull SettingValues settings;
    private final SettingValues.@NotNull Listener listener;

    private final @Nullable ClientHost ownedHost;

    private @NotNull FrameContext frameContext;
    private @Nullable DisplayMode displayModeOverride;
    private @Nullable VsyncMode vsyncOverride;
    private @Nullable Integer frameLimitOverride;

    private boolean sizing;

    /**
     * Creates a {@link ClientDisplay} instance over a window and applies the run's engine settings to it; the caller closes the window after
     * the display.
     *
     * @param window   the client's window
     * @param settings the run's settings, the engine settings among them
     * @throws IllegalArgumentException if the settings hold no engine settings
     */
    public ClientDisplay(@NotNull HostWindow window, @NotNull SettingValues settings) {
        this(window, settings, null);
    }

    private ClientDisplay(@NotNull HostWindow window, @NotNull SettingValues settings, @Nullable ClientHost ownedHost) {
        this.window   = window;
        this.settings = settings;
        this.listener = this::applySetting;

        this.ownedHost = ownedHost;

        this.frameContext        = FrameContext.MENU;
        this.displayModeOverride = null;
        this.vsyncOverride       = null;
        this.frameLimitOverride  = null;

        this.sizing = false;

        this.applyDisplayMode();
        this.applyVsync();
        this.settings.addListener(this.listener);
    }

    /**
     * @return the client's window: its size, content scale, focus, pointer, clipboard and dropped files
     */
    public @NotNull HostWindow getWindow() {
        return this.window;
    }

    /**
     * @return how the window occupies the screen by the saved settings
     */
    public @NotNull DisplayMode getDisplayMode() {
        return this.settings.get(EngineSettings.WINDOW_MODE);
    }

    /**
     * Sets how the window occupies the screen by the saved settings; without an override the window takes it at once.
     *
     * @param mode the display mode
     */
    public void setDisplayMode(@NotNull DisplayMode mode) {
        this.settings.set(EngineSettings.WINDOW_MODE, mode);
    }

    /**
     * @return the display mode set in place of the saved one, or {@code null} without an override
     */
    public @Nullable DisplayMode findDisplayModeOverride() {
        return this.displayModeOverride;
    }

    /**
     * Sets a display mode in place of the saved one, or lifts it; the window takes the mode in effect at once. The saved settings do not
     * change.
     *
     * @param mode the display mode, or {@code null} to return to the saved one
     */
    @OpenToMods("The window of the game itself.")
    public void setDisplayModeOverride(@Nullable DisplayMode mode) {
        this.displayModeOverride = mode;

        this.applyDisplayMode();
    }

    /**
     * @return how the window occupies the screen in effect: the override, otherwise the saved display mode
     */
    public @NotNull DisplayMode getAppliedDisplayMode() {
        DisplayMode override = this.displayModeOverride;

        return override != null ? override : this.getDisplayMode();
    }

    /**
     * @return the width of the window in windowed mode, in logical units of its monitor
     */
    public int getWindowWidth() {
        return this.settings.get(EngineSettings.WINDOW_WIDTH);
    }

    /**
     * @return the height of the window in windowed mode, in logical units of its monitor
     */
    public int getWindowHeight() {
        return this.settings.get(EngineSettings.WINDOW_HEIGHT);
    }

    /**
     * Sets the size of the window in windowed mode; a window in windowed mode takes it at once, in one change.
     *
     * @param width  the width in logical units of the window's monitor
     * @param height the height in logical units of the window's monitor
     * @throws IllegalArgumentException if a size is outside the range of its engine setting
     */
    @OpenToMods("The window of the game itself.")
    public void setWindowSize(int width, int height) {
        this.sizing = true;

        try {
            this.settings.set(EngineSettings.WINDOW_WIDTH, width);
            this.settings.set(EngineSettings.WINDOW_HEIGHT, height);
        } finally {
            this.sizing = false;
        }

        this.window.setWindowedSize(this.getWindowWidth(), this.getWindowHeight());
    }

    /**
     * @return how the presented frames wait for the display by the saved settings
     */
    public @NotNull VsyncMode getVsync() {
        return this.settings.get(EngineSettings.VSYNC);
    }

    /**
     * Sets how the presented frames wait for the display by the saved settings; without an override the next frame waits so.
     *
     * @param mode the vertical sync
     */
    public void setVsync(@NotNull VsyncMode mode) {
        this.settings.set(EngineSettings.VSYNC, mode);
    }

    /**
     * @return the vertical sync set in place of the saved one, or {@code null} without an override
     */
    public @Nullable VsyncMode findVsyncOverride() {
        return this.vsyncOverride;
    }

    /**
     * Sets a vertical sync in place of the saved one, or lifts it; the next frame waits so. The saved settings do not change.
     *
     * @param mode the vertical sync, or {@code null} to return to the saved one
     */
    @OpenToMods("The window of the game itself.")
    public void setVsyncOverride(@Nullable VsyncMode mode) {
        this.vsyncOverride = mode;

        this.applyVsync();
    }

    /**
     * @return how the presented frames wait for the display in effect: the override, otherwise the saved vertical sync
     */
    public @NotNull VsyncMode getAppliedVsync() {
        VsyncMode override = this.vsyncOverride;

        return override != null ? override : this.getVsync();
    }

    /**
     * Returns the most frames per second the client's main loop draws in a frame context by the saved settings.
     *
     * @param context the frame context
     * @return the frames per second, {@code 0} for no limit beyond the vertical sync
     */
    public int getFrameLimit(@NotNull FrameContext context) {
        return this.settings.get(context.getFrameLimitKey());
    }

    /**
     * Sets the most frames per second the client's main loop draws in a frame context by the saved settings.
     *
     * @param context    the frame context
     * @param frameLimit the frames per second, {@code 0} for no limit beyond the vertical sync
     * @throws IllegalArgumentException if the limit is outside the range of its engine setting
     */
    public void setFrameLimit(@NotNull FrameContext context, int frameLimit) {
        this.settings.set(context.getFrameLimitKey(), frameLimit);
    }

    /**
     * @return the frame context of the current scene, whose frame limit is in effect
     */
    public @NotNull FrameContext getFrameContext() {
        return this.frameContext;
    }

    /**
     * Sets the frame context whose frame limit is in effect; the client sets it each frame from its current scene.
     *
     * @param frameContext the frame context
     */
    public void setFrameContext(@NotNull FrameContext frameContext) {
        this.frameContext = frameContext;
    }

    /**
     * @return the frame limit set in place of the saved ones, or {@code null} without an override
     */
    public @Nullable Integer findFrameLimitOverride() {
        return this.frameLimitOverride;
    }

    /**
     * Sets a frame limit in place of the saved ones, or lifts it; the main loop keeps to it from the next frame. The saved settings do not
     * change.
     *
     * @param frameLimit the frames per second, {@code 0} for no limit beyond the vertical sync, or {@code null} to return to the saved limits
     * @throws IllegalArgumentException if the limit is negative
     */
    public void setFrameLimitOverride(@Nullable Integer frameLimit) {
        if (frameLimit != null && frameLimit < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid frame limit override: {0}", frameLimit);
        }

        this.frameLimitOverride = frameLimit;
    }

    /**
     * @return the frame limit in effect: the override, otherwise the saved limit of the frame context; {@code 0} for no limit beyond the vertical sync
     */
    public int getAppliedFrameLimit() {
        Integer override = this.frameLimitOverride;

        return override != null ? override : this.getFrameLimit(this.frameContext);
    }


    private void applySetting(@NotNull SettingKey<?> key) {
        if (key.equals(EngineSettings.WINDOW_MODE)) {
            this.applyDisplayMode();
        } else if ((key.equals(EngineSettings.WINDOW_WIDTH) || key.equals(EngineSettings.WINDOW_HEIGHT)) && !this.sizing) {
            this.window.setWindowedSize(this.getWindowWidth(), this.getWindowHeight());
        } else if (key.equals(EngineSettings.VSYNC)) {
            this.applyVsync();
        }
    }

    private void applyDisplayMode() {
        this.window.setDisplayMode(this.getAppliedDisplayMode(), this.getWindowWidth(), this.getWindowHeight());
    }

    private void applyVsync() {
        this.window.setVsync(this.getAppliedVsync());
    }

    /**
     * Disposes resources: stops following the settings and, for an offscreen display, closes the host it created.
     */
    @OpenToMods("The window of the game itself.")
    @Override
    public void close() {
        this.settings.removeListener(this.listener);

        ClientHost host = this.ownedHost;

        if (host != null) {
            IgnoreException.execute(
                    host::close
            );
        }
    }
}
