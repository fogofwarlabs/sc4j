package org.fogofwarlabs.sc4j.engine.client.lwjgl.openal;

import org.fogofwarlabs.sc4j.engine.client.audio.StreamVoice;
import org.fogofwarlabs.sc4j.engine.resource.audio.SoundClip;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayDeque;
import java.util.Deque;

import static org.lwjgl.openal.AL10.*;

/**
 * Plays queued clips on an OpenAL source: each clip is uploaded into a buffer of the source's buffer queue, and the buffers OpenAL finished are
 * unqueued and deleted when the next clip is queued, when the pending clips are counted and when the voice stops. A pan places the source on a
 * unit circle in front of the listener, relative to it.
 */
final class OpenAlStreamVoice implements StreamVoice {
    private static final float CENTRE = 0.0f;
    private static final float UNIT_DISTANCE = 1.0f;
    private static final float LISTENER_HEIGHT = 0.0f;

    /**
     * Creates an {@link OpenAlStreamVoice} instance on a new source.
     *
     * @param device the device, whose context is current
     * @return the created {@link OpenAlStreamVoice} instance
     * @throws IllegalStateException if an OpenAL operation fails
     */
    static @NotNull OpenAlStreamVoice create(@NotNull OpenAlAudioDevice device) {
        int name = alGenSources();

        device.checkError();

        return new OpenAlStreamVoice(device, name);
    }


    private final @NotNull OpenAlAudioDevice device;
    private final int name;

    /**
     * The queued buffers in queue order; OpenAL processes and unqueues them in that order.
     */
    private final @NotNull Deque<OpenAlBuffer> queue;

    private float pan;

    /**
     * Creates an {@link OpenAlStreamVoice} instance.
     *
     * @param device the device
     * @param name   the OpenAL source name
     */
    private OpenAlStreamVoice(@NotNull OpenAlAudioDevice device, int name) {
        this.device = device;
        this.name   = name;

        this.queue = new ArrayDeque<>();

        this.pan = CENTRE;
    }

    /**
     * @return {@code true} if the voice is playing, {@code false} if it is stopped or its queued clips ended
     */
    @Override
    public boolean isPlaying() {
        this.device.makeCurrent();

        return alGetSourcei(this.name, AL_SOURCE_STATE) == AL_PLAYING;
    }

    /**
     * @return the number of queued clips that have not finished playing
     */
    @Override
    public int getPendingClipCount() {
        this.releaseProcessed();

        return this.queue.size();
    }

    /**
     * Sets the gain the voice plays at.
     *
     * @param gain the linear gain, {@code 1} unattenuated
     */
    @Override
    public void setGain(float gain) {
        this.device.makeCurrent();
        alSourcef(this.name, AL_GAIN, gain);
        this.device.checkError();
    }

    /**
     * Sets the stereo position of mono clips; stereo clips keep their own channels.
     *
     * @param pan the position from {@code -1} (left) through {@code 0} (centre) to {@code 1} (right)
     */
    @Override
    public void setPan(float pan) {
        float position = Math.clamp(pan, -UNIT_DISTANCE, UNIT_DISTANCE);

        if (position == this.pan) {
            return;
        }

        this.device.makeCurrent();
        alSourcei(this.name, AL_SOURCE_RELATIVE, AL_TRUE);
        alSource3f(this.name, AL_POSITION, position, LISTENER_HEIGHT, (float) -Math.sqrt(UNIT_DISTANCE - position * position));
        this.device.checkError();

        this.pan = position;
    }


    /**
     * Appends a clip to the voice's queue; it plays after the clips queued before it. Finished clips are released.
     *
     * @param clip the samples, of the same format as the clips queued before
     * @throws IllegalArgumentException if the device cannot play the clip's channel count
     */
    @Override
    public void queue(@NotNull SoundClip clip) {
        this.releaseProcessed();

        OpenAlBuffer buffer = OpenAlBuffer.upload(this.device, clip);

        try {
            alSourceQueueBuffers(this.name, buffer.getName());
            this.device.checkError();
        } catch (RuntimeException exception) {
            buffer.release();

            throw exception;
        }

        this.queue.addLast(buffer);
    }

    /**
     * Starts playing the queued clips, or resumes after the queue ran dry.
     */
    @Override
    public void start() {
        this.device.makeCurrent();
        alSourcePlay(this.name);
        this.device.checkError();
    }

    /**
     * Stops playing and drops every queued clip.
     */
    @Override
    public void stop() {
        this.device.makeCurrent();
        alSourceStop(this.name);
        this.device.checkError();

        this.releaseProcessed();
    }

    private void releaseProcessed() {
        this.device.makeCurrent();

        int processed = alGetSourcei(this.name, AL_BUFFERS_PROCESSED);

        for (int index = 0; index < processed; index++) {
            alSourceUnqueueBuffers(this.name);
            this.device.checkError();

            OpenAlBuffer buffer = this.queue.pollFirst();

            if (buffer != null) {
                buffer.release();
            }
        }
    }


    /**
     * Releases the voice and its clips. A released voice must not be used again. Never throws.
     * <p>
     * An OpenAL error of the deletion is discarded; the device frees what remains when it closes.
     */
    @Override
    public void release() {
        if (this.device.makeCurrentForRelease()) {
            alSourceStop(this.name);
            alSourcei(this.name, AL_BUFFER, AL_NONE);
            alDeleteSources(this.name);
        }

        for (OpenAlBuffer buffer : this.queue) {
            buffer.release();
        }

        this.queue.clear();
    }
}
