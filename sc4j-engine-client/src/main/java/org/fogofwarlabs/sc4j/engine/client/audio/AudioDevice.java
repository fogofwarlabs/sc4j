package org.fogofwarlabs.sc4j.engine.client.audio;

import org.fogofwarlabs.sc4j.engine.client.platform.ClientPlatform;
import org.fogofwarlabs.sc4j.engine.resource.audio.SoundClip;
import org.jetbrains.annotations.NotNull;

/**
 * Output backend of the engine audio. Uploads {@link SoundClip}s into {@link AudioBuffer}s and creates the {@link AudioVoice}s that play them
 * and the {@link StreamVoice}s that play queued clips.
 * <p>
 * A device and its objects are used from the client thread. Operations report device failures as {@link IllegalStateException}s; releasing
 * never throws.
 * <p>
 * Opened by {@link ClientPlatform#openAudio}.
 */
public interface AudioDevice extends AutoCloseable {
    /**
     * @return the monotonic playback time in nanoseconds, on which voices finish their buffers
     */
    long getTime();


    /**
     * Uploads a clip into a new buffer.
     *
     * @param clip the samples
     * @return the created buffer, which the caller releases
     * @throws IllegalArgumentException if the device cannot play the clip's channel count
     * @throws IllegalStateException    if the device is closed or the upload fails
     */
    @NotNull AudioBuffer createBuffer(@NotNull SoundClip clip);

    /**
     * Creates a stopped voice without a buffer, at gain {@code 1} and centered.
     *
     * @return the created voice, which the caller releases
     * @throws IllegalStateException if the device is closed or cannot create a voice
     */
    @NotNull AudioVoice createVoice();

    /**
     * Creates a stopped stream voice without clips, at gain {@code 1} and centered.
     *
     * @return the created voice, which the caller releases
     * @throws IllegalStateException if the device is closed or cannot create a voice
     */
    @NotNull StreamVoice createStreamVoice();


    /**
     * Closes the device and releases the buffers and voices that were not released. They must not be used again.
     */
    @Override
    void close();
}
