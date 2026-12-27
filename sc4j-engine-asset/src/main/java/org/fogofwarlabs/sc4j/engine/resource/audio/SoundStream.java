package org.fogofwarlabs.sc4j.engine.resource.audio;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Reads the samples of one sound bit by bit as signed {@code 16}-bit PCM, interleaved by channel, from its start to its end. A stream holds
 * one position; it is used from one thread at a time.
 * <p>
 * Opened by {@link SoundCodec#open}.
 */
public interface SoundStream extends AutoCloseable {
    /**
     * @return the number of sample frames per second
     */
    int getSampleRate();

    /**
     * @return the number of channels
     */
    int getChannelCount();

    /**
     * @return the number of sample frames the sound declares, {@code -1} if it declares none
     */
    int getFrameCount();


    /**
     * Reads the next sample frames into the start of an array.
     *
     * @param samples    receives the samples, interleaved by channel
     * @param frameCount the most sample frames to read, at most the array length divided by the channel count
     * @return the number of sample frames read, {@code 0} only at the end of the sound
     * @throws IOException if the samples cannot be decoded or the stream is closed
     */
    int read(short @NotNull [] samples, int frameCount) throws IOException;

    /**
     * Moves the stream back to the first sample frame.
     *
     * @throws IOException if the stream cannot start again or is closed
     */
    void rewind() throws IOException;


    /**
     * Closes the stream and releases what it holds. Never throws.
     */
    @Override
    void close();
}
