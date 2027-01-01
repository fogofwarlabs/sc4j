package org.fogofwarlabs.sc4j.engine.client.audio;

import org.fogofwarlabs.sc4j.engine.resource.audio.SoundStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.Executor;

/**
 * Plays one track at a time on a bus, once or repeating: a buffer of the whole track ({@link #play(AudioBuffer, boolean)}), or a stream that is
 * decoded in parts while it plays ({@link #play(SoundStream, boolean)}, a {@link StreamingSound}). The channel owns the track: it releases the
 * buffer or closes the stream when the track is replaced or stopped. A stream is closed at its end too.
 * <p>
 * Created by {@link AudioMixer#createMusicChannel}.
 */
public final class MusicChannel implements AudioBus.Member {
    private static final float FULL = 1.0f;

    private final @NotNull AudioMixer mixer;
    private final @NotNull AudioBus bus;
    private final @NotNull Executor decoder;

    /**
     * The voice of the buffered tracks, created by the first one.
     */
    private @Nullable AudioVoice voice;
    private @Nullable AudioBuffer buffer;
    /**
     * The sound of a streamed track, or {@code null} for a buffered track or without a track.
     */
    private @Nullable StreamingSound sound;

    private float gain;

    private boolean closed;

    /**
     * Creates a {@link MusicChannel} instance at gain {@code 1}.
     *
     * @param mixer   the mixer
     * @param bus     the bus of the tracks
     * @param decoder runs the decoding of the streamed tracks
     */
    MusicChannel(@NotNull AudioMixer mixer, @NotNull AudioBus bus, @NotNull Executor decoder) {
        this.mixer   = mixer;
        this.bus     = bus;
        this.decoder = decoder;

        this.voice  = null;
        this.buffer = null;
        this.sound  = null;

        this.gain = FULL;

        this.closed = false;
    }

    /**
     * @return the channel's own gain
     */
    public float getGain() {
        return this.gain;
    }

    /**
     * Sets the channel's own gain, under its bus gain.
     *
     * @param gain the linear gain
     * @throws IllegalStateException if a device operation fails
     */
    public void setGain(float gain) {
        this.gain = gain;

        if (this.sound != null) {
            this.sound.setGain(gain);
        }

        this.refreshGain();
    }

    /**
     * Returns whether a track plays. A streamed track plays until its last part has played or its decoding failed.
     *
     * @return {@code true} if a track plays, {@code false} otherwise (always after {@link #close()})
     * @throws IllegalStateException if the device fails
     */
    public boolean isPlaying() {
        StreamingSound streamed = this.sound;
        AudioVoice current = this.voice;

        if (streamed != null) {
            return streamed.isPlaying();
        }

        return !this.closed && current != null && current.isPlaying();
    }


    /**
     * Replaces the current track with a buffer. The channel takes ownership of the buffer and releases it if it cannot play.
     *
     * @param track the samples of the whole track
     * @param loop  whether the track repeats
     * @throws IllegalStateException if the channel is closed or a device operation fails
     */
    public void play(@NotNull AudioBuffer track, boolean loop) {
        try {
            if (this.closed) {
                throw this.mixer.newClosedException();
            }

            AudioVoice current = this.voice;

            if (current == null) {
                current    = this.mixer.getDevice().createVoice();
                this.voice = current;
            }

            this.stop();
            this.buffer = track;

            current.setBuffer(track);
            current.setLooping(loop);
            current.setGain(this.bus.mix(this.gain));
            current.start();
        } catch (RuntimeException exception) {
            if (this.buffer != track) {
                track.release();
            }

            throw exception;
        }
    }

    /**
     * Replaces the current track with a stream. The channel takes ownership of the stream and closes it if it cannot play.
     * <p>
     * The decoder of the channel decodes the track in parts while it plays, and the mixer's update ({@link AudioMixer#update}) queues the decoded
     * parts on the device. A repeating track starts its stream again without a pause.
     *
     * @param track the samples of the track, at their first sample frame
     * @param loop  whether the track repeats
     * @throws IllegalStateException if the channel is closed or a device operation fails
     */
    public void play(@NotNull SoundStream track, boolean loop) {
        StreamingSound started;

        try {
            if (this.closed) {
                throw this.mixer.newClosedException();
            }

            this.stop();

            started = this.mixer.createStreamingSound(this.bus, track, this.decoder);
        } catch (RuntimeException exception) {
            track.close();

            throw exception;
        }

        this.sound = started;

        started.setLooping(loop);
        started.setGain(this.gain);
        started.start();
    }

    /**
     * Stops the track and releases its buffer or closes its stream.
     *
     * @throws IllegalStateException if a device operation fails
     */
    public void stop() {
        StreamingSound streamed = this.sound;
        AudioVoice current = this.voice;

        if (streamed != null) {
            this.sound = null;

            streamed.close();
        }

        if (this.closed || current == null) {
            return;
        }

        current.stop();
        current.setBuffer(null);

        if (this.buffer != null) {
            this.buffer.release();
            this.buffer = null;
        }
    }

    /**
     * Applies the current bus and master gains to the member's voices. The {@link StreamingSound} of a streamed track is a bus
     * member itself and applies them on its own.
     */
    @Override
    public void refreshGain() {
        if (!this.closed && this.voice != null) {
            this.voice.setGain(this.bus.mix(this.gain));
        }
    }


    /**
     * Stops the track and releases the voice and the buffer or closes the stream. Never throws.
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;
        this.mixer.removeMember(this.bus, this);

        StreamingSound streamed = this.sound;
        AudioVoice current = this.voice;

        if (streamed != null) {
            this.sound = null;

            streamed.close();
        }

        if (current != null) {
            try {
                current.stop();
                current.setBuffer(null);
            } catch (RuntimeException exception) {
                // Release the voice anyway; the device frees it when it closes.
            }

            current.release();
            this.voice = null;
        }

        if (this.buffer != null) {
            this.buffer.release();
            this.buffer = null;
        }
    }
}
