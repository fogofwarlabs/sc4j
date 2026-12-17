package org.fogofwarlabs.sc4j.engine.client.audio;

import org.fogofwarlabs.sc4j.engine.resource.audio.SoundClip;

/**
 * Holds the samples of one {@link SoundClip} on an {@link AudioDevice} for its voices.
 */
public interface AudioBuffer {
    /**
     * @return the number of sample frames per second
     */
    int getSampleRate();

    /**
     * @return the number of channels
     */
    int getChannelCount();

    /**
     * @return the number of sample frames
     */
    int getFrameCount();


    /**
     * Releases the samples. No voice may hold the buffer when it is released, and a released buffer must not be used again. Never throws.
     */
    void release();
}
