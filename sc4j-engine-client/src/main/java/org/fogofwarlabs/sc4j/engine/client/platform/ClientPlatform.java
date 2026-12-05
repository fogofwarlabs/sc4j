package org.fogofwarlabs.sc4j.engine.client.platform;

import org.fogofwarlabs.sc4j.engine.client.audio.AudioDevice;
import org.fogofwarlabs.sc4j.engine.client.audio.SoundDecoder;
import org.fogofwarlabs.sc4j.engine.client.host.ClientHost;
import org.fogofwarlabs.sc4j.engine.client.video.VideoDecoder;
import org.jetbrains.annotations.NotNull;

/**
 * Chooses every device of a client: the window system ({@link #createHost}) whose windows bring their input, pointer, input method and
 * {@link org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice}, the audio device, the sound and video decoders and the optional
 * operating system extras. The application selects one platform per process: the desktop platform on a window, the
 * {@link HeadlessPlatform} for tests and tools.
 */
public interface ClientPlatform {
    /**
     * @return the platform's name for logs
     */
    @NotNull String getName();

    /**
     * @return the decoder of the sound files the platform reads
     */
    @NotNull SoundDecoder getSoundDecoder();

    /**
     * @return the decoder of the video clips the platform reads, {@link VideoDecoder#NONE} without video
     */
    @NotNull VideoDecoder getVideoDecoder();

    /**
     * @return the operating system extras of the platform, {@link PlatformExtras#NONE} without any
     */
    @NotNull PlatformExtras getExtras();


    /**
     * Creates a {@link ClientHost} instance: initializes the window system for the calling thread.
     *
     * @return the created {@link ClientHost} instance, closed by the caller
     * @throws IllegalStateException if the window system cannot be initialized
     */
    @NotNull ClientHost createHost();

    /**
     * Opens the audio device of the system's default output.
     *
     * @return the opened device, closed by the caller
     * @throws IllegalStateException if no output can be opened
     */
    @NotNull AudioDevice openAudio();
}
