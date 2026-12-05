package org.fogofwarlabs.sc4j.engine.client.audio;

import org.fogofwarlabs.sc4j.engine.resource.audio.SoundClip;
import org.jetbrains.annotations.NotNull;

/**
 * Plays clips that arrive while it plays, one after the other, at a gain and a stereo position ({@link AudioDevice#createStreamVoice}), for
 * example the audio track of a video. The voice keeps the samples of a queued clip until the clip finished playing.
 * <p>
 * Every operation except {@link #release()} throws an {@link IllegalStateException} if the device fails.
 */
public interface StreamVoice {
    /**
     * @return {@code true} if the voice is playing, {@code false} if it is stopped or its queued clips ended
     */
    boolean isPlaying();

    /**
     * @return the number of queued clips that have not finished playing
     */
    int getPendingClipCount();

    /**
     * Sets the gain the voice plays at.
     *
     * @param gain the linear gain, {@code 1} unattenuated
     */
    void setGain(float gain);

    /**
     * Sets the stereo position of mono clips; stereo clips keep their own channels.
     *
     * @param pan the position from {@code -1} (left) through {@code 0} (centre) to {@code 1} (right)
     */
    void setPan(float pan);


    /**
     * Appends a clip to the voice's queue; it plays after the clips queued before it. Finished clips are released.
     *
     * @param clip the samples, of the same format as the clips queued before
     * @throws IllegalArgumentException if the device cannot play the clip's channel count
     */
    void queue(@NotNull SoundClip clip);

    /**
     * Starts playing the queued clips, or resumes after the queue ran dry.
     */
    void start();

    /**
     * Stops playing and drops every queued clip.
     */
    void stop();


    /**
     * Releases the voice and its clips. A released voice must not be used again. Never throws.
     */
    void release();
}
