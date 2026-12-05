package org.fogofwarlabs.sc4j.engine.animation.effect;

import org.fogofwarlabs.sc4j.engine.animation.Animated;
import org.fogofwarlabs.sc4j.engine.content.type.SoundType;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Takes the values of a sound when an animation raises it ({@link StandardSoundEffects}), such as a voice or a volume choice that depends on the
 * state of that tick. The sound effects hold them with the sound, and the sound player gets them with it ({@link SoundEffect#findValues}), so
 * the choice follows the state at raise time and not the state at the later play step.
 * <p>
 * Determinism contract: the taker runs inside the tick; it reads the game, writes nothing the state hash or the state snapshot covers and draws
 * no random value.
 */
@FunctionalInterface
public interface SoundValueTaker {
    /**
     * Takes no values: every sound has none.
     */
    @NotNull SoundValueTaker NONE = (game, animated, sound) -> null;

    /**
     * Takes the values of a sound an animated entity raises, in the tick that raises it.
     *
     * @param game     the game whose tick raises the sound, for the state its systems keep
     * @param animated the animated entity
     * @param sound    the sound type
     * @return the values, or {@code null} for none
     */
    @Nullable Object takeValues(@NotNull Game game, @NotNull Animated animated, @NotNull SoundType sound);
}
