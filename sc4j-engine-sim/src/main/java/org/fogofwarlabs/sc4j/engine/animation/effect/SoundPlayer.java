package org.fogofwarlabs.sc4j.engine.animation.effect;

import org.jetbrains.annotations.NotNull;

/**
 * Plays the sound of an animation on the client: a {@link SoundEffectListener} calls it once for each sound the tick effect journal plays.
 * <p>
 * The player gets each sound as a {@link SoundEffect}: the entity whose animation made it, its sound type, its position and the values the game
 * took when it raised it. A sound without a source has no entity ({@link SoundEffect#getSource} is {@code null}), only the position the game
 * played it at. A client can choose by them: play only the sounds of entities the local player sees, or the sounds without a source at
 * positions it sees, limit the sounds of one entity, or take the voice or the volume the game chose. The journal plays the sound after its tick,
 * possibly after later ticks, when the entity may be freed and its slot taken by another entity: a player that reads the entity's state (its
 * owner, whether the local player sees it) reads the state at the play step, while the position and the values are those of the sound's tick.
 */
@FunctionalInterface
public interface SoundPlayer {
    /**
     * Plays a sound a tick raised.
     *
     * @param effect the sound with its source entity or none, its sound type, its world position and the values the game took when it raised it
     */
    void play(@NotNull SoundEffect effect);
}
