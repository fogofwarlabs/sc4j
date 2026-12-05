package org.fogofwarlabs.sc4j.engine.client.lwjgl;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.audio.AudioDevice;
import org.fogofwarlabs.sc4j.engine.client.audio.SoundDecoder;
import org.fogofwarlabs.sc4j.engine.client.host.ClientHost;
import org.fogofwarlabs.sc4j.engine.client.host.HostTickClock;
import org.fogofwarlabs.sc4j.engine.client.host.HostWindow;
import org.fogofwarlabs.sc4j.engine.client.host.SystemPointerSpeed;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.glfw.GlfwClientHost;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.glfw.GlfwHostWindow;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.openal.OpenAlAudioDevice;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.stb.VorbisSoundDecoder;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.windows.WindowsHostTickClock;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.windows.WindowsSystemPointerSpeed;
import org.fogofwarlabs.sc4j.engine.client.platform.ClientPlatform;
import org.fogofwarlabs.sc4j.engine.client.platform.GammaControl;
import org.fogofwarlabs.sc4j.engine.client.platform.PlatformExtras;
import org.fogofwarlabs.sc4j.engine.client.video.VideoDecoder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Runs a client on the desktop through LWJGL: the {@link ClientPlatform} of a window. Its host is GLFW with OpenGL core profile windows and
 * graphics devices of the platform's context version (3.3 unless the platform is created with a later one), its audio is OpenAL on the default
 * output, and its sounds decode as RIFF WAVE and Ogg Vorbis ({@code stb_vorbis}). The extras are the Windows pointer speed and tick count and
 * the GLFW gamma ramp of a fullscreen window's monitor, where the platform allows them. The video decoder is given, since it is not part of
 * LWJGL.
 */
public final class LwjglPlatform implements ClientPlatform {
    /**
     * The OpenGL major version of the windows' contexts unless the platform is created with another: the lowest version the platform's canvas
     * runs on.
     */
    public static final int DEFAULT_CONTEXT_MAJOR_VERSION = 3;
    /**
     * The OpenGL minor version of the windows' contexts unless the platform is created with another.
     */
    public static final int DEFAULT_CONTEXT_MINOR_VERSION = 3;

    private static final @NotNull String NAME = "LWJGL";

    /**
     * Offers the Windows pointer speed and tick count and the GLFW gamma control.
     */
    private static final class LwjglExtras implements PlatformExtras {
        private final @Nullable SystemPointerSpeed pointerSpeed;
        private final @Nullable HostTickClock tickClock;

        private LwjglExtras() {
            this.pointerSpeed = WindowsSystemPointerSpeed.create();
            this.tickClock    = WindowsHostTickClock.create();
        }

        /**
         * Finds the system pointer speed.
         *
         * @return the Windows pointer speed, or {@code null} on another operating system
         */
        @Override
        public @Nullable SystemPointerSpeed findPointerSpeed() {
            return this.pointerSpeed;
        }

        /**
         * Finds the operating system's millisecond tick counter, for a client whose timing follows the host's own tick count.
         *
         * @return the Windows tick count, or {@code null} on another operating system or when its system function cannot be bound
         */
        @Override
        public @Nullable HostTickClock findTickClock() {
            return this.tickClock;
        }

        /**
         * Finds the gamma control of a window: the window closes it.
         *
         * @param window the window of this platform
         * @return the GLFW gamma control of the window, one per window, or {@code null} if GLFW sets no gamma ramps for it
         */
        @Override
        public @Nullable GammaControl findGammaControl(@NotNull HostWindow window) {
            return window instanceof GlfwHostWindow glfwWindow ? glfwWindow.findGammaControl() : null;
        }
    }


    private final @NotNull VideoDecoder videoDecoder;
    private final int contextMajorVersion;
    private final int contextMinorVersion;

    private final @NotNull SoundDecoder soundDecoder;
    private final @NotNull PlatformExtras extras;

