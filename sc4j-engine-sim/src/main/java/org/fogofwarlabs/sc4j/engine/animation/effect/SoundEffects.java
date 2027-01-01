package org.fogofwarlabs.sc4j.engine.animation.effect;

import org.fogofwarlabs.sc4j.engine.animation.Animated;
import org.fogofwarlabs.sc4j.engine.animation.AnimationService;
import org.fogofwarlabs.sc4j.engine.animation.system.AnimationSystem;
import org.fogofwarlabs.sc4j.engine.content.type.SoundType;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Plays the sounds an animation asks for ({@code PlaySound}) and holds the sounds of the latest tick that raised one, each with its source
 * entity or none, its world position and its values, for a {@link SoundEffectListener}. The sounds are tick output, not simulation state: they
 * are neither hashed nor snapshotted. The engine default is {@link StandardSoundEffects}.
 * <p>
 * A game registers its sound effects as its system under {@link #KEY}, as an effect service of its animation system
 * ({@link AnimationSystem#findService}), or both with the same instance.
 */
public interface SoundEffects extends AnimationService, GameSystem {
    /**
     * The key of the sound effects of a game that registers them as its system.
     */
    @NotNull SystemKey<SoundEffects> KEY = SystemKey.of("sound-effects", SoundEffects.class);

    /**
     * @return the number of sounds held
     */
    int getCount();

    /**
     * Returns the entity a held sound plays at.
     *
     * @param index the index of the sound, {@code 0} up to {@link #getCount()} minus one
     * @return the entity, or {@code null} for a sound without a source
     * @throws IndexOutOfBoundsException if no sound has the index
     */
    @Nullable Entity findSource(int index);

    /**
     * Returns the sound type of a held sound.
     *
     * @param index the index of the sound, {@code 0} up to {@link #getCount()} minus one
     * @return the sound type
     * @throws IndexOutOfBoundsException if no sound has the index
     */
    @NotNull SoundType getSound(int index);

    /**
     * Returns the world x of a held sound in world units, {@code 0} for a source without position.
     *
     * @param index the index of the sound, {@code 0} up to {@link #getCount()} minus one
     * @return the world x
     * @throws IndexOutOfBoundsException if no sound has the index
     */
    int getX(int index);

    /**
     * Returns the world y of a held sound in world units, {@code 0} for a source without position.
     *
     * @param index the index of the sound, {@code 0} up to {@link #getCount()} minus one
     * @return the world y
     * @throws IndexOutOfBoundsException if no sound has the index
     */
    int getY(int index);

    /**
     * Returns the values the game took in the tick that raised a held sound ({@link SoundEffect#findValues}).
     *
     * @param index the index of the sound, {@code 0} up to {@link #getCount()} minus one
     * @return the values, or {@code null} for a sound without values
     * @throws IndexOutOfBoundsException if no sound has the index
     * @implSpec Checks the index and returns {@code null}.
     */
    default @Nullable Object findValues(int index) {
        Objects.checkIndex(index, this.getCount());

        return null;
    }


    /**
     * Resolves what the service uses from the game. Called once when the animation system is attached, or by the game for sound effects
     * registered as its system ({@link #KEY}).
     *
     * @param game the game
     * @implSpec Does nothing.
     */
    @Override
    default void attach(@NotNull Game game) {
    }

    /**
     * Plays a sound at an animated entity.
     *
     * @param animated the animated entity
     * @param sound    the sound type
     */
    void playSound(@NotNull Animated animated, @NotNull SoundType sound);

    /**
     * Drops every held sound.
     */
    void clear();
}
