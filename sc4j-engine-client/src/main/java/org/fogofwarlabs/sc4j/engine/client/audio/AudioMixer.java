package org.fogofwarlabs.sc4j.engine.client.audio;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.resource.audio.SoundClip;
import org.fogofwarlabs.sc4j.engine.resource.audio.SoundStream;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;

/**
 * Mixes the client's sound on one {@link AudioDevice} through a tree of buses under a master bus ({@link AudioBus}), sound channels
 * ({@link SoundChannels}), music channels ({@link MusicChannel}), streams of queued clips ({@link AudioStream}) and streamed sounds
 * ({@link StreamingSound}).
 * <p>
 * Used from the client thread. {@link #update} runs once per frame: it advances the gain fades of the buses and sounds and feeds the streamed
 * sounds. Closing the mixer closes everything it created, then the device; closed parts play nothing and ignore calls.
 */
public final class AudioMixer implements AutoCloseable {
    /**
     * A part that the mixer updates each frame while it asks to.
     */
    interface Updated {
        /**
         * Updates the part at a time of the frame clock.
         *
         * @param nowMillis the frame clock in milliseconds
         * @return {@code true} if the part needs the next update, {@code false} otherwise
         */
        boolean update(long nowMillis);
    }

    private final @NotNull AudioDevice device;
    private final @NotNull AudioBus masterBus;
    private final @NotNull List<AudioBus.Member> members;
    private final @NotNull List<@NotNull Updated> updated;

    private boolean closed;

    /**
     * Creates an {@link AudioMixer} instance on a device, which the mixer closes when it closes.
     *
     * @param device the device
     */
    public AudioMixer(@NotNull AudioDevice device) {
        this.device    = device;
        this.masterBus = new AudioBus(this, null);
        this.members   = new ArrayList<>();
        this.updated   = new ArrayList<>();

        this.closed = false;
    }

    /**
     * @return the device the mixer plays on
     */
    public @NotNull AudioDevice getDevice() {
        return this.device;
    }

    /**
     * @return the device's playback time in nanoseconds ({@link AudioDevice#getTime()})
     */
    public long getTime() {
        return this.device.getTime();
    }

    /**
     * @return the master bus, under which every other bus plays
     */
    public @NotNull AudioBus getMasterBus() {
        return this.masterBus;
    }

    /**
     * @return {@code true} if the mixer is closed, {@code false} otherwise
     */
    public boolean isClosed() {
        return this.closed;
    }


    /**
     * Creates a bus under the master bus, at gain {@code 1} ({@link AudioBus#createChild()} of the master bus).
     *
     * @return the created bus
     */
    public @NotNull AudioBus createBus() {
        return this.masterBus.createChild();
    }

    /**
     * Uploads a clip into a buffer of the device.
     *
     * @param clip the samples
     * @return the created buffer, which the caller releases or hands to a part that owns it
     * @throws IllegalArgumentException if the device cannot play the clip's channel count
     * @throws IllegalStateException    if the mixer is closed or the upload fails
     */
    public @NotNull AudioBuffer createBuffer(@NotNull SoundClip clip) {
        this.requireOpen();

        return this.device.createBuffer(clip);
    }

    /**
     * Creates sound channels on a bus.
     *
     * @param bus    the bus of the sounds
     * @param count  the number of channels
     * @param policy the rule that chooses the channel of each sound
     * @return the created channels
     * @throws IllegalStateException if the mixer is closed or the voices cannot be created
     */
    public @NotNull SoundChannels createChannels(@NotNull AudioBus bus, int count, @NotNull ChannelPolicy policy) {
        this.requireOpen();

        SoundChannels channels = new SoundChannels(this, bus, count, policy);

        this.addMember(bus, channels);

        return channels;
    }

    /**
     * Creates a music channel on a bus.
     *
     * @param bus     the bus of the tracks
     * @param decoder runs the decoding of the streamed tracks, for example the background lane of the client's work
     * @return the created channel
     * @throws IllegalStateException if the mixer is closed
     */
    public @NotNull MusicChannel createMusicChannel(@NotNull AudioBus bus, @NotNull Executor decoder) {
        this.requireOpen();

        MusicChannel channel = new MusicChannel(this, bus, decoder);

        this.addMember(bus, channel);

        return channel;
    }

    /**
     * Creates a stream on a bus.
     *
     * @param bus the bus of the stream
     * @return the created stream
     * @throws IllegalStateException if the mixer is closed or the voice cannot be created
     */
    public @NotNull AudioStream createStream(@NotNull AudioBus bus) {
        this.requireOpen();

        AudioStream stream = new AudioStream(this, bus);

        this.addMember(bus, stream);

        return stream;
    }

    /**
     * Creates a sound that plays a stream on a bus. The sound decodes the next part of the stream on the decoder's threads while the part before
     * plays, and starts when {@link StreamingSound#start()} is called.
     *
     * @param bus     the bus of the sound
     * @param stream  the samples, which the sound closes when it closes
     * @param decoder runs the decoding, for example the background lane of the client's work
     * @return the created sound
     * @throws IllegalStateException if the mixer is closed or the voice cannot be created
     */
    public @NotNull StreamingSound createStreamingSound(@NotNull AudioBus bus, @NotNull SoundStream stream, @NotNull Executor decoder) {
        this.requireOpen();

        StreamingSound sound = new StreamingSound(this, bus, stream, decoder);

        this.addMember(bus, sound);

        return sound;
    }


    /**
     * Advances the gain fades of the buses and sounds and feeds the streamed sounds. A client calls it once per frame; a closed mixer ignores it.
     *
     * @param nowMillis the frame clock in milliseconds
     * @throws IllegalStateException if a device operation fails
     */
    public void update(long nowMillis) {
        int index = 0;

        while (!this.closed && index < this.updated.size()) {
            if (this.updated.get(index).update(nowMillis)) {
                index++;
            } else {
                this.updated.remove(index);
            }
        }
    }

    /**
     * Updates a part from the next {@link #update} on, until it asks for no more updates. A part that is updated already stays once.
     *
     * @param part the part
     */
    void startUpdates(@NotNull Updated part) {
        if (!this.updated.contains(part)) {
            this.updated.add(part);
        }
    }

    private void addMember(@NotNull AudioBus bus, @NotNull AudioBus.Member member) {
        bus.addMember(member);
        this.members.add(member);
    }

    /**
     * Forgets a part that closed itself.
     *
     * @param bus    the part's bus
     * @param member the part
     */
    void removeMember(@NotNull AudioBus bus, @NotNull AudioBus.Member member) {
        bus.removeMember(member);
        this.members.remove(member);
    }

    /**
     * Creates an {@link IllegalStateException} instance for an operation on a closed mixer.
     *
     * @return the created {@link IllegalStateException} instance
     */
    @NotNull IllegalStateException newClosedException() {
        return Exceptions.newIllegalStateException("The audio mixer is closed.");
    }

    private void requireOpen() {
        if (this.closed) {
            throw this.newClosedException();
        }
    }


    /**
     * Closes every part the mixer created, newest first, then the device. Never throws.
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        List<AudioBus.Member> open = new ArrayList<>(this.members);

        for (int index = open.size() - 1; index >= 0; index--) {
            open.get(index).close();
        }

        this.closed = true;
        this.members.clear();
        this.updated.clear();

        IgnoreException.execute(
                this.device::close
        );
    }
}
