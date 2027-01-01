package org.fogofwarlabs.sc4j.engine.client.host;

import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.fogofwarlabs.sc4j.engine.client.cursor.CursorSurface;
import org.fogofwarlabs.sc4j.engine.client.input.DoublePressDetector;
import org.fogofwarlabs.sc4j.engine.client.input.InputListener;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice;
import org.fogofwarlabs.sc4j.manifest.settings.DisplayMode;
import org.fogofwarlabs.sc4j.manifest.settings.VsyncMode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.LongSupplier;

/**
 * Holds one window of a {@link ClientHost} with its {@link GraphicsDevice}, input, pointer and window services.
 * A window is created hidden ({@link ClientHost#createWindow}); {@link #show} shows it.
 */
@OpenToMods("The window of the game itself.")
public interface HostWindow extends AutoCloseable {
    /**
     * @return the settings the window was created with
     */
    @NotNull WindowSettings getSettings();

    /**
     * Returns the window's graphics device, readied for the calling thread on the first call; the thread that owns the window draws through it.
     *
     * @return the device; one instance per window
     * @throws IllegalStateException if the device cannot be readied
     */
    @NotNull GraphicsDevice getGraphicsDevice();

    /**
     * @return the display mode last applied with {@link #setDisplayMode}, or {@code null} before the first
     */
    @Nullable DisplayMode findDisplayMode();

    /**
     * Applies a display mode when it differs from the applied one. Leaving windowed mode remembers the window bounds;
     * returning to it restores them, or the given size centered on the primary monitor when none were remembered. Without a
     * primary monitor video mode a fullscreen or borderless request is recorded but changes nothing. A window that stays hidden
     * ({@link WindowSettings#isHidden}) takes every mode as windowed mode.
     *
     * @param mode          the display mode
     * @param defaultWidth  the windowed width when no bounds were remembered, in the units of the window's size
     * @param defaultHeight the windowed height when no bounds were remembered, in the units of the window's size
     */
    void setDisplayMode(@NotNull DisplayMode mode, int defaultWidth, int defaultHeight);

    /**
     * Sets the size of the window in windowed mode, in the units of the window's size ({@link WindowSettings#isScaledToMonitor}).
     * A fullscreen or borderless window takes it when it returns to windowed mode.
     *
     * @param width  the width of the content area
     * @param height the height of the content area
     * @throws IllegalArgumentException if a size is not positive
     */
    void setWindowedSize(int width, int height);

    /**
     * Sets how presented frames wait for the display when it differs from the applied mode. An adaptive request falls back to {@link VsyncMode#ON}
     * when the platform cannot tear late frames.
     *
     * @param mode the vertical sync mode
     */
    void setVsync(@NotNull VsyncMode mode);

    /**
     * @return the width of the window's content area in window coordinates
     */
    int getWidth();

    /**
     * @return the height of the window's content area in window coordinates
     */
    int getHeight();

    /**
     * @return the width of the window's framebuffer in pixels
     */
    int getFramebufferWidth();

    /**
     * @return the height of the window's framebuffer in pixels
     */
    int getFramebufferHeight();

    /**
     * Returns the operating system's display scale of the monitor the window is on.
     *
     * @return the content scale across, {@code 1} when the platform reports none
     */
    float getContentScale();

    /**
     * @return {@code true} if the window was asked to close (by the user or {@link #requestClose}), {@code false} otherwise
     */
    boolean isCloseRequested();

    /**
     * @return {@code true} if the window has the input focus, {@code false} otherwise
     */
    boolean isFocused();

    /**
     * @return {@code true} if the window is minimized, {@code false} otherwise
     */
    boolean isMinimized();

    /**
     * @return {@code true} if the pointer is over the window's content area, {@code false} otherwise
     */
    boolean isPointerInside();

    /**
     * Returns whether a key is down in the window, as the window's last key events left it.
     *
     * @param key the key
     * @return {@code true} if the key is down, {@code false} otherwise; {@link Key#UNKNOWN} is never down
     */
    boolean isKeyDown(@NotNull Key key);

    /**
     * @return the pointer column in window coordinates, from the left edge of the content area
     */
    double getPointerX();

    /**
     * @return the pointer row in window coordinates, from the top edge of the content area
     */
    double getPointerY();

    /**
     * @return the text of the system clipboard, or {@code null} if it holds no text
     */
    @Nullable String findClipboardText();

