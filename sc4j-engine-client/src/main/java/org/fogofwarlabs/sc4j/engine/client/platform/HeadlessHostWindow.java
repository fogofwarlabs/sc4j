package org.fogofwarlabs.sc4j.engine.client.platform;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.permission.ClosedToMods;
import org.fogofwarlabs.sc4j.engine.client.cursor.CursorSurface;
import org.fogofwarlabs.sc4j.engine.client.cursor.HeadlessCursorSurface;
import org.fogofwarlabs.sc4j.engine.client.host.*;
import org.fogofwarlabs.sc4j.engine.client.input.DoublePressDetector;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.InputListener;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageGraphicsDevice;
import org.fogofwarlabs.sc4j.manifest.settings.DisplayMode;
import org.fogofwarlabs.sc4j.manifest.settings.VsyncMode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.LongSupplier;

/**
 * Holds a window without a screen. It keeps the size of its settings (window coordinates are framebuffer pixels), draws into the picture of
 * an {@link ImageGraphicsDevice}, is always focused and receives its input from the caller ({@link #post}, {@link #dropFiles}).
 * Display modes, vertical sync, pointer modes, clips and yielding are recorded and change nothing.
 */
public final class HeadlessHostWindow implements HostWindow {
    private static final long NANOS_PER_MILLI = 1_000_000L;

    /**
     * Serves the input of a headless window, whose window coordinates are framebuffer pixels.
     */
    private static final class HeadlessWindowInput implements WindowInput {
        private final @NotNull DoublePressDetector doublePresses;

        private HeadlessWindowInput(@NotNull DoublePressDetector doublePresses) {
            this.doublePresses = doublePresses;
        }

        /**
         * @return the double-press detector of the button presses
         */
        @Override
        public @NotNull DoublePressDetector getDoublePresses() {
            return this.doublePresses;
        }

        /**
         * Sets the surface size the pointer positions convert with.
         * <p>
         * A headless window converts nothing.
         *
         * @param windowWidth       the window width in window coordinates
         * @param windowHeight      the window height in window coordinates
         * @param framebufferWidth  the framebuffer width in pixels
         * @param framebufferHeight the framebuffer height in pixels
         */
        @Override
        public void setSurfaceSize(int windowWidth, int windowHeight, int framebufferWidth, int framebufferHeight) {
        }


        /**
         * Reads the window's current window and framebuffer sizes as the surface size.
         * <p>
         * A headless window converts nothing.
         */
        @Override
        public void refreshSurfaceSize() {
        }

        /**
         * Converts a window column to a framebuffer column.
         *
         * @param windowX the column in window coordinates
         * @return the same column: window coordinates are framebuffer pixels
         */
        @Override
        public float toFramebufferX(double windowX) {
            return (float) windowX;
        }

        /**
         * Converts a window row to a framebuffer row.
         *
         * @param windowY the row in window coordinates
         * @return the same row: window coordinates are framebuffer pixels
         */
        @Override
        public float toFramebufferY(double windowY) {
            return (float) windowY;
        }
    }

    private final @NotNull WindowSettings settings;
    private final @NotNull ImageGraphicsDevice device;

    private @Nullable DisplayMode displayMode;
    private int windowedWidth;
    private int windowedHeight;
    private @Nullable VsyncMode vsync;

    private boolean closeRequested;
    private boolean shown;
    private int presentedFrameCount;

    private double pointerX;
    private double pointerY;
    private @NotNull PointerMode pointerMode;
    private @Nullable PointerClip pointerClip;
    private boolean yielding;

    private @Nullable String clipboardText;

    private @Nullable FileDropListener fileDropListener;
    private final @NotNull List<InputListener> listeners;

    private @Nullable HeadlessTextInputMethod textInputMethod;

    /**
     * Creates a {@link HeadlessHostWindow} instance of the settings' size.
     *
     * @param settings the window settings
     */
    HeadlessHostWindow(@NotNull WindowSettings settings) {
        this.settings = settings;
        this.device   = new ImageGraphicsDevice(settings.getWidth(), settings.getHeight());

        this.displayMode    = null;
        this.windowedWidth  = settings.getWidth();
        this.windowedHeight = settings.getHeight();
        this.vsync          = null;

        this.closeRequested      = false;
        this.shown               = false;
        this.presentedFrameCount = 0;

        this.pointerX    = 0;
        this.pointerY    = 0;
        this.pointerMode = PointerMode.NORMAL;
        this.pointerClip = null;
        this.yielding    = false;

        this.clipboardText = null;

        this.fileDropListener = null;
        this.listeners        = new ArrayList<>();

        this.textInputMethod = null;
    }

