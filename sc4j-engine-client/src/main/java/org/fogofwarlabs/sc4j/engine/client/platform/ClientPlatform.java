package org.fogofwarlabs.sc4j.engine.client.platform;

import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.fogofwarlabs.sc4j.engine.client.audio.AudioDevice;
import org.fogofwarlabs.sc4j.engine.client.host.ClientHost;
import org.fogofwarlabs.sc4j.engine.client.video.VideoDecoder;
import org.fogofwarlabs.sc4j.engine.resource.audio.SoundCodecs;
import org.fogofwarlabs.sc4j.engine.resource.text.OutlineFontReader;
import org.jetbrains.annotations.NotNull;

/**
 * Chooses every device of a client: the window system ({@link #createHost}), the audio device, the sound and video decoders, the reader of
 * outline fonts and the optional operating system extras. An application selects one platform per process.
 */
public interface ClientPlatform {
    /**
     * @return the platform's name
     */
    @NotNull String getName();

    /**
     * @return the codecs of the sound encodings the platform decodes
     */
    @NotNull SoundCodecs getSoundCodecs();

    /**
     * @return the decoder of the video clips the platform reads, {@link VideoDecoder#NONE} without video
     */
    @NotNull VideoDecoder getVideoDecoder();

    /**
     * @return the reader of the outline font files the platform reads
     */
    @NotNull OutlineFontReader getOutlineFontReader();

    /**
     * @return the operating system extras of the platform, {@link PlatformExtras#NONE} without any
     */
    @NotNull PlatformExtras getExtras();


    /**
     * Creates a {@link ClientHost} instance that initializes the window system for the calling thread.
     *
     * @return the created {@link ClientHost} instance, closed by the caller
     * @throws IllegalStateException if the window system cannot be initialized
     */
    @OpenToMods("The window of the game itself.")
    @NotNull ClientHost createHost();

    /**
     * Opens the audio device of the system's default output.
     *
     * @return the opened device, closed by the caller
     * @throws IllegalStateException if no output can be opened
     */
    @OpenToMods("Plays sound only.")
    @NotNull AudioDevice openAudio();
}