    /**
     * Sets the text of the system clipboard.
     *
     * @param text the text
     */
    void setClipboardText(@NotNull String text);

    /**
     * Sets how the platform pointer behaves over the window.
     *
     * @param mode the pointer mode
     */
    void setPointerMode(@NotNull PointerMode mode);

    /**
     * @return the pointer clip last set, applied or not, or {@code null} for none
     */
    @Nullable PointerClip findPointerClip();

    /**
     * Sets the rectangle of the content area the pointer stays in.
     * <p>
     * The clip holds in every pointer mode while the window is focused and not minimized ({@link PointerClip#isApplied}); otherwise it is
     * released. A window that gains the focus while the pointer is outside its content area may apply the clip once the pointer is in the
     * content area. It is kept in framebuffer pixels and follows the content area's position and size.
     *
     * @param clip the rectangle in framebuffer pixels, or {@code null} for none: a {@link PointerMode#CAPTURED} pointer stays in the whole content area
     */
    void setPointerClip(@Nullable PointerClip clip);

    /**
     * Sets whether the window lets a window of the launcher come in front of it. A yielding window stays visible without the focus, also in
     * full screen, leaves the pointer to the user and lets the launcher take the focus.
     *
     * @param yielding {@code true} to yield, {@code false} to end it
     */
    void setYielding(boolean yielding);

    /**
     * Moves the pointer to a point of the content area; nothing moves while the window is not focused or where the platform does not allow it.
     *
     * @param x the column in window coordinates
     * @param y the row in window coordinates
     */
    void setPointerPosition(double x, double y);

    /**
     * Sets the receiver of the files dropped onto the window.
     *
     * @param listener the receiver, or {@code null} to ignore drops
     */
    void setFileDropListener(@Nullable FileDropListener listener);


    /**
     * Asks the window to close, as its close button does; the host's frame loop ends before its next frame unless the application keeps the
     * window open ({@link HostApplication#handleCloseRequest}).
     */
    void requestClose();

    /**
     * Takes the request to close the window back, and restores the window if it is minimized.
     */
    void cancelCloseRequest();

    /**
     * Centers the window, frame included, in the primary monitor's work area, first shrinking a window larger than the work area.
     * Without a primary monitor nothing changes; where the platform places windows itself, the window is only shrunk.
     */
    void center();

    /**
     * Shows the window, unless it stays hidden ({@link WindowSettings#isHidden}).
     */
    void show();

    /**
     * Presents the frame drawn into the window's target ({@link GraphicsDevice#getWindowTarget}).
     */
    void present();

    /**
     * Creates a {@link WindowInput} instance with a {@link DoublePressDetector} of the default interval and the system's monotonic clock,
     * reads the window's surface size and installs the window's input callbacks.
     *
     * @param listener the receiver of the events
     * @return the created {@link WindowInput} instance; its callbacks stay installed until the window closes
     */
    @NotNull WindowInput createInput(@NotNull InputListener listener);

    /**
     * Creates a {@link WindowInput} instance and installs the window's input callbacks; the surface size starts empty (a window width and
     * height of {@code 0} convert as {@code 1}) until it is set.
     *
     * @param listener      the receiver of the events
     * @param doublePresses the detector that pairs button presses
     * @param clock         the clock of the button presses, in milliseconds
     * @return the created {@link WindowInput} instance; its callbacks stay installed until the window closes
     */
    @NotNull WindowInput createInput(@NotNull InputListener listener, @NotNull DoublePressDetector doublePresses, @NotNull LongSupplier clock);

    /**
     * Returns the window's input method, created on the first call: the platform's where it has one, a {@link NoTextInputMethod} elsewhere or when
     * the platform's cannot be bound. It is used on the thread that owns the window.
     *
     * @return the input method; one instance per window
     */
    @NotNull TextInputMethod getTextInputMethod();

    /**
     * Creates a {@link CursorSurface} instance that shows pictures as the window's pointer; the window keeps the platform's own arrow until a
     * picture is shown. It is used on the thread that owns the window.
     *
     * @return the created {@link CursorSurface} instance, closed by the caller
     */
    @NotNull CursorSurface createCursorSurface();


    /**
     * Disposes resources.
     * <p>
     * Releases the window's graphics device and extras, frees its callbacks and destroys the window; closing again does nothing.
     */
    @Override
    void close();
}
