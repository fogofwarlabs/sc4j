package org.fogofwarlabs.sc4j.engine.client.audio;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.audio.SoundClip;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.LongSupplier;

/**
 * Plays sound without output: a voice plays for the length of its samples on a supplied clock and then ends, exactly as an output device would
 * report it. For headless clients, servers and tests; nothing is audible.
 * <p>
 * A buffer plays for {@code frames * 1e9 / sampleRate} nanoseconds; a looping voice plays until it is stopped. A stream voice plays its
 * clips one after the other from the time it started; a clip queued after the queue ran dry waits for the next start.
 */
public final class SilentAudioDevice implements AudioDevice {
    private static final long NANOSECONDS_PER_SECOND = 1_000_000_000L;

    /**
     * Samples held without output.
     */
    private static final class SilentBuffer implements AudioBuffer {
        private final int sampleRate;
        private final int channelCount;
        private final int frameCount;

        /**
         * Creates a {@link SilentBuffer} instance.
         *
         * @param clip the samples
         */
        private SilentBuffer(@NotNull SoundClip clip) {
            this.sampleRate   = clip.getSampleRate();
            this.channelCount = clip.getChannelCount();
            this.frameCount   = clip.getFrameCount();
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
            return this.channelCount;
        }

        /**
         * @return the number of sample frames
         */
        @Override
        public int getFrameCount() {
            return this.frameCount;
        }


        /**
         * Releases the samples. A released buffer must not be used again; a voice must not hold it when it is released. Never throws.
         */
        @Override
        public void release() {
            // Nothing is held outside the Java heap.
        }
    }

    /**
     * A voice timed by the device clock.
     */
    private final class SilentVoice implements AudioVoice {
        private @Nullable SilentBuffer buffer;
        private boolean looping;

        /**
         * Whether the voice was started and not yet stopped or ended.
         */
        private boolean playing;
        /**
         * The device time of the last start.
         */
        private long startTime;

        /**
         * Creates a {@link SilentVoice} instance.
         */
        private SilentVoice() {
            this.buffer  = null;
            this.looping = false;

            this.playing   = false;
            this.startTime = 0L;
        }

        /**
         * @return {@code true} if the voice is playing, {@code false} if it is stopped or its samples ended
         */
        @Override
        public boolean isPlaying() {
            SilentBuffer current = this.buffer;

            if (this.playing && current != null && !this.looping) {
                this.playing = SilentAudioDevice.this.getTime() - this.startTime < getDuration(current);
            }

            return this.playing;
        }

        /**
         * Sets the buffer the voice plays; the voice must be stopped.
         *
         * @param buffer the buffer, or {@code null} to detach the current one
         */
        @Override
        public void setBuffer(@Nullable AudioBuffer buffer) {
            SilentAudioDevice.this.requireOpen();

            this.buffer = buffer == null ? null : requireBuffer(buffer);
        }

        /**
         * Sets whether the voice repeats its buffer.
         *
         * @param looping whether the buffer repeats
         */
        @Override
        public void setLooping(boolean looping) {
            SilentAudioDevice.this.requireOpen();

            this.looping = looping;
        }

        /**
         * Sets the gain the voice plays at.
         *
         * @param gain the linear gain, {@code 1} unattenuated
         */
        @Override
        public void setGain(float gain) {
            SilentAudioDevice.this.requireOpen();
        }

        /**
         * Sets the stereo position of a mono buffer; stereo buffers keep their own channels.
         *
         * @param pan the position from {@code -1} (left) through {@code 0} (centre) to {@code 1} (right)
         */
        @Override
        public void setPan(float pan) {
            SilentAudioDevice.this.requireOpen();
        }


        /**
         * Starts playing the buffer from its first sample.
         */
        @Override
        public void start() {
            SilentAudioDevice.this.requireOpen();

            this.playing   = this.buffer != null;
            this.startTime = SilentAudioDevice.this.getTime();
        }

        /**
         * Stops playing.
         */
        @Override
        public void stop() {
            SilentAudioDevice.this.requireOpen();

            this.playing = false;
        }


        /**
         * Releases the voice; it must be stopped. A released voice must not be used again. Never throws.
         */
        @Override
        public void release() {
            this.playing = false;
            this.buffer  = null;
        }
    }

    /**
     * A stream voice timed by the device clock: its queued clips play one after the other from the time it started.
     */
    private final class SilentStreamVoice implements StreamVoice {
        private final @NotNull Deque<SilentBuffer> pending;

        /**
         * Whether the voice was started and its queue has not run dry or been stopped.
         */
        private boolean playing;
        /**
         * The device time at which the first pending clip started.
         */
        private long startTime;

        /**
         * Creates a {@link SilentStreamVoice} instance.
         */
        private SilentStreamVoice() {
            this.pending = new ArrayDeque<>();

            this.playing   = false;
            this.startTime = 0L;
        }

        /**
         * @return {@code true} if the voice is playing, {@code false} if it is stopped or its queued clips ended
         */
        @Override
        public boolean isPlaying() {
            this.update();

            return this.playing;
        }

