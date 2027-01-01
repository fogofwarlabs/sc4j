package org.fogofwarlabs.sc4j.engine.client.lwjgl.glfw;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.system.OperatingSystemUtils;
import org.fogofwarlabs.sc4j.engine.client.cursor.CursorSurface;
import org.fogofwarlabs.sc4j.engine.client.host.*;
import org.fogofwarlabs.sc4j.engine.client.input.DoublePressDetector;
import org.fogofwarlabs.sc4j.engine.client.input.InputListener;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.gl.GlGraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.windows.WindowsCursorClip;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.windows.WindowsForeground;
import org.fogofwarlabs.sc4j.manifest.settings.DisplayMode;
import org.fogofwarlabs.sc4j.manifest.settings.VsyncMode;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.Callbacks;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWDropCallback;
import org.lwjgl.glfw.GLFWVidMode;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL32C;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.nio.DoubleBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.LongSupplier;

/**
 * Holds one GLFW window of a {@link GlfwClientHost} with its OpenGL context and {@link GlGraphicsDevice}. A window is created hidden
 * ({@link ClientHost#createWindow}); {@link #show} shows it.
 * <p>
 * A buffer swap waits until the commands before the previous swap completed, so at most one presented frame is queued ahead of the display.
 * On Wayland the window is never placed, the pointer is never moved and gamma ramps are not applied.
 */
@ApiStatus.Internal
public final class GlfwHostWindow implements HostWindow {
    /**
     * The extensions that allow adaptive vertical sync.
     */
    private static final @NotNull String WGL_SWAP_CONTROL_TEAR = "WGL_EXT_swap_control_tear";
    private static final @NotNull String GLX_SWAP_CONTROL_TEAR = "GLX_EXT_swap_control_tear";
    /**
     * The swap intervals of the vertical sync modes.
     */
    private static final int SWAP_INTERVAL_OFF = 0;
    private static final int SWAP_INTERVAL_ON = 1;
    private static final int SWAP_INTERVAL_ADAPTIVE = -1;

    /**
     * The divisor that centers a length in a larger one.
     */
    private static final int CENTER_DIVISOR = 2;

    private static final @NotNull GlfwKeyCodes KEY_CODES = GlfwKeyCodes.getInstance();

    private static final @NotNull Logger LOGGER = Logger.of(GlfwHostWindow.class);

    /**
     * The longest wait for the previous frame's commands at a buffer swap.
     */
    private static final long FRAME_FENCE_TIMEOUT_NANOS = 1_000_000_000L;

    private final @NotNull GlfwClientHost host;

    private final long handle;

    private final @NotNull WindowSettings settings;
    /**
     * Whether the platform lets a program read and set window positions and move the pointer.
     */
    private final boolean positionSupported;
    /**
     * Whether the platform lets a program read and set the gamma ramps of monitors.
     */
    private final boolean gammaRampSupported;

    private @Nullable DisplayMode displayMode;

    private int windowedLeft;
    private int windowedTop;
    private int windowedWidth;
    private int windowedHeight;

    private @Nullable GlGraphicsDevice device;

    private @Nullable Integer swapInterval;
    /**
     * The fence after the previous buffer swap, or {@link MemoryUtil#NULL}.
     */
    private long frameFence;

    private @Nullable GlfwGammaControl gammaControl;

    private @Nullable FileDropListener dropListener;
    private boolean dropCallbackInstalled;

    private @Nullable TextInputMethod textInputMethod;

    private @NotNull PointerMode pointerMode;
    private boolean yielding;
    private @Nullable PointerClip pointerClip;
    /**
     * The applied clip in window coordinates ({@link PointerClip#toWindowBounds}), or {@code null} while no clip applies.
     */
    private int @Nullable [] pointerClipBounds;

    private @Nullable WindowsCursorClip cursorClip;
    private boolean cursorClipBound;
    private boolean cursorClipApplied;
    /**
     * Whether the system cursor clip waits for a pointer position in the content area ({@link #confinePointer}).
     */
    private boolean cursorClipPending;

    /**
     * The focus the window last reported to the host.
     */
    private boolean focused;
    private boolean closed;

