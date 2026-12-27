package org.fogofwarlabs.sc4j.engine.client.audio;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.resource.audio.SoundClip;
import org.fogofwarlabs.sc4j.engine.resource.audio.SoundStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Arrays;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

/**
 * Plays a {@link SoundStream} on one {@link StreamVoice} of a bus, such as a music track, without decoding it whole. The decoder's threads
 * decode the stream in parts of {@value #CHUNK_MILLISECONDS} milliseconds, one part at a time, up to {@value #QUEUED_CHUNKS} parts ahead of
 * the voice; the mixer's update ({@link AudioMixer#update}) queues the decoded parts on the voice on the client thread and resumes a voice
 * whose queue ran dry. A looping sound starts the stream again at its end.
 * <p>
 * Created stopped by {@link AudioMixer#createStreamingSound}, it decodes its first parts at once and plays from {@link #start()}. Its gain,
 * stereo position and looping change like those of a {@link PlayingSound}. A sound whose stream ended, or failed to decode, closes itself once
 * its queued parts played; a failure is logged ({@link #isFailed()}). Closing the sound closes its stream.
 */
public final class StreamingSound implements AudioBus.Member {
    /**
     * The length of one decoded part in milliseconds.
     */
    public static final long CHUNK_MILLISECONDS = 250;
    /**
     * The number of decoded parts the sound keeps ahead of the voice.
     */
    public static final int QUEUED_CHUNKS = 4;

    private static final @NotNull Logger LOGGER = Logger.of(StreamingSound.class);
    private static final long MILLISECONDS_PER_SECOND = 1000;
    private static final float FULL = 1.0f;
    private static final float CENTER = 0.0f;

    private final @NotNull AudioMixer mixer;
    private final @NotNull AudioBus bus;
    private final @NotNull StreamVoice voice;
    private final AudioMixer.@NotNull Updated feedUpdate;

    private final @NotNull SoundStream stream;
    private final @NotNull Executor decoder;
    private final @NotNull Runnable decodeTask;
    private final int chunkFrames;
    private final short @NotNull [] chunk;
    private final @NotNull Queue<@NotNull SoundClip> decoded;
    private final @NotNull Object lock;

    private float gain;
    private float pan;
    private volatile boolean looping;
    private @Nullable GainFade fade;
    private boolean started;
    private boolean queued;

    /**
     * Whether a decode task was handed to the decoder and has not finished, guarded by the lock.
     */
    private boolean decoding;
    /**
     * Whether a decode task reads the stream, guarded by the lock.
     */
    private boolean reading;
    /**
     * Whether the stream ended without looping, guarded by the lock.
     */
    private boolean ended;
    /**
     * Whether decoding failed, guarded by the lock.
     */
    private boolean failed;
    /**
     * Whether the sound is closed, guarded by the lock.
     */
    private boolean closed;

    /**
     * Creates a {@link StreamingSound} instance at gain {@code 1}, centered and playing once, and hands the decoding of its first part to the
     * decoder.
     *
     * @param mixer   the mixer
     * @param bus     the bus of the sound
     * @param stream  the samples, which the sound closes
     * @param decoder runs the decoding
     * @throws IllegalStateException if the voice cannot be created
     */
    StreamingSound(@NotNull AudioMixer mixer, @NotNull AudioBus bus, @NotNull SoundStream stream, @NotNull Executor decoder) {
        this.mixer      = mixer;
        this.bus        = bus;
        this.voice      = mixer.getDevice().createStreamVoice();
        this.feedUpdate = this::feed;

        this.stream      = stream;
        this.decoder     = decoder;
        this.decodeTask  = this::decodeChunk;
        this.chunkFrames = Math.max(1, (int) (stream.getSampleRate() * CHUNK_MILLISECONDS / MILLISECONDS_PER_SECOND));
        this.chunk       = new short[this.chunkFrames * stream.getChannelCount()];
        this.decoded     = new ConcurrentLinkedQueue<>();
        this.lock        = new Object();

        this.gain    = FULL;
        this.pan     = CENTER;
        this.looping = false;
        this.fade    = null;
        this.started = false;
        this.queued  = false;

        this.decoding = false;
        this.reading  = false;
        this.ended    = false;
        this.failed   = false;
        this.closed   = false;

        this.voice.setGain(bus.mix(this.gain));
        mixer.startUpdates(this.feedUpdate);
        this.submitDecode();
    }