        /**
         * @return the number of queued clips that have not finished playing
         */
        @Override
        public int getPendingClipCount() {
            this.update();

            return this.pending.size();
        }

        /**
         * Sets the gain the voice plays at.
         *
         * @param gain the linear gain, {@code 1} unattenuated
         */
        @Override
        public void setGain(float gain) {
            SilentAudioDevice.this.requireOpen();
        }

        /**
         * Sets the stereo position of mono clips; stereo clips keep their own channels.
         *
         * @param pan the position from {@code -1} (left) through {@code 0} (centre) to {@code 1} (right)
         */
        @Override
        public void setPan(float pan) {
            SilentAudioDevice.this.requireOpen();
        }


        /**
         * Appends a clip to the voice's queue; it plays after the clips queued before it. Finished clips are released.
         *
         * @param clip the samples, of the same format as the clips queued before
         */
        @Override
        public void queue(@NotNull SoundClip clip) {
            SilentAudioDevice.this.requireOpen();
            this.update();

            this.pending.addLast(new SilentBuffer(clip));
        }

        /**
         * Starts playing the queued clips, or resumes after the queue ran dry.
         */
        @Override
        public void start() {
            SilentAudioDevice.this.requireOpen();
            this.update();

            if (!this.playing && !this.pending.isEmpty()) {
                this.playing   = true;
                this.startTime = SilentAudioDevice.this.getTime();
            }
        }

        /**
         * Stops playing and drops every queued clip.
         */
        @Override
        public void stop() {
            SilentAudioDevice.this.requireOpen();

            this.playing = false;
            this.pending.clear();
        }


        /**
         * Releases the voice and its clips. A released voice must not be used again. Never throws.
         */
        @Override
        public void release() {
            this.playing = false;
            this.pending.clear();
        }

        /**
         * Drops the clips that played their length; a queue that played every clip ends.
         */
        private void update() {
            if (!this.playing) {
                return;
            }

            long now = SilentAudioDevice.this.getTime();

            while (!this.pending.isEmpty() && now - this.startTime >= getDuration(this.pending.getFirst())) {
                this.startTime += getDuration(this.pending.removeFirst());
            }

            this.playing = !this.pending.isEmpty();
        }
    }

    /**
     * Returns the time a buffer plays.
     *
     * @param buffer the buffer
     * @return its length in nanoseconds
     */
    private static long getDuration(@NotNull SilentBuffer buffer) {
        return buffer.frameCount * NANOSECONDS_PER_SECOND / buffer.sampleRate;
    }

    /**
     * Returns a buffer of a silent device.
     *
     * @param buffer the buffer
     * @return the silent buffer
     * @throws IllegalArgumentException if the buffer belongs to another device type
     */
    private static @NotNull SilentBuffer requireBuffer(@NotNull AudioBuffer buffer) {
        if (!(buffer instanceof SilentBuffer silentBuffer)) {
            throw Exceptions.newIllegalArgumentException("The buffer does not belong to a silent audio device: {0}", buffer);
        }

        return silentBuffer;
    }


    private final @NotNull LongSupplier clock;

    private boolean closed;

    /**
     * Creates a {@link SilentAudioDevice} instance.
     *
     * @param clock the time base in nanoseconds, monotonic, for example {@link System#nanoTime()} or a simulated clock
     */
    public SilentAudioDevice(@NotNull LongSupplier clock) {
        this.clock = clock;

        this.closed = false;
    }

    /**
     * @return the time base of playback in nanoseconds, monotonic: voices finish their buffers on it
     */
    @Override
    public long getTime() {
        return this.clock.getAsLong();
    }


    /**
     * Uploads a clip into a new buffer.
     *
     * @param clip the samples
     * @return the created buffer, which the caller releases
     * @throws IllegalArgumentException if the device cannot play the clip's channel count
     * @throws IllegalStateException    if the device is closed or the upload fails
     */
    @Override
    public @NotNull AudioBuffer createBuffer(@NotNull SoundClip clip) {
        this.requireOpen();

        return new SilentBuffer(clip);
    }

    /**
     * Creates a stopped voice without a buffer, at gain {@code 1} and centred.
     *
     * @return the created voice, which the caller releases
     * @throws IllegalStateException if the device is closed or cannot create a voice
     */
    @Override
    public @NotNull AudioVoice createVoice() {
        this.requireOpen();

        return new SilentVoice();
    }

    /**
     * Creates a stopped stream voice without clips, at gain {@code 1} and centred.
     *
     * @return the created voice, which the caller releases
     * @throws IllegalStateException if the device is closed or cannot create a voice
     */
    @Override
    public @NotNull StreamVoice createStreamVoice() {
        this.requireOpen();

        return new SilentStreamVoice();
    }

    private void requireOpen() {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The silent audio device is closed.");
        }
    }


    /**
     * Closes the device. Buffers and voices that were not released are released with it and must not be used again.
     */
    @Override
    public void close() {
        this.closed = true;
    }
}