    /**
     * Creates a {@link LwjglPlatform} instance whose windows have OpenGL 3.3 core profile contexts; nothing native is loaded until a host or a
     * device is opened, except the Windows system functions of the extras on Windows.
     *
     * @param videoDecoder the video decoder of the platform, {@link VideoDecoder#NONE} without video
     */
    public LwjglPlatform(@NotNull VideoDecoder videoDecoder) {
        this(videoDecoder, DEFAULT_CONTEXT_MAJOR_VERSION, DEFAULT_CONTEXT_MINOR_VERSION);
    }

    /**
     * Creates a {@link LwjglPlatform} instance whose windows have OpenGL core profile contexts of a version, for a renderer whose shaders need
     * a later version than 3.3 ({@link org.fogofwarlabs.sc4j.engine.client.render.GraphicsCapabilities#getShaderLanguages}); nothing native is
     * loaded until a host or a device is opened, except the Windows system functions of the extras on Windows.
     *
     * @param videoDecoder        the video decoder of the platform, {@link VideoDecoder#NONE} without video
     * @param contextMajorVersion the OpenGL major version of the windows' contexts
     * @param contextMinorVersion the OpenGL minor version of the windows' contexts
     * @throws IllegalArgumentException if the version is below 3.3
     */
    public LwjglPlatform(@NotNull VideoDecoder videoDecoder, int contextMajorVersion, int contextMinorVersion) {
        if (contextMinorVersion < 0 || contextMajorVersion < DEFAULT_CONTEXT_MAJOR_VERSION ||
            contextMajorVersion == DEFAULT_CONTEXT_MAJOR_VERSION && contextMinorVersion < DEFAULT_CONTEXT_MINOR_VERSION) {
            throw Exceptions.newIllegalArgumentException("The OpenGL context version {0}.{1} is below {2}.{3}.",
                                                         contextMajorVersion, contextMinorVersion,
                                                         DEFAULT_CONTEXT_MAJOR_VERSION, DEFAULT_CONTEXT_MINOR_VERSION);
        }

        this.videoDecoder        = videoDecoder;
        this.contextMajorVersion = contextMajorVersion;
        this.contextMinorVersion = contextMinorVersion;

        this.soundDecoder = new VorbisSoundDecoder();
        this.extras       = new LwjglExtras();
    }

    /**
     * @return {@code "LWJGL"}
     */
    @Override
    public @NotNull String getName() {
        return NAME;
    }

    /**
     * @return the RIFF WAVE and Ogg Vorbis decoder
     */
    @Override
    public @NotNull SoundDecoder getSoundDecoder() {
        return this.soundDecoder;
    }

    /**
     * @return the video decoder given to the platform
     */
    @Override
    public @NotNull VideoDecoder getVideoDecoder() {
        return this.videoDecoder;
    }

    /**
     * @return the Windows pointer speed and tick count and the GLFW gamma control, where the platform allows them
     */
    @Override
    public @NotNull PlatformExtras getExtras() {
        return this.extras;
    }

    /**
     * @return the OpenGL major version of the windows' contexts
     */
    public int getContextMajorVersion() {
        return this.contextMajorVersion;
    }

    /**
     * @return the OpenGL minor version of the windows' contexts
     */
    public int getContextMinorVersion() {
        return this.contextMinorVersion;
    }


    /**
     * Creates a GLFW host whose windows have OpenGL core profile contexts of the platform's version: installs an error callback that prints the
     * library's errors to the standard error stream and initializes GLFW.
     *
     * @return the created {@link ClientHost} instance, closed by the caller
     * @throws IllegalStateException if GLFW cannot be initialized
     */
    @Override
    public @NotNull ClientHost createHost() {
        return GlfwClientHost.initialize(this.contextMajorVersion, this.contextMinorVersion);
    }

    /**
     * Opens OpenAL on the system's default output. HRTF is off: voices are mixed in plain stereo.
     *
     * @return the opened device, closed by the caller
     * @throws IllegalStateException if the device or its context cannot be opened
     */
    @Override
    public @NotNull AudioDevice openAudio() {
        return OpenAlAudioDevice.open();
    }
}