    /**
     * @return the bus of the sound
     */
    public @NotNull AudioBus getBus() {
        return this.bus;
    }

    /**
     * @return {@code true} if the sound was started and has not ended or been closed, {@code false} otherwise
     */
    public boolean isPlaying() {
        return this.started && !this.isClosed();
    }

    /**
     * @return {@code true} if decoding the stream failed, {@code false} otherwise
     */
    public boolean isFailed() {
        synchronized (this.lock) {
            return this.failed;
        }
    }

    /**
     * @return {@code true} if a decoded part of the stream was queued on the voice, {@code false} otherwise
     */
    boolean hasQueued() {
        return this.queued;
    }

    /**
     * @return {@code true} if the sound is closed, by its owner or at its end, {@code false} otherwise
     */
    public boolean isClosed() {
        synchronized (this.lock) {
            return this.closed;
        }
    }

    /**
     * @return the sound's own gain, which plays times the bus gains
     */
    public float getGain() {
        return this.gain;
    }

    /**
     * Sets the sound's own gain at once and ends a fade of the sound.
     *
     * @param gain the linear gain
     * @throws IllegalStateException if the device fails
     */
    public void setGain(float gain) {
        this.fade = null;

        this.applyGain(gain);
    }

    /**
     * @return the stereo position from {@code -1} (left) to {@code 1} (right)
     */
    public float getPan() {
        return this.pan;
    }

    /**
     * Sets the stereo position of a mono sound; a stereo sound keeps its own channels.
     *
     * @param pan the position from {@code -1} (left) through {@code 0} (center) to {@code 1} (right)
     * @throws IllegalStateException if the device fails
     */
    public void setPan(float pan) {
        this.pan = pan;

        if (!this.isClosed()) {
            this.voice.setPan(pan);
        }
    }

    /**
     * @return {@code true} if the sound starts its stream again at its end, {@code false} if it plays once
     */
    public boolean isLooping() {
        return this.looping;
    }

    /**
     * Sets whether the sound starts its stream again at its end. A stream that ended already stays ended.
     *
     * @param looping whether the sound repeats
     */
    public void setLooping(boolean looping) {
        this.looping = looping;
    }

    /**
     * @return {@code true} if a fade of the gain runs ({@link #fadeTo}), {@code false} otherwise
     */
    public boolean isFading() {
        return this.fade != null;
    }


    /**
     * Starts playing the decoded parts; a sound that has started or is closed ignores the call.
     *
     * @throws IllegalStateException if the device fails
     */
    public void start() {
        if (this.started || this.isClosed()) {
            return;
        }

        this.started = true;

        this.feed(Long.MIN_VALUE);
    }

    /**
     * Moves the sound's own gain linearly from its current value to a target over a time, from the mixer's next update on
     * ({@link AudioMixer#update}). A new fade or {@link #setGain} replaces a running fade; a closed sound takes the target gain at once.
     *
     * @param gain         the target gain
     * @param milliseconds the time of the fade; {@code 0} or less sets the gain at once
     * @throws IllegalStateException if the device fails
     */
    public void fadeTo(float gain, long milliseconds) {
        if (milliseconds <= 0 || this.isClosed()) {
            this.setGain(gain);

            return;
        }

        this.fade = new GainFade(this.gain, gain, milliseconds);
    }

    /**
     * Applies the current bus and master gains to the member's voices.
     */
    @Override
    public void refreshGain() {
        if (!this.isClosed()) {
            this.voice.setGain(this.bus.mix(this.gain));
        }
    }