    /**
     * Creates a {@link GlfwHostWindow} instance over a created window.
     *
     * @param host     the host that created it
     * @param handle   the window handle
     * @param settings the settings the window was created with
     */
    GlfwHostWindow(@NotNull GlfwClientHost host, long handle, @NotNull WindowSettings settings) {
        boolean wayland = GLFW.glfwGetPlatform() == GLFW.GLFW_PLATFORM_WAYLAND;

        this.host = host;

        this.handle = handle;

        this.settings           = settings;
        this.positionSupported  = !wayland;
        this.gammaRampSupported = !wayland;

        this.displayMode = null;

        this.windowedLeft   = 0;
        this.windowedTop    = 0;
        this.windowedWidth  = 0;
        this.windowedHeight = 0;

        this.device = null;

        this.swapInterval = null;
        this.frameFence   = MemoryUtil.NULL;

        this.gammaControl = null;

        this.dropListener          = null;
        this.dropCallbackInstalled = false;

        this.textInputMethod = null;

        this.pointerMode       = PointerMode.NORMAL;
        this.yielding          = false;
        this.pointerClip       = null;
        this.pointerClipBounds = null;

        this.cursorClip        = null;
        this.cursorClipBound   = false;
        this.cursorClipApplied = false;
        this.cursorClipPending = false;

        this.focused = false;
        this.closed  = false;

        GLFW.glfwSetWindowFocusCallback(handle, (targetWindow, focused) -> this.onFocusChanged(focused));
    }

    /**
     * @return the GLFW handle of the window
     */
    public long getHandle() {
        return this.handle;
    }

    /**
     * @return the settings the window was created with
     */
    @Override
    public @NotNull WindowSettings getSettings() {
        return this.settings;
    }

    /**
     * Returns the window's graphics device, readied for the calling thread on the first call; the thread that owns the window draws through it.
     * <p>
     * Readying makes the window's OpenGL context current and creates its function table.
     *
     * @return the device; one instance per window
     * @throws IllegalStateException if the device cannot be readied
     */
    @Override
    public @NotNull GlGraphicsDevice getGraphicsDevice() {
        GlGraphicsDevice current = this.device;

        if (current == null) {
            GLFW.glfwMakeContextCurrent(this.handle);
            GL.createCapabilities();
            current     = new GlGraphicsDevice(this::getFramebufferWidth, this::getFramebufferHeight, () -> this.host.createSharedContext(this));
            this.device = current;
        }

        return current;
    }

    /**
     * @return the display mode last applied with {@link #setDisplayMode}, or {@code null} before the first
     */
    @Override
    public @Nullable DisplayMode findDisplayMode() {
        return this.displayMode;
    }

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
    @Override
    public void setDisplayMode(@NotNull DisplayMode mode, int defaultWidth, int defaultHeight) {
        DisplayMode applied = this.settings.isHidden() ? DisplayMode.WINDOWED : mode;

        if (applied == this.displayMode) {
            return;
        }

        this.changeDisplayMode(applied, defaultWidth, defaultHeight);
        // The pointer clip follows the content area.
        this.applyPointerClip();
    }

