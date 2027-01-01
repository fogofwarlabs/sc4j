package org.fogofwarlabs.sc4j.engine.client.lwjgl;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.engine.client.audio.AudioDevice;
import org.fogofwarlabs.sc4j.engine.client.host.ClientHost;
import org.fogofwarlabs.sc4j.engine.client.host.HostTickClock;
import org.fogofwarlabs.sc4j.engine.client.host.HostWindow;
import org.fogofwarlabs.sc4j.engine.client.host.SystemPointerSpeed;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.glfw.GlfwClientHost;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.glfw.GlfwHostWindow;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.glfw.GlfwPointerSpeed;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.openal.OpenAlAudioDevice;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.stb.StbOutlineFont;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.stb.VorbisCodec;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.windows.WindowsHostTickClock;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.windows.WindowsSystemPointerSpeed;
import org.fogofwarlabs.sc4j.engine.client.platform.ClientPlatform;
import org.fogofwarlabs.sc4j.engine.client.platform.GammaControl;
import org.fogofwarlabs.sc4j.engine.client.platform.PlatformExtras;
import org.fogofwarlabs.sc4j.engine.client.video.VideoDecoder;
import org.fogofwarlabs.sc4j.engine.resource.audio.SoundCodecs;
import org.fogofwarlabs.sc4j.engine.resource.audio.WaveCodec;
import org.fogofwarlabs.sc4j.engine.resource.text.OutlineFontReader;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Runs a client on the desktop through LWJGL: GLFW windows with OpenGL core profile contexts of the platform's version, OpenAL audio on the
 * default output, RIFF WAVE and Ogg Vorbis sounds and TrueType fonts read with {@code stb_truetype}. The extras are the Windows pointer speed
 * and tick count and the GLFW gamma ramp, where the platform allows them; the video decoder is given.
 */
public final class LwjglPlatform implements ClientPlatform {
    /**
     * The default and lowest OpenGL major version of the windows' contexts.
     */
    public static final int DEFAULT_CONTEXT_MAJOR_VERSION = 3;
    /**
     * The default and lowest OpenGL minor version of the windows' contexts at the lowest major version.
     */
    public static final int DEFAULT_CONTEXT_MINOR_VERSION = 3;

    private static final @NotNull String NAME = "LWJGL";
    private static final @NotNull OutlineFontReader OUTLINE_FONT_READER = StbOutlineFont::read;

    /**
     * Offers the Windows pointer speed and tick count and the GLFW gamma control.
     */
    private static final class LwjglExtras implements PlatformExtras {
        private final @Nullable GlfwPointerSpeed pointerSpeed;
        private final @Nullable HostTickClock tickClock;

        private LwjglExtras(@Nullable WorkScope work) {
            SystemPointerSpeed system = WindowsSystemPointerSpeed.create();

            this.pointerSpeed = system != null ? new GlfwPointerSpeed(system, work) : null;
            this.tickClock    = WindowsHostTickClock.create();
        }

        /**
         * Finds the system pointer speed. A speed set with it holds while a window of the platform's host has the focus.
         *
         * @return the Windows pointer speed, or {@code null} on another operating system
         */
        @Override
        public @Nullable SystemPointerSpeed findPointerSpeed() {
            return this.pointerSpeed;
        }

        /**
         * Finds the operating system's millisecond tick counter.
         *
         * @return the Windows tick count, or {@code null} on another operating system or when its system function cannot be bound
         */
        @Override
        public @Nullable HostTickClock findTickClock() {
            return this.tickClock;
        }

        /**
         * Finds the gamma control of a window; the window closes it.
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

    private final @NotNull SoundCodecs soundCodecs;
    private final @NotNull LwjglExtras extras;

    /**
     * Creates a {@link LwjglPlatform} instance whose windows have OpenGL 3.3 core profile contexts.
     * <p>
     * Only the Windows system functions of the extras load at once; other native code loads when a host or a device is opened.
     *
     * @param videoDecoder the video decoder of the platform, {@link VideoDecoder#NONE} without video
     */
    public LwjglPlatform(@NotNull VideoDecoder videoDecoder) {
        this(videoDecoder, DEFAULT_CONTEXT_MAJOR_VERSION, DEFAULT_CONTEXT_MINOR_VERSION);
    }