    /**
     * @return the settings the window was created with
     */
    @Override
    public @NotNull WindowSettings getSettings() {
        return this.settings;
    }

    /**
     * Returns the window's graphics device: a software device over a picture of the window's size.
     *
     * @return the device; one instance per window
     */
    @Override
    public @NotNull ImageGraphicsDevice getGraphicsDevice() {
        return this.device;
    }

    /**
     * @return the display mode last applied with {@link #setDisplayMode}, or {@code null} before the first
     */
    @Override
    public @Nullable DisplayMode findDisplayMode() {
        return this.displayMode;
    }

    /**
     * Records a display mode; the window keeps its size. A window that stays hidden ({@link WindowSettings#isHidden}) takes every mode as windowed
     * mode.
     *
     * @param mode          the display mode
     * @param defaultWidth  the windowed width when no bounds were remembered, in the units of the window's size
     * @param defaultHeight the windowed height when no bounds were remembered, in the units of the window's size
     */
    @Override
    public void setDisplayMode(@NotNull DisplayMode mode, int defaultWidth, int defaultHeight) {
        this.displayMode = this.settings.isHidden() ? DisplayMode.WINDOWED : mode;
    }

    /**
     * @return the width in windowed mode last set, the settings' width before the first
     */
    public int getWindowedWidth() {
        return this.windowedWidth;
    }

    /**
     * @return the height in windowed mode last set, the settings' height before the first
     */
    public int getWindowedHeight() {
        return this.windowedHeight;
    }

    /**
     * Records the size of the window in windowed mode; the framebuffer keeps the settings' size.
     *
     * @param width  the width of the content area
     * @param height the height of the content area
     * @throws IllegalArgumentException if a size is not positive
     */
    @Override
    public void setWindowedSize(int width, int height) {
        if (width <= 0 || height <= 0) {
            throw Exceptions.newIllegalArgumentException("Invalid window size {0}x{1}", width, height);
        }

        this.windowedWidth  = width;
        this.windowedHeight = height;
    }

    /**
     * @return the vertical sync mode last set, or {@code null} before the first
     */
    public @Nullable VsyncMode findVsync() {
        return this.vsync;
    }

    /**
     * Records how presented frames wait for the display; nothing waits.
     *
     * @param mode the vertical sync mode
     */
    @Override
    public void setVsync(@NotNull VsyncMode mode) {
        this.vsync = mode;
    }

    /**
     * @return the width of the window's content area in window coordinates
     */
    @Override
    public int getWidth() {
        return this.settings.getWidth();
    }

    /**
     * @return the height of the window's content area in window coordinates
     */
    @Override
    public int getHeight() {
        return this.settings.getHeight();
    }

    /**
     * @return the width of the window's framebuffer in pixels
     */
    @Override
    public int getFramebufferWidth() {
        return this.settings.getWidth();
    }

    /**
     * @return the height of the window's framebuffer in pixels
     */
    @Override
    public int getFramebufferHeight() {
        return this.settings.getHeight();
    }

    /**
     * Returns the operating system's display scale of the monitor the window is on.
     *
     * @return {@code 1}: a headless window has no monitor
     */
    @Override
    public float getContentScale() {
        return 1;
    }

    /**
     * @return {@code true} if the window was asked to close ({@link #requestClose}), {@code false} otherwise
     */
    @Override
    public boolean isCloseRequested() {
        return this.closeRequested;
    }

    /**
     * @return {@code true}: a headless window always has the input focus
     */
    @Override
    public boolean isFocused() {
        return true;
    }

    /**
     * @return {@code false}: a headless window is never minimized
     */
    @Override
    public boolean isMinimized() {
        return false;
    }

