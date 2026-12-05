package org.fogofwarlabs.sc4j.engine.animation.effect;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.animation.Animated;
import org.fogofwarlabs.sc4j.engine.content.type.SoundType;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.entity.PositionedEntity;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/**
 * Keeps the sounds the animations of one tick ask for, the engine default {@link SoundEffects}: each with its source entity, the world position
 * the source had and the values its value taker takes when the sound is raised ({@link SoundValueTaker}). A {@link SoundEffectListener} takes
 * them after every tick and plays them through the tick effect journal; the first sound of a later tick drops the sounds no listener took, so a
 * game without a listener keeps at most the sounds of one tick. A game registers them as the sound service of its animation system, as its
 * system ({@link SoundEffects#KEY}) or as both, one instance per game; the second attach while the game is created finds no sound to drop.
 * <p>
 * Recording allocates nothing once the arrays hold the largest number of sounds of a tick so far; the value taker allocates what it takes.
 */
public final class StandardSoundEffects implements SoundEffects {
    private static final int INITIAL_CAPACITY = 16;
    private static final int NO_TICK = -1;

    private static <T> @NotNull T requireHeld(@Nullable T value, int index) {
        if (value == null) {
            throw Exceptions.newIllegalStateException("The sound {0} is not held.", index);
        }

        return value;
    }


    private final @NotNull SoundValueTaker valueTaker;

    private @Nullable Game game;
    private int tick;

    private @Nullable Entity @NotNull [] sources;
    private @Nullable SoundType @NotNull [] sounds;
    private int @NotNull [] positionsX;
    private int @NotNull [] positionsY;
    private @Nullable Object @NotNull [] values;
    private int count;

    /**
     * Creates a {@link StandardSoundEffects} instance without sounds that takes no values ({@link SoundValueTaker#NONE}); it records nothing until
     * it is attached.
     */
    public StandardSoundEffects() {
        this(SoundValueTaker.NONE);
    }

    /**
     * Creates a {@link StandardSoundEffects} instance without sounds; it records nothing until it is attached.
     *
     * @param valueTaker takes the values of each sound when an animation raises it
     */
    public StandardSoundEffects(@NotNull SoundValueTaker valueTaker) {
        this.valueTaker = valueTaker;

        this.game = null;
        this.tick = NO_TICK;

        this.sources    = new Entity[INITIAL_CAPACITY];
        this.sounds     = new SoundType[INITIAL_CAPACITY];
        this.positionsX = new int[INITIAL_CAPACITY];
        this.positionsY = new int[INITIAL_CAPACITY];
        this.values     = new Object[INITIAL_CAPACITY];
        this.count      = 0;
    }

    /**
     * @return the tick whose sounds the effects hold
     */
    public int getTick() {
        return this.tick;
    }

    /**
     * @return the number of sounds held
     */
    @Override
    public int getCount() {
        return this.count;
    }

    /**
     * Returns the entity a held sound plays at.
     * <p>
     * Returns the animated entity that raised the sound: the effects hold no sound without a source.
     *
     * @param index the index of the sound, {@code 0} up to {@link #getCount()} minus one
     * @return the entity
     * @throws IndexOutOfBoundsException if no sound has the index
     */
    @Override
    public @NotNull Entity getSource(int index) {
        return requireHeld(this.sources[this.checkIndex(index)], index);
    }

    /**
     * Returns the sound type of a held sound.
     *
     * @param index the index of the sound, {@code 0} up to {@link #getCount()} minus one
     * @return the sound type
     * @throws IndexOutOfBoundsException if no sound has the index
     */
    @Override
    public @NotNull SoundType getSound(int index) {
        return requireHeld(this.sounds[this.checkIndex(index)], index);
    }

    /**
     * Returns the world x of a held sound in world units: the position its source had, {@code 0} for a source without position.
     *
     * @param index the index of the sound, {@code 0} up to {@link #getCount()} minus one
     * @return the world x
     * @throws IndexOutOfBoundsException if no sound has the index
     */
    @Override
    public int getX(int index) {
        return this.positionsX[this.checkIndex(index)];
    }

    /**
     * Returns the world y of a held sound in world units: the position its source had, {@code 0} for a source without position.
     *
     * @param index the index of the sound, {@code 0} up to {@link #getCount()} minus one
     * @return the world y
     * @throws IndexOutOfBoundsException if no sound has the index
     */
    @Override
    public int getY(int index) {
        return this.positionsY[this.checkIndex(index)];
    }

    /**
     * Returns the values the game took when it raised a held sound, such as a voice or a volume choice that depends on the state of that tick.
     * The sound player gets them with the sound ({@link SoundEffect#findValues}).
     * <p>
     * Returns what the value taker took when the sound was raised.
     *
     * @param index the index of the sound, {@code 0} up to {@link #getCount()} minus one
     * @return the values, or {@code null} for a sound without values
     * @throws IndexOutOfBoundsException if no sound has the index
     */
    @Override
    public @Nullable Object getValues(int index) {
        return this.values[this.checkIndex(index)];
    }


    /**
     * Resolves what the service uses from the game. The animation system calls it once, when it is attached, and the game calls it once, after
     * every system exists, for the sound effects it holds as its system ({@link SoundEffects#KEY}).
     * <p>
     * Takes the game whose ticks the recorded sounds belong to and drops every held sound.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
        this.game = game;

        this.clear();
    }

    /**
     * Plays a sound at an animated entity.
     * <p>
     * Records the sound with the entity, its position and the values the value taker takes now, after dropping the sounds of an earlier tick.
     *
     * @param animated the animated entity
     * @param sound    the sound type
     * @throws IllegalStateException if the effects are not attached
     */
    @Override
    public void playSound(@NotNull Animated animated, @NotNull SoundType sound) {
        Game attachedGame = this.game;

        if (attachedGame == null) {
            throw Exceptions.newIllegalStateException("The standard sound effects are not attached.");
        }

        int currentTick = attachedGame.getTick();

        if (currentTick != this.tick) {
            this.clear();

            this.tick = currentTick;
        }

        if (this.count == this.sources.length) {
            int capacity = this.count * 2;

            this.sources    = Arrays.copyOf(this.sources, capacity);
            this.sounds     = Arrays.copyOf(this.sounds, capacity);
            this.positionsX = Arrays.copyOf(this.positionsX, capacity);
            this.positionsY = Arrays.copyOf(this.positionsY, capacity);
            this.values     = Arrays.copyOf(this.values, capacity);
        }

        Entity source = animated.getEntity();
        boolean positioned = source instanceof PositionedEntity;

        this.sources[this.count]    = source;
        this.sounds[this.count]     = sound;
        this.positionsX[this.count] = positioned ? ((PositionedEntity) source).getPositionX() : 0;
        this.positionsY[this.count] = positioned ? ((PositionedEntity) source).getPositionY() : 0;
        this.values[this.count]     = this.valueTaker.takeValues(attachedGame, animated, sound);
        this.count++;
    }

    /**
     * Drops every held sound.
     */
    @Override
    public void clear() {
        Arrays.fill(this.sources, 0, this.count, null);
        Arrays.fill(this.sounds, 0, this.count, null);
        Arrays.fill(this.values, 0, this.count, null);

        this.count = 0;
    }

    private int checkIndex(int index) {
        if (index < 0 || index >= this.count) {
            throw Exceptions.newIndexOutOfBoundsException("No sound {0} of {1}.", index, this.count);
        }

        return index;
    }
}