    /**
     * Creates a {@link LwjglPlatform} instance whose windows have OpenGL 3.3 core profile contexts and which gives the system its own pointer
     * speed back when a work scope closes.
     * <p>
     * Only the Windows system functions of the extras load at once; other native code loads when a host or a device is opened.
     *
     * @param videoDecoder the video decoder of the platform, {@link VideoDecoder#NONE} without video
     * @param work         the work scope of the run
     */
    public LwjglPlatform(@NotNull VideoDecoder videoDecoder, @NotNull WorkScope work) {
        this(videoDecoder, DEFAULT_CONTEXT_MAJOR_VERSION, DEFAULT_CONTEXT_MINOR_VERSION, work);
    }

    /**
     * Creates a {@link LwjglPlatform} instance whose windows have OpenGL core profile contexts of a version.
     * <p>
     * Only the Windows system functions of the extras load at once; other native code loads when a host or a device is opened.
     *
     * @param videoDecoder        the video decoder of the platform, {@link VideoDecoder#NONE} without video
     * @param contextMajorVersion the OpenGL major version of the windows' contexts
     * @param contextMinorVersion the OpenGL minor version of the windows' contexts
     * @throws IllegalArgumentException if the version is below 3.3
     */
    public LwjglPlatform(@NotNull VideoDecoder videoDecoder, int contextMajorVersion, int contextMinorVersion) {
        this(videoDecoder, contextMajorVersion, contextMinorVersion, null);
    }

    private LwjglPlatform(@NotNull VideoDecoder videoDecoder, int contextMajorVersion, int contextMinorVersion, @Nullable WorkScope work) {
        if (contextMinorVersion < 0 || contextMajorVersion < DEFAULT_CONTEXT_MAJOR_VERSION ||
            contextMajorVersion == DEFAULT_CONTEXT_MAJOR_VERSION && contextMinorVersion < DEFAULT_CONTEXT_MINOR_VERSION) {
            throw Exceptions.newIllegalArgumentException("The OpenGL context version {0}.{1} is below {2}.{3}.",
                                                         contextMajorVersion, contextMinorVersion,
                                                         DEFAULT_CONTEXT_MAJOR_VERSION, DEFAULT_CONTEXT_MINOR_VERSION);
        }

        this.videoDecoder        = videoDecoder;
        this.contextMajorVersion = contextMajorVersion;
        this.contextMinorVersion = contextMinorVersion;

        this.soundCodecs = new SoundCodecs(List.of(new WaveCodec(), new VorbisCodec()));
        this.extras      = new LwjglExtras(work);
    }

    /**
     * @return {@code "LWJGL"}
     */
    @Override
    public @NotNull String getName() {
        return NAME;
    }

    /**
     * @return the RIFF WAVE and Ogg Vorbis codecs
     */
    @Override
    public @NotNull SoundCodecs getSoundCodecs() {
        return this.soundCodecs;
    }

    /**
     * @return the video decoder given to the platform
     */
    @Override
    public @NotNull VideoDecoder getVideoDecoder() {
        return this.videoDecoder;
    }

    /**
     * @return the reader of TrueType fonts with {@code stb_truetype}
     */
    @Override
    public @NotNull OutlineFontReader getOutlineFontReader() {
        return OUTLINE_FONT_READER;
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
     * Creates a {@link ClientHost} instance that initializes the window system for the calling thread.
     * <p>
     * The host is GLFW with OpenGL core profile windows of the platform's version; GLFW errors are printed to the standard error stream.
     *
     * @return the created {@link ClientHost} instance, closed by the caller
     * @throws IllegalStateException if GLFW cannot be initialized
     */
    @Override
    public @NotNull ClientHost createHost() {
        return GlfwClientHost.initialize(this.contextMajorVersion, this.contextMinorVersion, this.extras.pointerSpeed);
    }

    /**
     * Opens the audio device of the system's default output.
     * <p>
     * The device is OpenAL with HRTF off.
     *
     * @return the opened device, closed by the caller
     * @throws IllegalStateException if the device or its context cannot be opened
     */
    @Override
    public @NotNull AudioDevice openAudio() {
        return OpenAlAudioDevice.open();
    }
}