    /**
     * Sets the size of the window in windowed mode, in the units of the window's size ({@link WindowSettings#isScaledToMonitor}).
     * A fullscreen or borderless window takes it when it returns to windowed mode.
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

        float scale = this.settings.isScaledToMonitor() ? this.getContentScale() : 1;
        int scaledWidth = Math.round(width * scale);
        int scaledHeight = Math.round(height * scale);

        if (this.displayMode == null || this.displayMode == DisplayMode.WINDOWED) {
            GLFW.glfwSetWindowSize(this.handle, scaledWidth, scaledHeight);
            this.applyPointerClip();
        } else {
            this.windowedWidth  = scaledWidth;
            this.windowedHeight = scaledHeight;
        }
    }

    private void changeDisplayMode(@NotNull DisplayMode mode, int defaultWidth, int defaultHeight) {
        boolean wasWindowed = this.displayMode == null || this.displayMode == DisplayMode.WINDOWED;

        this.displayMode = mode;

        if (mode == DisplayMode.WINDOWED) {
            if (!wasWindowed) {
                // The default size of a window scaled to its monitor is in the monitor's scaled units.
                float scale = this.settings.isScaledToMonitor() ? this.getContentScale() : 1;
                int width = this.windowedWidth > 0 ? this.windowedWidth : Math.round(defaultWidth * scale);
                int height = this.windowedHeight > 0 ? this.windowedHeight : Math.round(defaultHeight * scale);

                GLFW.glfwSetWindowAttrib(this.handle, GLFW.GLFW_DECORATED, GLFW.GLFW_TRUE);
                GLFW.glfwSetWindowMonitor(this.handle, MemoryUtil.NULL, this.windowedLeft, this.windowedTop, width, height, GLFW.GLFW_DONT_CARE);

                if (this.windowedWidth <= 0) {
                    this.center();
                }
            }

            return;
        }

        if (wasWindowed) {
            int[] x = new int[1];
            int[] y = new int[1];
            int[] width = new int[1];
            int[] height = new int[1];

            if (this.positionSupported) {
                GLFW.glfwGetWindowPos(this.handle, x, y);
            }

            GLFW.glfwGetWindowSize(this.handle, width, height);

            this.windowedLeft   = x[0];
            this.windowedTop    = y[0];
            this.windowedWidth  = width[0];
            this.windowedHeight = height[0];
        }

        long primary = GLFW.glfwGetPrimaryMonitor();
        GLFWVidMode video = primary == MemoryUtil.NULL ? null : GLFW.glfwGetVideoMode(primary);

        if (video == null) {
            return;
        }

        if (mode == DisplayMode.FULLSCREEN) {
            GLFW.glfwSetWindowMonitor(this.handle, primary, 0, 0, video.width(), video.height(), video.refreshRate());

            return;
        }

        int[] monitorX = new int[1];
        int[] monitorY = new int[1];

        GLFW.glfwGetMonitorPos(primary, monitorX, monitorY);
        GLFW.glfwSetWindowAttrib(this.handle, GLFW.GLFW_DECORATED, GLFW.GLFW_FALSE);
        GLFW.glfwSetWindowMonitor(this.handle, MemoryUtil.NULL, monitorX[0], monitorY[0], video.width(), video.height(), GLFW.GLFW_DONT_CARE);
    }

    /**
     * Sets how presented frames wait for the display when it differs from the applied mode. An adaptive request falls back to {@link VsyncMode#ON}
     * when the platform cannot tear late frames.
     * <p>
     * The mode is set as the swap interval of the window's context, which the call makes current on the calling thread first.
     *
     * @param mode the vertical sync mode
     */
    @Override
    public void setVsync(@NotNull VsyncMode mode) {
        int applied = switch (mode) {
            case OFF -> SWAP_INTERVAL_OFF;
            case ON -> SWAP_INTERVAL_ON;
            case ADAPTIVE -> SWAP_INTERVAL_ADAPTIVE;
        };

        this.getGraphicsDevice();

        // The swap interval and the extension query act on the context current on the calling thread.
        if (GLFW.glfwGetCurrentContext() != this.handle) {
            GLFW.glfwMakeContextCurrent(this.handle);
        }

        if (applied < 0 && !GLFW.glfwExtensionSupported(WGL_SWAP_CONTROL_TEAR) && !GLFW.glfwExtensionSupported(GLX_SWAP_CONTROL_TEAR)) {
            applied = SWAP_INTERVAL_ON;
        }

        if (this.swapInterval != null && this.swapInterval == applied) {
            return;
        }

        this.swapInterval = applied;
        GLFW.glfwSwapInterval(applied);
    }

    /**
     * @return the width of the window's content area in window coordinates
     */
    @Override
    public int getWidth() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer width = stack.mallocInt(1);

            GLFW.glfwGetWindowSize(this.handle, width, null);

