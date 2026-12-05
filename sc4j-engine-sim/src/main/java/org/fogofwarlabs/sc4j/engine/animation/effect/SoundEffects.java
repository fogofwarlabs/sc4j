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
 * Plays the sounds an animation asks for ({@code PlaySound}) and holds the sounds of the latest tick that asked for one, each with its source
 * entity, the world position the source had and the values the game took when it raised the sound, for the client to play through the tick
 * effect journal ({@link SoundEffectListener}). A game's own sound effects may also hold sounds without a source entity, each at the world
 * position the game played it at. The sounds are output of the tick, not game state: they are neither hashed nor snapshotted. The engine
 * default is {@link StandardSoundEffects}.
 * <p>
 * The listener finds the sound effects of a game where the game registers them: as the game's system under {@link #KEY}, or else as the effect
 * service of the game's animation system ({@link AnimationSystem#findService}). A game whose own animation interpreter raises its sounds
 * registers its sound effects as its system, created per game by the system factory
 * ({@code builder.useSystem(SoundEffects.KEY, context -> new StandardSoundEffects(valueTaker))}), and needs no listener of its own; its
 * interpreter takes them from the game when it is attached ({@code game.getSystem(SoundEffects.KEY)}). A game that registers them both ways
 * registers one object: the factory of its animation system passes the system on to its services ({@code context.require(SoundEffects.KEY)}),
 * and the listener refuses a game whose two differ.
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
    @Nullable Entity getSource(int index);

    /**
     * Returns the sound type of a held sound.
     *
     * @param index the index of the sound, {@code 0} up to {@link #getCount()} minus one
     * @return the sound type
     * @throws IndexOutOfBoundsException if no sound has the index
     */
    @NotNull SoundType getSound(int index);

    /**
     * Returns the world x of a held sound in world units: the position its source had, or the position the game played a sound without a
     * source at, {@code 0} for a source without position.
     *
     * @param index the index of the sound, {@code 0} up to {@link #getCount()} minus one
     * @return the world x
     * @throws IndexOutOfBoundsException if no sound has the index
     */
    int getX(int index);

    /**
     * Returns the world y of a held sound in world units: the position its source had, or the position the game played a sound without a
     * source at, {@code 0} for a source without position.
     *
     * @param index the index of the sound, {@code 0} up to {@link #getCount()} minus one
     * @return the world y
     * @throws IndexOutOfBoundsException if no sound has the index
     */
    int getY(int index);

    /**
     * Returns the values the game took when it raised a held sound, such as a voice or a volume choice that depends on the state of that tick.
     * The sound player gets them with the sound ({@link SoundEffect#findValues}).
     *
     * @param index the index of the sound, {@code 0} up to {@link #getCount()} minus one
     * @return the values, or {@code null} for a sound without values
     * @throws IndexOutOfBoundsException if no sound has the index
     * @implSpec Checks the index and returns {@code null}: the sounds carry no values.
     */
    default @Nullable Object getValues(int index) {
        Objects.checkIndex(index, this.getCount());

        return null;
    }


    /**
     * Resolves what the service uses from the game. The animation system calls it once, when it is attached, and the game calls it once, after
     * every system exists, for the sound effects it holds as its system ({@link #KEY}).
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
