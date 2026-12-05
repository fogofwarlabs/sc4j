package org.fogofwarlabs.sc4j.engine.client.platform;

import org.fogofwarlabs.sc4j.engine.client.audio.AudioDevice;
import org.fogofwarlabs.sc4j.engine.client.audio.SilentAudioDevice;
import org.fogofwarlabs.sc4j.engine.client.audio.SoundDecoder;
import org.fogofwarlabs.sc4j.engine.client.video.VideoDecoder;
import org.jetbrains.annotations.NotNull;

import java.util.function.LongSupplier;

/**
 * Runs a client without a screen, a sound output or native libraries: the {@link ClientPlatform} of tests and tools. Its host makes
 * {@link HeadlessHostWindow}s that draw into pictures in memory
 * ({@link org.fogofwarlabs.sc4j.engine.client.render.image.ImageGraphicsDevice}); its audio is a {@link SilentAudioDevice} on a supplied
 * clock; it decodes RIFF WAVE sounds and no video and has no extras.
 */
public final class HeadlessPlatform implements ClientPlatform {
    private static final @NotNull String NAME = "headless";

    private final @NotNull LongSupplier audioClock;

    /**
     * Creates a {@link HeadlessPlatform} instance whose audio plays on the system's monotonic clock.
     */
    public HeadlessPlatform() {
        this(System::nanoTime);
    }

    /**
     * Creates a {@link HeadlessPlatform} instance.
     *
     * @param audioClock the time base of the silent audio in nanoseconds, monotonic, for example a simulated clock
     */
    public HeadlessPlatform(@NotNull LongSupplier audioClock) {
        this.audioClock = audioClock;
    }

    /**
     * @return {@code "headless"}
     */
    @Override
    public @NotNull String getName() {
        return NAME;
    }

    /**
     * @return {@link SoundDecoder#WAVE}
     */
    @Override
    public @NotNull SoundDecoder getSoundDecoder() {
        return SoundDecoder.WAVE;
    }

    /**
     * @return {@link VideoDecoder#NONE}
     */
    @Override
    public @NotNull VideoDecoder getVideoDecoder() {
        return VideoDecoder.NONE;
    }

    /**
     * @return {@link PlatformExtras#NONE}
     */
    @Override
    public @NotNull PlatformExtras getExtras() {
        return PlatformExtras.NONE;
    }


    /**
     * Creates a {@link HeadlessClientHost} instance.
     *
     * @return the created {@link HeadlessClientHost} instance, closed by the caller
     */
    @Override
    public @NotNull HeadlessClientHost createHost() {
        return new HeadlessClientHost();
    }

    /**
     * Opens a {@link SilentAudioDevice} on the platform's audio clock.
     *
     * @return the opened device, closed by the caller
     */
    @Override
    public @NotNull AudioDevice openAudio() {
        return new SilentAudioDevice(this.audioClock);
    }
}
