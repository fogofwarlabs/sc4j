package org.fogofwarlabs.sc4j.engine.client.audio;

import org.fogofwarlabs.sc4j.engine.animation.effect.SoundPlayback;
import org.fogofwarlabs.sc4j.engine.animation.effect.SoundPlayer;
import org.jetbrains.annotations.NotNull;

/**
 * Represents one sound started by {@link SoundChannels#play}: it plays until it ends, is stopped or another sound replaces it on its channel.
 * <p>
 * A {@link SoundPlayer} returns it as the playback of a sound a tick raised, so that a rollback that removes the tick can stop the sound
 * ({@link #stop}).
 */
public final class PlayingSound implements SoundPlayback {
    private final @NotNull SoundChannels channels;
    private final int channel;

    /**
     * Creates a {@link PlayingSound} instance.
     *
     * @param channels the channels that play it
     * @param channel  its channel index
     */
    PlayingSound(@NotNull SoundChannels channels, int channel) {
        this.channels = channels;
        this.channel  = channel;
    }

    /**
     * @return the channels that play the sound
     */
    public @NotNull SoundChannels getChannels() {
        return this.channels;
    }

    /**
     * @return the channel index of the sound
     */
    public int getChannel() {
        return this.channel;
    }

    /**
     * @return {@code true} if the sound still plays, {@code false} otherwise (it ended, was stopped or was replaced)
     * @throws IllegalStateException if the device fails
     */
    public boolean isPlaying() {
        return this.channels.isPlaying(this);
    }

    /**
     * @return the time the sound still plays in nanoseconds on the device clock, {@code 0} once it ended, was stopped or was replaced
     * @throws IllegalStateException if the device fails
     */
    @Override
    public long getRemainingNanos() {
        return this.channels.getRemainingNanos(this);
    }


    /**
     * Stops the sound if it still holds its channel; otherwise nothing happens.
     *
     * @throws IllegalStateException if the device fails
     */
    @Override
    public void stop() {
        this.channels.stop(this);
    }
}
