package org.fogofwarlabs.sc4j.engine.animation.effect;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Plays the sounds of animations on the client. A {@link SoundEffectListener} calls {@link #play} once per sound and stops the returned
 * playback when a rollback removes the sound's tick ({@link SoundEffectListener#getMinimumStoppedRemainderNanos()}).
 * <p>
 * A sound may play after later ticks ran: its position and values are those of its tick, while its source entity may have been freed and its
 * slot reused.
 */
@FunctionalInterface
public interface SoundPlayer {
    /**
     * Plays a sound a tick raised.
     *
     * @param effect the sound
     * @return the playback of the sound, or {@code null} if the sound did not start or cannot be stopped
     */
    @Nullable SoundPlayback play(@NotNull SoundEffect effect);
}