            return width.get(0);
        }
    }

    /**
     * @return the height of the window's content area in window coordinates
     */
    @Override
    public int getHeight() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer height = stack.mallocInt(1);

            GLFW.glfwGetWindowSize(this.handle, null, height);

            return height.get(0);
        }
    }

    /**
     * @return the width of the window's framebuffer in pixels
     */
    @Override
    public int getFramebufferWidth() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer width = stack.mallocInt(1);

            GLFW.glfwGetFramebufferSize(this.handle, width, null);

            return width.get(0);
        }
    }

    /**
     * @return the height of the window's framebuffer in pixels
     */
    @Override
    public int getFramebufferHeight() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer height = stack.mallocInt(1);

            GLFW.glfwGetFramebufferSize(this.handle, null, height);

            return height.get(0);
        }
    }

    /**
     * Returns the operating system's display scale of the monitor the window is on.
     *
     * @return the content scale across, {@code 1} when the platform reports none
     */
    @Override
    public float getContentScale() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            FloatBuffer scale = stack.mallocFloat(1);

            GLFW.glfwGetWindowContentScale(this.handle, scale, null);

            float value = scale.get(0);

            return value > 0 && Float.isFinite(value) ? value : 1;
        }
    }

    /**
     * @return {@code true} if the window was asked to close (by the user or {@link #requestClose}), {@code false} otherwise
     */
    @Override
    public boolean isCloseRequested() {
        return GLFW.glfwWindowShouldClose(this.handle);
    }

    /**
     * @return {@code true} if the window has the input focus, {@code false} otherwise
     */
    @Override
    public boolean isFocused() {
        return GLFW.glfwGetWindowAttrib(this.handle, GLFW.GLFW_FOCUSED) == GLFW.GLFW_TRUE;
    }

    /**
     * @return {@code true} if the window is minimized, {@code false} otherwise
     */
    @Override
    public boolean isMinimized() {
        return GLFW.glfwGetWindowAttrib(this.handle, GLFW.GLFW_ICONIFIED) == GLFW.GLFW_TRUE;
    }

    /**
     * @return {@code true} if the pointer is over the window's content area, {@code false} otherwise
     */
    @Override
    public boolean isPointerInside() {
        return GLFW.glfwGetWindowAttrib(this.handle, GLFW.GLFW_HOVERED) == GLFW.GLFW_TRUE;
    }

    /**
     * Returns whether a key is down in the window, as the window's last key events left it.
     *
     * @param key the key
     * @return {@code true} if the key is down, {@code false} otherwise; {@link Key#UNKNOWN} is never down
     */
    @Override
    public boolean isKeyDown(@NotNull Key key) {
        return key != Key.UNKNOWN && GLFW.glfwGetKey(this.handle, KEY_CODES.getCode(key)) == GLFW.GLFW_PRESS;
    }

    /**
     * @return the pointer column in window coordinates, from the left edge of the content area
     */
    @Override
    public double getPointerX() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            DoubleBuffer x = stack.mallocDouble(1);

            GLFW.glfwGetCursorPos(this.handle, x, null);

            return x.get(0);
        }
    }

    /**
     * @return the pointer row in window coordinates, from the top edge of the content area
     */
    @Override
    public double getPointerY() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            DoubleBuffer y = stack.mallocDouble(1);

            GLFW.glfwGetCursorPos(this.handle, null, y);

            return y.get(0);
        }
    }

    /**
     * @return the text of the system clipboard, or {@code null} if it holds no text
     */
    @Override
    public @Nullable String findClipboardText() {
        return GLFW.glfwGetClipboardString(this.handle);
    }

    /**
     * Sets the text of the system clipboard.
     *
     * @param text the text
     */
    @Override
    public void setClipboardText(@NotNull String text) {
        GLFW.glfwSetClipboardString(this.handle, text);
    }

    /**
     * Sets how the platform pointer behaves over the window.
     *
     * @param mode the pointer mode
     */
    @Override
    public void setPointerMode(@NotNull PointerMode mode) {
        this.pointerMode = mode;

        this.applyPointerMode();
    }

    /**
     * Applies the pointer mode, {@link PointerMode#NORMAL} while the window yields, and the pointer clip.
     */
    private void applyPointerMode() {
        GLFW.glfwSetInputMode(this.handle, GLFW.GLFW_CURSOR, switch (this.yielding ? PointerMode.NORMAL : this.pointerMode) {
            case NORMAL -> GLFW.GLFW_CURSOR_NORMAL;
            case HIDDEN -> GLFW.GLFW_CURSOR_HIDDEN;
            case CAPTURED -> GLFW.GLFW_CURSOR_CAPTURED;
        });
        // GLFW captures the whole content area; a clip narrows it.
        this.applyPointerClip();
    }

    /**
     * @return the pointer clip last set, applied or not, or {@code null} for none
     */
    @Override
    public @Nullable PointerClip findPointerClip() {
        return this.pointerClip;
    }

    /**
     * Sets the rectangle of the content area the pointer stays in.
     * <p>
     * The clip holds in every pointer mode while the window is focused, not minimized and not yielding ({@link PointerClip#isApplied},
     * {@link #setYielding}); otherwise it is released. It is kept in framebuffer pixels and follows the content area's position and size.
     * <p>
     * On Windows the system cursor is clipped and the window's focus changes apply or release the clip; a window that gains the focus while the
     * pointer is outside its content area, such as from a click on its title bar, applies the clip once the pointer is reported in the content
     * area. Elsewhere a pointer reported outside is moved to the nearest point inside, where the platform allows it.
     *
     * @param clip the rectangle in framebuffer pixels, or {@code null} for none: a {@link PointerMode#CAPTURED} pointer stays in the whole content area
     */
    @Override
    public void setPointerClip(@Nullable PointerClip clip) {
        this.pointerClip = clip;

        if (clip != null && !this.cursorClipBound) {
            this.cursorClip      = WindowsCursorClip.create();
            this.cursorClipBound = true;
        }

        this.applyPointerClip();
    }

    /**
     * Sets whether the window lets a window of the launcher come in front of it. A yielding window stays visible without the focus, also in
     * full screen, leaves the pointer to the user and lets the launcher take the focus.
     *
     * @param yielding {@code true} to yield, {@code false} to end it
     */
    @Override
    public void setYielding(boolean yielding) {
        if (this.yielding == yielding) {
            return;
        }

        this.yielding = yielding;

        // GLFW minimizes a full screen window that loses the focus unless it is told not to.
        GLFW.glfwSetWindowAttrib(this.handle, GLFW.GLFW_AUTO_ICONIFY, yielding ? GLFW.GLFW_FALSE : GLFW.GLFW_TRUE);
        this.applyPointerMode();

        WindowsForeground foreground = yielding && this.isFocused() ? WindowsForeground.create() : null;

        if (foreground != null) {
            foreground.allowParent();
        }
    }

    /**
     * Reports a change of the window's focus to the host, applies or restores the gamma ramp and applies or releases the system cursor clip.
     *
     * @param focused whether the window has the input focus
     */
    private void onFocusChanged(boolean focused) {
        GlfwGammaControl control = this.gammaControl;

        this.focused = focused;
        this.host.onFocusChanged(focused);

        if (control != null) {
            control.applyRequested(focused);
        }

        if (this.cursorClip != null) {
            this.updateCursorClip(focused);
        }
    }

    /**
     * Applies or releases the pointer clip when the window's focus changes; a window that gains the focus while the pointer is outside its
     * content area leaves the system cursor alone until the pointer is reported in the content area ({@link #confinePointer}), so a drag of
     * its title bar or frame and a click on its caption buttons stay free.
     *
     * @param focused whether the window has the input focus
     */
    private void updateCursorClip(boolean focused) {
        if (!focused || this.isPointerInside()) {
            this.applyPointerClip(focused);

            return;
        }

        this.pointerClipBounds = this.toPointerClipBounds(true);
        this.cursorClipPending = this.pointerClipBounds != null;
    }

    /**
     * Keeps a reported pointer position inside the applied clip: the first position after the window gains the focus applies a waiting
     * system clip ({@link #updateCursorClip}), and a position outside applies the clip again and moves the pointer to the nearest point inside.
     *
     * @param x the reported column in window coordinates
     * @param y the reported row in window coordinates
     * @return {@code true} if the position was outside and the pointer moved, {@code false} otherwise
     */
    boolean confinePointer(double x, double y) {
        int[] bounds = this.pointerClipBounds;

        if (bounds == null || !this.positionSupported ||
            !PointerClip.isApplied(this.pointerClip, this.isFocused(), this.isMinimized(), this.closed)) {
            return false;
        }

        double insideX = Math.clamp(x, bounds[PointerClip.LEFT_INDEX], bounds[PointerClip.RIGHT_INDEX] - 1);
        double insideY = Math.clamp(y, bounds[PointerClip.TOP_INDEX], bounds[PointerClip.BOTTOM_INDEX] - 1);
        boolean inside = insideX == x && insideY == y;

        if (inside && !this.cursorClipPending) {
            return false;
        }

        this.applyPointerClip();

        if (inside) {
            return false;
        }

        GLFW.glfwSetCursorPos(this.handle, insideX, insideY);

        return true;
    }

    /**
     * Applies the pointer clip at the window's current focus ({@link #applyPointerClip(boolean)}).
     */
    private void applyPointerClip() {
        this.applyPointerClip(this.isFocused());
    }

    /**
     * Applies the pointer clip when it holds the pointer ({@link PointerClip#isApplied}): sets the window bounds for {@link #confinePointer} and,
     * on Windows, clips the system cursor in screen coordinates. A clip that stops holding gives a captured, focused window the whole content
     * area and releases the system cursor in the other pointer modes and while the window yields; GLFW releases a captured pointer when the
     * window loses the focus.
     *
     * @param focused whether the window has the input focus
     */
    private void applyPointerClip(boolean focused) {
        boolean minimized = this.isMinimized();
        int[] bounds = this.toPointerClipBounds(focused);

        this.pointerClipBounds = bounds;
        this.cursorClipPending = false;

        WindowsCursorClip system = this.cursorClip;

        if (system == null || bounds == null && !this.cursorClipApplied) {
            return;
        }

        int[] left = new int[1];
        int[] top = new int[1];

        // The content area's position on the virtual screen.
        GLFW.glfwGetWindowPos(this.handle, left, top);

        if (bounds != null) {
            this.cursorClipApplied = system.clip(left[0] + bounds[PointerClip.LEFT_INDEX], top[0] + bounds[PointerClip.TOP_INDEX],
                                                 left[0] + bounds[PointerClip.RIGHT_INDEX], top[0] + bounds[PointerClip.BOTTOM_INDEX]);

            return;
        }

        if (this.yielding || this.pointerMode != PointerMode.CAPTURED) {
            system.release();
        } else if (focused && !minimized && !this.closed) {
            system.clip(left[0], top[0], left[0] + this.getWidth(), top[0] + this.getHeight());
        }

        this.cursorClipApplied = false;
    }

    /**
     * Converts the pointer clip to window coordinates when it holds the pointer ({@link PointerClip#isApplied}) and the window does not yield.
     *
     * @param focused whether the window has the input focus
     * @return the clip's bounds in window coordinates ({@link PointerClip#toWindowBounds}), or {@code null} while no clip applies
     */
    private int @Nullable [] toPointerClipBounds(boolean focused) {
        PointerClip clip = this.pointerClip;

        return clip != null && !this.yielding && PointerClip.isApplied(clip, focused, this.isMinimized(), this.closed)
               ? clip.toWindowBounds(this.getWidth(), this.getHeight(), this.getFramebufferWidth(), this.getFramebufferHeight())
               : null;
    }

    /**
     * Moves the pointer to a point of the content area; nothing moves while the window is not focused or where the platform does not allow it.
     *
     * @param x the column in window coordinates
     * @param y the row in window coordinates
     */
    @Override
    public void setPointerPosition(double x, double y) {
        if (this.positionSupported) {
            GLFW.glfwSetCursorPos(this.handle, x, y);
        }
    }

    /**
     * Sets the receiver of the files dropped onto the window.
     *
     * @param listener the receiver, or {@code null} to ignore drops
     */
    @Override
    public void setFileDropListener(@Nullable FileDropListener listener) {
        this.dropListener = listener;

        if (listener != null && !this.dropCallbackInstalled) {
            GLFW.glfwSetDropCallback(this.handle, (targetWindow, count, names) -> this.onFilesDropped(count, names));
            this.dropCallbackInstalled = true;
        }
    }

    private void onFilesDropped(int count, long names) {
        FileDropListener listener = this.dropListener;

        if (listener == null || count <= 0) {
            return;
        }

        List<Path> files = new ArrayList<>(count);

        for (int index = 0; index < count; index++) {
            files.add(Path.of(GLFWDropCallback.getName(names, index)));
        }

        listener.onFilesDropped(files);
    }

    /**
     * Finds the gamma control of the window, created on the first call.
     *
     * @return the gamma control, or {@code null} on a platform that does not let a program set gamma ramps
     */
    public @Nullable GlfwGammaControl findGammaControl() {
        if (!this.gammaRampSupported) {
            return null;
        }

        GlfwGammaControl control = this.gammaControl;

        if (control == null) {
            control           = new GlfwGammaControl(this);
            this.gammaControl = control;
        }

        return control;
    }


    /**
     * Asks the window to close, as its close button does; the host's frame loop ends before its next frame unless the application keeps the
     * window open ({@link HostApplication#handleCloseRequest}).
     */
    @Override
    public void requestClose() {
        GLFW.glfwSetWindowShouldClose(this.handle, true);
    }

    /**
     * Takes the request to close the window back, and restores the window if it is minimized.
     */
    @Override
    public void cancelCloseRequest() {
        GLFW.glfwSetWindowShouldClose(this.handle, false);

        if (this.isMinimized()) {
            GLFW.glfwRestoreWindow(this.handle);
        }
    }

    /**
     * Centers the window, frame included, in the primary monitor's work area, first shrinking a window larger than the work area.
     * Without a primary monitor nothing changes; where the platform places windows itself, the window is only shrunk.
     */
    @Override
    public void center() {
        long monitor = GLFW.glfwGetPrimaryMonitor();

        if (monitor == MemoryUtil.NULL) {
            return;
        }

        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer areaX = stack.mallocInt(1);
            IntBuffer areaY = stack.mallocInt(1);
            IntBuffer areaWidth = stack.mallocInt(1);
            IntBuffer areaHeight = stack.mallocInt(1);

            GLFW.glfwGetMonitorWorkarea(monitor, areaX, areaY, areaWidth, areaHeight);

            IntBuffer width = stack.mallocInt(1);
            IntBuffer height = stack.mallocInt(1);

            GLFW.glfwGetWindowSize(this.handle, width, height);

            IntBuffer frameLeft = stack.mallocInt(1);
            IntBuffer frameTop = stack.mallocInt(1);
            IntBuffer frameRight = stack.mallocInt(1);
            IntBuffer frameBottom = stack.mallocInt(1);

            GLFW.glfwGetWindowFrameSize(this.handle, frameLeft, frameTop, frameRight, frameBottom);

            int frameWidth = frameLeft.get(0) + frameRight.get(0);
            int frameHeight = frameTop.get(0) + frameBottom.get(0);
            int fittedWidth = Math.max(1, Math.min(width.get(0), areaWidth.get(0) - frameWidth));
            int fittedHeight = Math.max(1, Math.min(height.get(0), areaHeight.get(0) - frameHeight));

            // A window scaled to a monitor of a high display scale can be larger than the monitor.
            if (fittedWidth != width.get(0) || fittedHeight != height.get(0)) {
                GLFW.glfwSetWindowSize(this.handle, fittedWidth, fittedHeight);
            }

            if (!this.positionSupported) {
                return;
            }

            int outerWidth = fittedWidth + frameWidth;
            int outerHeight = fittedHeight + frameHeight;
            int left = areaX.get(0) + Math.max(0, (areaWidth.get(0) - outerWidth) / CENTER_DIVISOR);
            int top = areaY.get(0) + Math.max(0, (areaHeight.get(0) - outerHeight) / CENTER_DIVISOR);

            GLFW.glfwSetWindowPos(this.handle, left + frameLeft.get(0), top + frameTop.get(0));
        }
    }

    /**
     * Shows the window, unless it stays hidden ({@link WindowSettings#isHidden}).
     */
    @Override
    public void show() {
        if (!this.settings.isHidden()) {
            GLFW.glfwShowWindow(this.handle);
        }
    }

    /**
     * Presents the frame drawn into the window's target ({@link GlGraphicsDevice#getWindowTarget}).
     * <p>
     * Swaps the window's buffers. While the window's context is current on the calling thread, it then waits up to one second until the
     * commands before the previous swap completed.
     */
    @Override
    public void present() {
        GLFW.glfwSwapBuffers(this.handle);

        if (GLFW.glfwGetCurrentContext() != this.handle) {
            return;
        }

        long previous = this.frameFence;

        this.frameFence = GL32C.glFenceSync(GL32C.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);

        if (previous != MemoryUtil.NULL) {
            GL32C.glClientWaitSync(previous, GL32C.GL_SYNC_FLUSH_COMMANDS_BIT, FRAME_FENCE_TIMEOUT_NANOS);
            GL32C.glDeleteSync(previous);
        }
    }

    /**
     * Creates a {@link WindowInput} instance with a {@link DoublePressDetector} of the default interval and the system's monotonic clock,
     * reads the window's surface size and installs the window's input callbacks.
     *
     * @param listener the receiver of the events
     * @return the created {@link WindowInput} instance; its callbacks stay installed until the window closes
     */
    @Override
    public @NotNull WindowInput createInput(@NotNull InputListener listener) {
        return new GlfwInput(this, listener);
    }

    /**
     * Creates a {@link WindowInput} instance and installs the window's input callbacks; the surface size starts empty (a window width and
     * height of {@code 0} convert as {@code 1}) until it is set.
     *
     * @param listener      the receiver of the events
     * @param doublePresses the detector that pairs button presses
     * @param clock         the clock of the button presses, in milliseconds
     * @return the created {@link WindowInput} instance; its callbacks stay installed until the window closes
     */
    @Override
    public @NotNull WindowInput createInput(@NotNull InputListener listener, @NotNull DoublePressDetector doublePresses, @NotNull LongSupplier clock) {
        return new GlfwInput(this, listener, doublePresses, clock);
    }

    /**
     * Returns the window's input method, created on the first call: the platform's on Windows, a {@link NoTextInputMethod} elsewhere or when
     * the platform's cannot be bound. It is used on the thread that owns the window.
     *
     * @return the input method; one instance per window
     */
    @Override
    public @NotNull TextInputMethod getTextInputMethod() {
        TextInputMethod method = this.textInputMethod;

        if (method != null) {
            return method;
        }

        method = new NoTextInputMethod();

        if (OperatingSystemUtils.isCurrentSystemWindows()) {
            try {
                method = new WindowsTextInputMethod(this);
            } catch (Throwable exception) {
                LOGGER.warning("INPUT METHOD UNAVAILABLE: " + exception);
            }
        }

        this.textInputMethod = method;

        return method;
    }

    /**
     * Creates a {@link CursorSurface} instance that shows pictures as the window's pointer; the window keeps the platform's own arrow until a
     * picture is shown. It is used on the thread that owns the window.
     *
     * @return the created {@link CursorSurface} instance, closed by the caller
     */
    @Override
    public @NotNull CursorSurface createCursorSurface() {
        return new GlfwCursorSurface(this);
    }


    /**
     * Disposes resources.
     * <p>
     * Releases the window's graphics device and extras, frees its callbacks and destroys the window; closing again does nothing.
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;

        // Closing the window removes its callbacks before it loses the focus.
        if (this.focused) {
            this.focused = false;
            this.host.onFocusChanged(false);
        }

        WindowsCursorClip system = this.cursorClip;

        // An unfocused window released its clip already; another program may hold the cursor clip.
        if (system != null && this.cursorClipApplied && this.isFocused()) {
            system.release();
            this.cursorClipApplied = false;
        }

        GlfwGammaControl control = this.gammaControl;

        if (control != null) {
            control.restore();
        }

        if (this.frameFence != MemoryUtil.NULL && GLFW.glfwGetCurrentContext() == this.handle) {
            GL32C.glDeleteSync(this.frameFence);
        }

        this.frameFence = MemoryUtil.NULL;

        Callbacks.glfwFreeCallbacks(this.handle);
        GLFW.glfwDestroyWindow(this.handle);
    }
}