    /**
     * Advances the fade, queues the decoded parts on the voice, resumes a started voice whose queue ran dry, hands the next part to the decoder
     * and closes the sound at its end.
     *
     * @param nowMilliseconds the frame clock in milliseconds, {@link Long#MIN_VALUE} to leave the fade as it is
     * @return {@code true} if the sound needs the next update, {@code false} once it is closed
     * @throws IllegalStateException if the device fails
     */
    private boolean feed(long nowMilliseconds) {
        if (this.isClosed()) {
            return false;
        }

        GainFade current = this.fade;

        if (current != null && nowMilliseconds != Long.MIN_VALUE) {
            this.applyGain(current.update(nowMilliseconds));

            if (current.isDone(nowMilliseconds) && this.fade == current) {
                this.fade = null;
            }
        }

        while (true) {
            SoundClip clip = this.decoded.poll();

            if (clip == null) {
                break;
            }

            this.voice.queue(clip);

            this.queued = true;
        }

        boolean busy;
        boolean finished;

        synchronized (this.lock) {
            busy     = this.decoding;
            finished = this.ended || this.failed;
        }

        int pending = this.voice.getPendingClipCount();

        if (this.started && pending > 0 && !this.voice.isPlaying()) {
            this.voice.start();
        }

        if (this.started && finished && !busy && pending == 0 && this.decoded.isEmpty()) {
            this.close();

            return false;
        }

        if (!busy && !finished && pending + this.decoded.size() < QUEUED_CHUNKS) {
            this.submitDecode();
        }

        return true;
    }

    private void submitDecode() {
        synchronized (this.lock) {
            this.decoding = true;
        }

        try {
            this.decoder.execute(this.decodeTask);
        } catch (RejectedExecutionException exception) {
            LOGGER.warning("SOUND STREAM STOPPED: {0}", exception.getMessage());

            synchronized (this.lock) {
                this.decoding = false;
                this.failed   = true;
            }
        }
    }

    /**
     * Decodes the next part of the stream on a decoder thread: from the start again at the end of a looping stream. Closes the stream if the
     * sound closed while the part was read.
     */
    private void decodeChunk() {
        synchronized (this.lock) {
            if (this.closed) {
                this.decoding = false;

                return;
            }

            this.reading = true;
        }

        SoundClip clip = null;
        boolean end = false;
        boolean failure = false;

        try {
            int frames = this.stream.read(this.chunk, this.chunkFrames);

            if (frames == 0 && this.looping) {
                this.stream.rewind();
                frames = this.stream.read(this.chunk, this.chunkFrames);
            }

            if (frames == 0) {
                end = true;
            } else {
                int channels = this.stream.getChannelCount();

                clip = new SoundClip(this.stream.getSampleRate(), channels, Arrays.copyOf(this.chunk, frames * channels));
            }
        } catch (IOException | RuntimeException exception) {
            LOGGER.warning("SOUND STREAM FAILED: {0}", exception.getMessage());

            failure = true;
        }

        synchronized (this.lock) {
            if (clip != null && !this.closed) {
                this.decoded.add(clip);
            }

            this.ended    = this.ended || end;
            this.failed   = this.failed || failure;
            this.decoding = false;
            this.reading  = false;

            if (this.closed) {
                this.stream.close();
            }
        }
    }

    private void applyGain(float gain) {
        this.gain = gain;

        this.refreshGain();
    }


    /**
     * Stops the sound and releases its voice and decoded parts; the stream closes now, or when the part being decoded is read. Never throws.
     */
    @Override
    public void close() {
        boolean closeStream;

        synchronized (this.lock) {
            if (this.closed) {
                return;
            }

            this.closed = true;
            closeStream = !this.reading;
        }

        this.fade = null;
        this.mixer.removeMember(this.bus, this);

        IgnoreException.execute(
                this.voice::stop,
                this.voice::release
        );

        this.decoded.clear();

        if (closeStream) {
            this.stream.close();
        }
    }
}
