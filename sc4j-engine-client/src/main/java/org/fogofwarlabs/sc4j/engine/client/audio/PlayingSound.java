package org.fogofwarlabs.sc4j.engine.client.audio;

import org.fogofwarlabs.sc4j.engine.animation.effect.SoundPlayback;
import org.fogofwarlabs.sc4j.engine.animation.effect.SoundPlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Represents one sound started by {@link SoundChannels#play}. It plays until it ends, is stopped or is replaced by another sound on its channel.
 * While it plays, its gain, stereo position and looping change at once, and its gain also over a time ({@link #fadeTo}); once it no longer holds
 * its channel, changes keep their values and reach no voice.
 * <p>
 * A {@link SoundPlayer} returns it as the playback of a sound raised by a tick.
 */
public final class PlayingSound implements SoundPlayback {
    private final @NotNull SoundChannels channels;
    private final int channel;

    private float gain;
    private float pan;
    private boolean looping;
    private @Nullable GainFade fade;

    /**
     * Creates a {@link PlayingSound} instance that plays once.
     *
     * @param channels the channels that play it
     * @param channel  its channel index
     * @param gain     its own gain
     * @param pan      its stereo position
     */
    PlayingSound(@NotNull SoundChannels channels, int channel, float gain, float pan) {
        this.channels = channels;
        this.channel  = channel;

        this.gain    = gain;
        this.pan     = pan;
        this.looping = false;
        this.fade    = null;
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
     * @return {@code true} if the sound still plays, {@code false} if it ended, was stopped or was replaced
     * @throws IllegalStateException if the device fails
     */
    public boolean isPlaying() {
        return this.channels.isPlaying(this);
    }

    /**
     * @return the remaining play time in nanoseconds on the device clock, {@link Long#MAX_VALUE} while it loops, {@code 0} once it no longer plays
     * @throws IllegalStateException if the device fails
     */
    @Override
    public long getRemainingNanos() {
        return this.channels.getRemainingNanos(this);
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

        this.channels.applyPan(this);
    }

    /**
     * @return {@code true} if the sound repeats until it is stopped or replaced, {@code false} if it plays once
     */
    public boolean isLooping() {
        return this.looping;
    }

    /**
     * Sets whether the sound repeats until it is stopped or replaced. A sound that stops looping plays to the end of its current repeat.
     *
     * @param looping whether the sound repeats
     * @throws IllegalStateException if the device fails
     */
    public void setLooping(boolean looping) {
        this.looping = looping;

        this.channels.applyLooping(this);
    }

    /**
     * @return {@code true} if a fade of the gain runs ({@link #fadeTo}), {@code false} otherwise
     */
    public boolean isFading() {
        return this.fade != null;
    }


    /**
     * Moves the sound's own gain linearly from its current value to a target over a time, from the mixer's next update on
     * ({@link AudioMixer#update}). A new fade or {@link #setGain} replaces a running fade; the fade ends when the sound no longer holds its
     * channel, and a sound that no longer holds it takes the target gain at once.
     *
     * @param gain         the target gain
     * @param milliseconds the time of the fade; {@code 0} or less sets the gain at once
     * @throws IllegalStateException if the device fails
     */
    public void fadeTo(float gain, long milliseconds) {
        if (milliseconds <= 0 || !this.channels.holds(this)) {
            this.setGain(gain);

            return;
        }

        this.fade = new GainFade(this.gain, gain, milliseconds);

        this.channels.startFades();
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

    /**
     * Advances the fade of the gain.
     *
     * @param nowMilliseconds the frame clock in milliseconds
     * @return {@code true} if the fade goes on, {@code false} otherwise
     * @throws IllegalStateException if the device fails
     */
    boolean advanceFade(long nowMilliseconds) {
        GainFade current = this.fade;

        if (current == null) {
            return false;
        }

        this.applyGain(current.update(nowMilliseconds));

        if (current.isDone(nowMilliseconds)) {
            this.fade = null;

            return false;
        }

        return true;
    }

    /**
     * Ends a fade of the sound without changing its gain.
     */
    void endFade() {
        this.fade = null;
    }

    private void applyGain(float gain) {
        this.gain = gain;

        this.channels.applyGain(this);
    }
}