    /**
     * @return {@code true} if the pointer position is inside the window, {@code false} otherwise
     */
    @Override
    public boolean isPointerInside() {
        return this.pointerX >= 0 && this.pointerY >= 0 && this.pointerX < this.getWidth() && this.pointerY < this.getHeight();
    }

    /**
     * Returns whether a key is down in the window.
     *
     * @param key the key
     * @return {@code false}: posted events do not hold keys down
     */
    @Override
    public boolean isKeyDown(@NotNull Key key) {
        return false;
    }

    /**
     * @return the pointer column in window coordinates, from the left edge of the content area
     */
    @Override
    public double getPointerX() {
        return this.pointerX;
    }

    /**
     * @return the pointer row in window coordinates, from the top edge of the content area
     */
    @Override
    public double getPointerY() {
        return this.pointerY;
    }

    /**
     * @return the text of the window's own clipboard, or {@code null} if it holds no text
     */
    @Override
    public @Nullable String findClipboardText() {
        return this.clipboardText;
    }

    /**
     * Sets the text of the window's own clipboard; the system clipboard is not touched.
     *
     * @param text the text
     */
    @Override
    public void setClipboardText(@NotNull String text) {
        this.clipboardText = text;
    }

    /**
     * @return the pointer mode last set
     */
    public @NotNull PointerMode getPointerMode() {
        return this.pointerMode;
    }

    /**
     * Records how the pointer behaves over the window.
     *
     * @param mode the pointer mode
     */
    @Override
    public void setPointerMode(@NotNull PointerMode mode) {
        this.pointerMode = mode;
    }

    /**
     * @return the pointer clip last set, applied or not, or {@code null} for none
     */
    @Override
    public @Nullable PointerClip findPointerClip() {
        return this.pointerClip;
    }

    /**
     * Records the rectangle the pointer stays in; a headless window is always focused, so a set clip holds the posted pointer events
     * ({@link #post}) in every pointer mode.
     *
     * @param clip the rectangle in framebuffer pixels, or {@code null} for none
     */
    @Override
    public void setPointerClip(@Nullable PointerClip clip) {
        this.pointerClip = clip;
    }

    /**
     * @return {@code true} if the window yields to a window of the launcher ({@link #setYielding}), {@code false} otherwise
     */
    public boolean isYielding() {
        return this.yielding;
    }

    /**
     * Records whether the window lets a window of the launcher come in front of it; a headless window has no place on a screen.
     *
     * @param yielding {@code true} to yield, {@code false} to end it
     */
    @Override
    public void setYielding(boolean yielding) {
        this.yielding = yielding;
    }

    /**
     * Moves the pointer to a point of the content area.
     *
     * @param x the column in window coordinates
     * @param y the row in window coordinates
     */
    @Override
    public void setPointerPosition(double x, double y) {
        this.pointerX = x;
        this.pointerY = y;
    }

    /**
     * Sets the receiver of the files dropped onto the window ({@link #dropFiles}).
     *
     * @param listener the receiver, or {@code null} to ignore drops
     */
    @Override
    public void setFileDropListener(@Nullable FileDropListener listener) {
        this.fileDropListener = listener;
    }

    /**
     * @return the number of frames presented so far
     */
    public int getPresentedFrameCount() {
        return this.presentedFrameCount;
    }

    /**
     * @return {@code true} if the window was shown, {@code false} otherwise
     */
    public boolean isShown() {
        return this.shown;
    }


    /**
     * Delivers an input event to the receivers of the window's inputs ({@link #createInput}); a pointer event moves the pointer first. A pointer
     * event outside the pointer clip ({@link #setPointerClip}) is delivered at the nearest point inside it.
     *
     * @param event the event
     */
    public void post(@NotNull InputEvent event) {
        InputEvent delivered = event;

        if (event.isPointerEvent()) {
            delivered = this.confinePointer(event);
            this.setPointerPosition(delivered.getX(), delivered.getY());
        }

        for (InputListener listener : List.copyOf(this.listeners)) {
            listener.onInput(delivered);
        }
    }

