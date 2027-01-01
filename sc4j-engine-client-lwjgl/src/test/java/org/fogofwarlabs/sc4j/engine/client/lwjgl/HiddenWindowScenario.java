package org.fogofwarlabs.sc4j.engine.client.lwjgl;

import org.fogofwarlabs.sc4j.engine.client.host.WindowSettings;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.gl.GlGraphicsDevice;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.glfw.GlfwClientHost;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.glfw.GlfwHostWindow;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assumptions;

/**
 * Runs an OpenGL check of the LWJGL platform on a hidden GLFW window.
 */
public final class HiddenWindowScenario {
    /**
     * The window size of the checks.
     */
    public static final int SIZE = 32;

    private static final @NotNull String RENDER_SMOKE_PROPERTY = "sc4j.render.smoke";
    private static final @NotNull String RENDER_SMOKE_MESSAGE = "Pass -Psc4j.render.smoke=true to run the OpenGL check.";
    private static final @NotNull String TITLE = "engine render test";

    /**
     * Runs with the hidden window's graphics device ready on the calling thread.
     */
    public interface Check {
        /**
         * Runs the check.
         *
         * @param window the hidden window
         * @param device the window's graphics device
         */
        void run(@NotNull GlfwHostWindow window, @NotNull GlGraphicsDevice device);
    }

    /**
     * Creates a {@link GlfwClientHost} instance whose windows have the default OpenGL context version of the LWJGL platform.
     *
     * @return the created {@link GlfwClientHost} instance, closed by the caller
     */
    public static @NotNull GlfwClientHost initializeHost() {
        return GlfwClientHost.initialize(LwjglPlatform.DEFAULT_CONTEXT_MAJOR_VERSION, LwjglPlatform.DEFAULT_CONTEXT_MINOR_VERSION, null);
    }

    /**
     * Runs a check on a hidden {@link #SIZE} by {@link #SIZE} window, then closes the host.
     *
     * @param check the check
     */
    public static void run(@NotNull Check check) {
        run(SIZE, SIZE, check);
    }

    /**
     * Runs a check on a hidden window of a size, then closes the host.
     *
     * @param width  the window width
     * @param height the window height
     * @param check  the check
     */
    public static void run(int width, int height, @NotNull Check check) {
        Assumptions.assumeTrue(Boolean.getBoolean(RENDER_SMOKE_PROPERTY), RENDER_SMOKE_MESSAGE);

        try (GlfwClientHost host = initializeHost()) {
            GlfwHostWindow window = host.createWindow(new WindowSettings.Builder(TITLE, width, height).setDecorated(false).build());

            check.run(window, window.getGraphicsDevice());
        }
    }

    private HiddenWindowScenario() {
    }
}
