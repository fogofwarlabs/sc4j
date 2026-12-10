package org.fogofwarlabs.sc4j.engine.animation.effect;

import org.fogofwarlabs.sc4j.engine.animation.Animated;
import org.fogofwarlabs.sc4j.engine.content.type.SoundType;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Takes the values of a sound in the tick an animation raises it ({@link StandardSoundEffects}), such as a voice or a volume choice. The sound
 * player gets them with the sound ({@link SoundEffect#findValues}).
 * <p>
 * The taker runs inside the tick; it reads the game, writes nothing the state hash or the state snapshot covers and draws no random value.
 */
@FunctionalInterface
public interface SoundValueTaker {
    /**
     * Takes no values.
     */
    @NotNull SoundValueTaker NONE = (game, animated, sound) -> null;

    /**
     * Takes the values of a sound an animated entity raises.
     *
     * @param game     the game whose tick raises the sound
     * @param animated the animated entity
     * @param sound    the sound type
     * @return the values, or {@code null} for none
     */
    @Nullable Object takeValues(@NotNull Game game, @NotNull Animated animated, @NotNull SoundType sound);
}