    /**
     * Moves a pointer event into the pointer clip, as a window keeps the pointer inside its applied clip.
     *
     * @param event the pointer event
     * @return the event, or a copy at the nearest point inside the clip if it lies outside
     */
    private @NotNull InputEvent confinePointer(@NotNull InputEvent event) {
        PointerClip clip = this.pointerClip;
        // A headless window is always focused and never minimized, so a set clip holds.
        int[] bounds = clip != null
                       ? clip.toWindowBounds(this.getWidth(), this.getHeight(), this.getFramebufferWidth(), this.getFramebufferHeight())
                       : null;

        if (bounds == null) {
            return event;
        }

        float x = Math.clamp(event.getX(), bounds[PointerClip.LEFT_INDEX], bounds[PointerClip.RIGHT_INDEX] - 1);
        float y = Math.clamp(event.getY(), bounds[PointerClip.TOP_INDEX], bounds[PointerClip.BOTTOM_INDEX] - 1);

        return x == event.getX() && y == event.getY() ? event : event.createAt(x, y);
    }

    /**
     * Delivers dropped files to the drop receiver, if one is set.
     *
     * @param files the dropped files
     */
    @ClosedToMods("Dropped files may be read; only the user drops them.")
    public void dropFiles(@NotNull List<Path> files) {
        FileDropListener listener = this.fileDropListener;

        if (listener != null) {
            listener.onFilesDropped(files);
        }
    }

    /**
     * Asks the window to close, as its close button does; the host's frame loop ends before its next frame unless the application keeps the
     * window open ({@link HostApplication#handleCloseRequest}).
     */
    @Override
    public void requestClose() {
        this.closeRequested = true;
    }

    /**
     * Takes the request to close the window back; a headless window is never minimized.
     */
    @Override
    public void cancelCloseRequest() {
        this.closeRequested = false;
    }

    /**
     * Centers the window, frame included, in the primary monitor's work area.
     * <p>
     * A headless window has no monitor; nothing changes.
     */
    @Override
    public void center() {
    }

    /**
     * Shows the window, unless it stays hidden ({@link WindowSettings#isHidden}).
     * <p>
     * Marks the window shown.
     */
    @Override
    public void show() {
        this.shown = !this.settings.isHidden();
    }

    /**
     * Presents the frame drawn into the window's target ({@link ImageGraphicsDevice#getWindowTarget}).
     * <p>
     * Counts the presented frame.
     */
    @Override
    public void present() {
        this.presentedFrameCount++;
    }

    /**
     * Creates a {@link WindowInput} instance with a {@link DoublePressDetector} of the default interval and the system's monotonic clock, whose
     * events the window delivers from {@link #post}.
     *
     * @param listener the receiver of the events
     * @return the created {@link WindowInput} instance
     */
    @Override
    public @NotNull WindowInput createInput(@NotNull InputListener listener) {
        return this.createInput(listener, new DoublePressDetector(), () -> System.nanoTime() / NANOS_PER_MILLI);
    }

    /**
     * Creates a {@link WindowInput} instance whose events the window delivers from {@link #post}.
     *
     * @param listener      the receiver of the events
     * @param doublePresses the detector that pairs button presses
     * @param clock         the clock of the button presses, in milliseconds
     * @return the created {@link WindowInput} instance
     */
    @Override
    public @NotNull WindowInput createInput(@NotNull InputListener listener, @NotNull DoublePressDetector doublePresses, @NotNull LongSupplier clock) {
        this.listeners.add(listener);

        return new HeadlessWindowInput(doublePresses);
    }

    /**
     * Returns the window's input method, a {@link HeadlessTextInputMethod} created on the first call.
     *
     * @return the input method; one instance per window
     */
    @Override
    public @NotNull HeadlessTextInputMethod getTextInputMethod() {
        HeadlessTextInputMethod method = this.textInputMethod;

        if (method == null) {
            method               = new HeadlessTextInputMethod();
            this.textInputMethod = method;
        }

        return method;
    }

    /**
     * Creates a {@link HeadlessCursorSurface} instance that records the shown pictures.
     *
     * @return the created {@link CursorSurface} instance, closed by the caller
     */
    @Override
    public @NotNull CursorSurface createCursorSurface() {
        return new HeadlessCursorSurface();
    }


    /**
     * Disposes resources.
     * <p>
     * Drops the input receivers; closing again does nothing.
     */
    @Override
    public void close() {
        this.listeners.clear();
    }
}
