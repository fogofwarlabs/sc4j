package org.fogofwarlabs.sc4j.engine.client.audio;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.resource.audio.SoundStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Plays the tracks of a client on one {@link MusicChannel} and sets the gain of its music {@link AudioBus} from the volume, ducking and fades.
 * <p>
 * The volume is set with {@link #setVolume} or follows a {@link VolumeSource} ({@link #setVolumeSource}). Ducking lowers the level while other
 * sound should be heard. {@link #update(long)} advances fades by one step per period of the interface clock; a fade-out stops the music once it
 * is silent. The bus gain is {@code volume * (ducked ? duckedLevel : 1) * fadeLevel}, at most {@code 1}.
 * <p>
 * A player without a channel keeps its state and plays nothing. {@link #isPlaying()} returns {@code false} once a track that does not loop
 * ends; the caller chooses the next track.
 */
public final class MusicPlayer implements AutoCloseable {
    /**
     * The default gain factor while ducked.
     */
    public static final float DEFAULT_DUCKED_LEVEL = 0.75f;
    /**
     * The default level increase per fade-in period.
     */
    public static final float DEFAULT_FADE_IN_STEP = 0.05f;
    /**
     * The default level decrease per fade-out period.
     */
    public static final float DEFAULT_FADE_OUT_STEP = 0.1f;
    /**
     * The default fade period in milliseconds.
     */
    public static final long DEFAULT_FADE_PERIOD_MILLIS = 20;

    private static final @NotNull Logger LOGGER = Logger.of(MusicPlayer.class);
    private static final float FULL_LEVEL = 1.0f;

    private final @Nullable MusicChannel channel;
    private final @Nullable AudioBus bus;

    private final float duckedLevel;
    private final float fadeInStep;
    private final float fadeOutStep;
    private final long fadePeriodMillis;

    private final VolumeSource.@NotNull Listener volumeListener;
    private @Nullable VolumeSource volumeSource;

    /**
     * Whether a track was started and not stopped, including while silent.
     */
    private boolean active;

    private boolean ducked;

    /**
     * The music gain from the settings.
     */
    private float volume;
    /**
     * Whether the music is audible; a fade-in starts only then.
     */
    private boolean audible;

    /**
     * The fade level, {@code 1} when no fade is active.
     */
    private float fadeLevel;
    private boolean fadingIn;
    private boolean fadingOut;
    /**
     * The interface time of the last fade step, {@link Long#MIN_VALUE} until the first {@link #update} of a fade.
     */
    private long fadeTime;

    /**
     * Creates a {@link MusicPlayer} instance with the default ducking and fade steps.
     *
     * @param channel the music channel, or {@code null} to play nothing
     * @param bus     the music bus whose gain the player sets, or {@code null} to set none
     */
    public MusicPlayer(@Nullable MusicChannel channel, @Nullable AudioBus bus) {
        this(channel, bus, DEFAULT_DUCKED_LEVEL, DEFAULT_FADE_IN_STEP, DEFAULT_FADE_OUT_STEP, DEFAULT_FADE_PERIOD_MILLIS);
    }

    /**
     * Creates a {@link MusicPlayer} instance.
     *
     * @param channel          the music channel, or {@code null} to play nothing
     * @param bus              the music bus whose gain the player sets, or {@code null} to set none
     * @param duckedLevel      the gain factor while ducked
     * @param fadeInStep       the level increase per fade-in period
     * @param fadeOutStep      the level decrease per fade-out period
     * @param fadePeriodMillis the fade period in milliseconds
     */
    public MusicPlayer(@Nullable MusicChannel channel, @Nullable AudioBus bus,
                       float duckedLevel, float fadeInStep, float fadeOutStep, long fadePeriodMillis) {
        this.channel = channel;
        this.bus     = bus;

        this.duckedLevel      = duckedLevel;
        this.fadeInStep       = fadeInStep;
        this.fadeOutStep      = fadeOutStep;
        this.fadePeriodMillis = fadePeriodMillis;

        this.volumeListener = this::followVolume;
        this.volumeSource   = null;

        this.active = false;

        this.ducked = false;

        this.volume  = FULL_LEVEL;
        this.audible = true;

        this.fadeLevel = FULL_LEVEL;
        this.fadingIn  = false;
        this.fadingOut = false;
        this.fadeTime  = Long.MIN_VALUE;
    }

    /**
     * @return {@code true} if the player has a music channel, {@code false} otherwise
     */
    public boolean hasChannel() {
        return this.channel != null;
    }

    /**
     * @return {@code true} if a track was started and not stopped, including while silent, {@code false} otherwise
     */
    public boolean isActive() {
        return this.active;
    }

    /**
     * @return {@code true} if the channel is playing a track, {@code false} otherwise or if the channel fails to tell
     */
    public boolean isPlaying() {
        MusicChannel output = this.channel;

        try {
            return output != null && output.isPlaying();
        } catch (RuntimeException exception) {
            return false;
        }
    }

    /**
     * @return the music gain from the settings, from {@code 0} to {@code 1}
     */
    public float getVolume() {
        return this.volume;
    }

    /**
     * @return {@code true} if a fade-out is running, {@code false} otherwise
     */
    public boolean isFadingOut() {
        return this.fadingOut;
    }

    /**
     * @return the volume the player follows, or {@code null} while its volume is the one set with {@link #setVolume}
     */
    public @Nullable VolumeSource findVolumeSource() {
        return this.volumeSource;
    }

    /**
     * Sets the volume the player follows and stops following the previous one.
     * <p>
     * The source's gain is applied as with {@link #setVolume} at once and at every change, audible while above {@code 0}; a silent gain stops
     * the track. Listeners added to the source after this call run after the player. A volume set with {@link #setVolume} holds until the
     * source's next change. Without a source the player keeps its last volume.
     *
     * @param volumeSource the volume to follow, or {@code null} to follow none
     */
    public void setVolumeSource(@Nullable VolumeSource volumeSource) {
        VolumeSource previous = this.volumeSource;

        if (previous == volumeSource) {
            return;
        }

        if (previous != null) {
            previous.removeListener(this.volumeListener);
        }

        this.volumeSource = volumeSource;

        if (volumeSource != null) {
            volumeSource.addListener(this.volumeListener);
            this.followVolume(volumeSource);
        }
    }

    /**
     * Sets the volume and audibility, ends a fade-in and applies the gain. A running fade-out continues.
     *
     * @param volume  the music gain from the settings, clamped to {@code 0} through {@code 1}
     * @param audible whether music is audible
     */
    public void setVolume(float volume, boolean audible) {
        this.volume  = Math.clamp(volume, 0.0f, FULL_LEVEL);
        this.audible = audible;

        if (!this.fadingOut) {
            this.fadingIn  = false;
            this.fadeLevel = FULL_LEVEL;
        }

        this.applyGain();
    }

    /**
     * Sets whether music is ducked and applies the resulting gain at once.
     *
     * @param ducked whether music is ducked
     */
    public void setDucked(boolean ducked) {
        if (this.ducked == ducked) {
            return;
        }

        this.ducked = ducked;
        this.applyGain();
    }


    /**
     * Starts a fade-in from level {@code 0} that rises from the next {@link #update} while the music is audible. Ends a running fade-out; the
     * track keeps playing.
     */
    public void startFadeIn() {
        this.fadingOut = false;
        this.fadeLevel = 0.0f;
        this.applyGain();

        this.fadingIn = this.audible;
        this.fadeTime = Long.MIN_VALUE;
    }

    /**
     * Plays a buffered track on the channel ({@link MusicChannel#play(AudioBuffer, boolean)}) and ends a running fade-out at full level. The
     * player owns the buffer; without a channel it releases the buffer.
     *
     * @param track the samples of the whole track
     * @param loop  whether the track repeats
     * @throws RuntimeException if the channel cannot play the track
     */
    public void play(@NotNull AudioBuffer track, boolean loop) {
        MusicChannel output = this.channel;

        if (output == null) {
            track.release();

            return;
        }

        this.endFadeOut();

        output.play(track, loop);
        this.active = true;
    }

    /**
     * Plays a streamed track on the channel ({@link MusicChannel#play(SoundStream, boolean)}) and ends a running fade-out at full level. The
     * player owns the stream; without a channel it closes the stream.
     *
     * @param track the samples of the track, at their first sample frame
     * @param loop  whether the track repeats
     * @throws RuntimeException if the channel cannot play the track
     */
    public void play(@NotNull SoundStream track, boolean loop) {
        MusicChannel output = this.channel;

        if (output == null) {
            track.close();

            return;
        }

        this.endFadeOut();

        output.play(track, loop);
        this.active = true;
    }

    /**
     * Cancels ducking and applies the gain.
     */
    public void clearDucking() {
        this.ducked = false;
        this.applyGain();
    }

    /**
     * Stops the channel and ends a running fade-out at full level. A channel failure is logged, not thrown.
     */
    public void stop() {
        MusicChannel output = this.channel;

        if (output != null) {
            try {
                output.stop();
            } catch (RuntimeException exception) {
                LOGGER.warning("MUSIC STOP: " + exception.getMessage());
            }
        }

        this.active = false;

        this.endFadeOut();
    }

    /**
     * Ends a fade-in and starts a fade-out of active music from level {@code 1}, lowered by the fade-out step each period from the next
     * {@link #update}. Once silent, the music stops and the gain is restored. Music that is not active stops at once.
     */
    public void fadeOut() {
        this.fadingIn = false;

        if (!this.active || this.channel == null) {
            this.fadeLevel = FULL_LEVEL;
            this.stop();
            this.applyGain();

            return;
        }

        this.fadingOut = true;
        this.fadeLevel = FULL_LEVEL;
        this.fadeTime  = Long.MIN_VALUE;
        this.applyGain();
    }

    /**
     * Advances the due fade steps. The first call after {@link #startFadeIn()} or {@link #fadeOut()} starts the fade clock.
     *
     * @param nowMillis the interface clock in milliseconds
     */
    public void update(long nowMillis) {
        if (!this.fadingIn && !this.fadingOut) {
            return;
        }

        if (this.fadeTime == Long.MIN_VALUE) {
            this.fadeTime = nowMillis;
        }

        while (this.fadingIn && nowMillis - this.fadeTime >= this.fadePeriodMillis) {
            this.fadeTime += this.fadePeriodMillis;
            this.fadeLevel += this.fadeInStep;

            if (this.fadeLevel >= FULL_LEVEL) {
                this.fadeLevel = FULL_LEVEL;
                this.fadingIn  = false;
            }
        }

        while (this.fadingOut && nowMillis - this.fadeTime >= this.fadePeriodMillis) {
            this.fadeTime += this.fadePeriodMillis;
            this.fadeLevel -= this.fadeOutStep;

            if (this.fadeLevel <= 0.0f) {
                this.fadeLevel = 0.0f;
                this.applyGain();
                this.stop();

                return;
            }
        }

        this.applyGain();
    }

    /**
     * Takes the gain of the followed volume as the volume, audible while above {@code 0}, and stops the track at a silent gain.
     *
     * @param source the followed volume
     */
    private void followVolume(@NotNull VolumeSource source) {
        float gain = source.getGain();
        boolean audible = gain > 0;

        this.setVolume(gain, audible);

        if (!audible) {
            this.stop();
        }
    }

    private void endFadeOut() {
        if (this.fadingOut) {
            this.fadingOut = false;
            this.fadeLevel = FULL_LEVEL;
            this.applyGain();
        }
    }

    private void applyGain() {
        AudioBus output = this.bus;

        if (output == null || this.channel == null) {
            return;
        }

        float gain = this.volume * (this.ducked ? this.duckedLevel : FULL_LEVEL) * this.fadeLevel;

        output.setGain(Math.min(FULL_LEVEL, gain));
    }


    /**
     * Stops following the volume source, stops the music and closes the music channel. The bus and the mixer stay open.
     */
    @Override
    public void close() {
        MusicChannel output = this.channel;

        IgnoreException.execute(
                () -> this.setVolumeSource(null),
                this::stop,
                () -> {
                    if (output != null) {
                        output.close();
                    }
                }
        );
    }
}
