package org.fogofwarlabs.sc4j.engine.client.audio;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.audio.SoundStream;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Reads a mono stream of silent sample frames, counts its reads and rewinds and can fail at a read.
 */
final class SoundStreamFixture implements SoundStream {
    private final int sampleRate;
    private final int frameCount;
    private final int failingRead;

    private int frameIndex;
    private int readCount;
    private int rewindCount;
    private boolean closed;

    /**
     * Creates a {@link SoundStreamFixture} instance at its first sample frame.
     *
     * @param sampleRate  the number of sample frames per second
     * @param frameCount  the number of sample frames of the stream
     * @param failingRead the number of the read that fails, {@code 0} for none
     */
    SoundStreamFixture(int sampleRate, int frameCount, int failingRead) {
        this.sampleRate  = sampleRate;
        this.frameCount  = frameCount;
        this.failingRead = failingRead;

        this.frameIndex  = 0;
        this.readCount   = 0;
        this.rewindCount = 0;
        this.closed      = false;
    }

    /**
     * @return the number of sample frames per second
     */
    @Override
    public int getSampleRate() {
        return this.sampleRate;
    }

    /**
     * @return the number of channels
     */
    @Override
    public int getChannelCount() {
        return 1;
    }

    /**
     * @return the number of sample frames of the stream
     */
    @Override
    public int getFrameCount() {
        return this.frameCount;
    }

    /**
     * @return the number of reads
     */
    int getReadCount() {
        return this.readCount;
    }

    /**
     * @return the number of times the stream started again
     */
    int getRewindCount() {
        return this.rewindCount;
    }

    /**
     * @return {@code true} if the stream is closed, {@code false} otherwise
     */
    boolean isClosed() {
        return this.closed;
    }


    /**
     * Reads the next sample frames into the start of an array.
     *
     * @param samples    receives the samples
     * @param frameCount the most sample frames to read
     * @return the number of sample frames read, {@code 0} only at the end of the stream
     * @throws IOException if the read is the failing one
     */
    @Override
    public int read(short @NotNull [] samples, int frameCount) throws IOException {
        this.readCount++;

        if (this.readCount == this.failingRead) {
            throw Exceptions.newIOException("Broken stream.");
        }

        int frames = Math.min(frameCount, this.frameCount - this.frameIndex);

        this.frameIndex += frames;

        return frames;
    }

    /**
     * Moves the stream back to the first sample frame.
     */
    @Override
    public void rewind() {
        this.frameIndex = 0;
        this.rewindCount++;
    }


    /**
     * Closes the stream. Never throws.
     */
    @Override
    public void close() {
        this.closed = true;
    }
}
