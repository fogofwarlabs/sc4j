package org.fogofwarlabs.sc4j.engine.client.lwjgl.glfw;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.client.host.ClientHost;
import org.fogofwarlabs.sc4j.engine.client.host.WindowSettings;
import org.fogofwarlabs.sc4j.engine.client.render.SharedGraphicsContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWErrorCallback;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * Runs a client on GLFW: the {@link ClientHost} of the LWJGL platform. It initializes the library, creates the windows with their OpenGL core
 * profile contexts of the host's version and the hidden windows of shared contexts, and releases everything in reverse order. One host exists
 * per process; it is used from the thread that created it.
 */
public final class GlfwClientHost implements ClientHost {
    /**
     * The size of the hidden window that holds a shared context; it is never drawn.
     */
    private static final int SHARED_WINDOW_SIZE = 1;

    /**
     * Creates a {@link GlfwClientHost} instance: installs an error callback that prints the library's errors to the standard
     * error stream and initializes the windowing library.
     *
     * @param contextMajorVersion the OpenGL major version of the windows' core profile contexts
     * @param contextMinorVersion the OpenGL minor version of the windows' core profile contexts
     * @return the created {@link GlfwClientHost} instance
     * @throws IllegalStateException if the windowing library cannot be initialized
     */
    public static @NotNull GlfwClientHost initialize(int contextMajorVersion, int contextMinorVersion) {
        GLFWErrorCallback errorCallback = GLFWErrorCallback.createPrint(System.err);

        errorCallback.set();

        if (!GLFW.glfwInit()) {
            GLFW.glfwSetErrorCallback(null);
            errorCallback.free();

            throw Exceptions.newIllegalStateException("GLFW initialization failed.");
        }

        return new GlfwClientHost(contextMajorVersion, contextMinorVersion, errorCallback);
    }

    private static int toSizeLimit(int limit, float scale) {
        return limit == WindowSettings.NO_SIZE_LIMIT ? GLFW.GLFW_DONT_CARE : Math.round(limit * scale);
    }


    private final int contextMajorVersion;
    private final int contextMinorVersion;

    private final @NotNull GLFWErrorCallback errorCallback;

    private final @NotNull List<GlfwHostWindow> windows;
    private final @NotNull List<GlfwSharedContext> sharedContexts;

    private boolean closed;

    private GlfwClientHost(int contextMajorVersion, int contextMinorVersion, @NotNull GLFWErrorCallback errorCallback) {
        this.contextMajorVersion = contextMajorVersion;
        this.contextMinorVersion = contextMinorVersion;

        this.errorCallback = errorCallback;

        this.windows        = new ArrayList<>();
        this.sharedContexts = new ArrayList<>();

        this.closed = false;
    }

    /**
     * @return the seconds since the windowing library was initialized
     */
    @Override
    public double getTime() {
        return GLFW.glfwGetTime();
    }


    private long createHandle(@NotNull WindowSettings settings, int width, int height, long sharedHandle) {
        GLFW.glfwDefaultWindowHints();
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR, this.contextMajorVersion);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR, this.contextMinorVersion);
        GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE, GLFW.GLFW_OPENGL_CORE_PROFILE);

        // macOS creates a core profile context only when it is forward compatible.
        if (GLFW.glfwGetPlatform() == GLFW.GLFW_PLATFORM_COCOA) {
            GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_FORWARD_COMPAT, GLFW.GLFW_TRUE);
        }

        GLFW.glfwWindowHint(GLFW.GLFW_DECORATED, settings.isDecorated() ? GLFW.GLFW_TRUE : GLFW.GLFW_FALSE);
        GLFW.glfwWindowHint(GLFW.GLFW_SCALE_TO_MONITOR, settings.isScaledToMonitor() ? GLFW.GLFW_TRUE : GLFW.GLFW_FALSE);

        return GLFW.glfwCreateWindow(width, height, settings.getTitle(), MemoryUtil.NULL, sharedHandle);
    }

    /**
     * Creates a hidden window with an OpenGL core profile context of the host's version. Its context becomes current on the thread that
     * first asks for its graphics device ({@link GlfwHostWindow#getGraphicsDevice}).
     *
     * @param settings the window settings
     * @return the created {@link GlfwHostWindow} instance, closed by the host
     * @throws IllegalStateException if the window cannot be created
     */
    @Override
    public @NotNull GlfwHostWindow createWindow(@NotNull WindowSettings settings) {
        long handle = this.createHandle(settings, settings.getWidth(), settings.getHeight(), MemoryUtil.NULL);

        if (handle == MemoryUtil.NULL) {
            throw Exceptions.newIllegalStateException("Window creation failed.");
        }

        GlfwHostWindow window = new GlfwHostWindow(this, handle, settings);

        this.windows.add(window);

        if (settings.getMinimumWidth() != WindowSettings.NO_SIZE_LIMIT || settings.getMinimumHeight() != WindowSettings.NO_SIZE_LIMIT) {
            // The platform scales the size of a window scaled to its monitor, but not its limits.
            float scale = settings.isScaledToMonitor() ? window.getContentScale() : 1;

            GLFW.glfwSetWindowSizeLimits(handle,
                                         toSizeLimit(settings.getMinimumWidth(), scale), toSizeLimit(settings.getMinimumHeight(), scale),
                                         GLFW.GLFW_DONT_CARE, GLFW.GLFW_DONT_CARE);
        }

        return window;
    }

    /**
     * Creates a shared context of a window's context on a hidden window of its own, for a loader thread.
     *
     * @param window the window of this host whose context objects are shared
     * @return the created context, closed by its user or by the host, or {@code null} if it cannot be created
     */
    @Nullable SharedGraphicsContext createSharedContext(@NotNull GlfwHostWindow window) {
        long handle = this.createHandle(window.getSettings(), SHARED_WINDOW_SIZE, SHARED_WINDOW_SIZE, window.getHandle());

        if (handle == MemoryUtil.NULL) {
            return null;
        }

        GlfwSharedContext context = new GlfwSharedContext(handle);

        this.sharedContexts.add(context);

        return context;
    }

    /**
     * Polls the pending window events; their callbacks run on this thread.
     */
    @Override
    public void pollEvents() {
        GLFW.glfwPollEvents();
    }

    /**
     * Waits for a window event or the timeout, then handles the pending events, for example while a window is minimized.
     *
     * @param timeoutSeconds the longest wait in seconds
     */
    @Override
    public void waitEvents(double timeoutSeconds) {
        GLFW.glfwWaitEventsTimeout(timeoutSeconds);
    }


    /**
     * Disposes resources: destroys the shared contexts and the windows in reverse creation order, clears the thread's OpenGL function table,
     * terminates the windowing library and frees its error callback. A failing step is logged and the later steps still run. Closing again
     * does nothing.
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;

        for (int index = this.sharedContexts.size() - 1; index >= 0; index--) {
            IgnoreException.execute(
                    this.sharedContexts.get(index)::close
            );
        }

        for (int index = this.windows.size() - 1; index >= 0; index--) {
            IgnoreException.execute(
                    this.windows.get(index)::close
            );
        }

        IgnoreException.execute(
                () -> GL.setCapabilities(null),
                GLFW::glfwTerminate,
                () -> GLFW.glfwSetErrorCallback(null),
                this.errorCallback::free
        );
    }
}
