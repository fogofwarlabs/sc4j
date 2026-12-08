package org.fogofwarlabs.sc4j.engine.animation.effect;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.animation.system.AnimationSystem;
import org.fogofwarlabs.sc4j.engine.content.type.SoundType;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickEffect;
import org.fogofwarlabs.sc4j.engine.simulation.TickEffects;
import org.fogofwarlabs.sc4j.engine.simulation.TickListener;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Plays the sounds the animations of each tick asked for ({@link SoundEffects}) through the tick effect journal of a simulation: each sound is
 * an effect keyed by its tick, its source entity, its sound type and its occurrence, the number of sounds of that type its source raised before
 * it in the tick. The sounds without a source share one fixed source key, so their occurrence counts the equal sounds without a source before
 * it. Two equal sounds of one source, or two equal sounds without a source, in one tick both play, as the tick raised both; a tick that a
 * rollback runs again names each sound by the same key whatever the other sources raise, so it plays no sound twice and cancels the sounds its
 * new run no longer has. The player gets each sound as a {@link SoundEffect}: its source entity or none, its position and the values the game
 * took when it raised it ({@link SoundEffects#getValues}). A client adds the listener to the simulation that runs its game
 * ({@code simulation.addTickListener(new SoundEffectListener(simulation.getEffects(), player))}); the sounds play at the journal's play step,
 * which the client calls after its ticks ({@link TickEffects#play()}). The sounds of a setup tick are submitted with the tick
 * {@link TickEffects#SETUP_TICK} and play at the next play step, for a listener added before the setup ticks.
 * <p>
 * The listener plays each sound through the player ({@link SoundPlayer#play}) and keeps the playback the player returns: when the new run of
 * the sound's tick no longer has the sound, the journal cancels it and the listener stops its playback if at least the minimum stopped
 * remainder of the sound is left ({@link #getMinimumStoppedRemainderNanos()}, {@value #DEFAULT_MINIMUM_STOPPED_REMAINDER_NANOS} nanoseconds
 * unless the listener is created with another). A shorter rest and a sound without playback finish.
 * <p>
 * The play step may come after later ticks: the position and the values are those of the sound's tick, while the source entity may by then be
 * freed and its slot taken by another entity, whose state a player that reads the source sees ({@link SoundPlayer}).
 * <p>
 * The sounds of a tick the client runs without presenting it, such as a tick of a muted seek or of a fast forward
 * ({@link TickEffects#setPresenting}), never play: the journal neither queues nor plays them, and the listener drops them after the tick as
 * after any tick, so presenting resumes without a burst of earlier sounds.
 * <p>
 * The listener takes the sound effects the game registers as its system ({@link SoundEffects#KEY}), or else the sound service of its
 * animation system ({@link AnimationSystem#findService}), so a game whose own animation interpreter raises its sounds uses this listener too. A
 * game that registers both registers one object, since the listener takes the sounds of one; it refuses a game whose two differ. A game with
 * neither plays nothing through it. The listener finds the sound effects of a game once and keeps them while the game stays the same.
 */
public final class SoundEffectListener implements TickListener {
    /**
     * The least time in nanoseconds a sound must still play for a cancel to stop it unless the listener is created with another: a quarter
     * second.
     */
    public static final long DEFAULT_MINIMUM_STOPPED_REMAINDER_NANOS = 250_000_000L;

    /**
     * The journal source of every sound without a source entity: no entity equals it.
     */
    private static final @NotNull Object NO_SOURCE = new Object();

    /**
     * Keys a later occurrence of a sound in its tick: the sound type with the index of the occurrence among the sounds of that type its source
     * raised in the tick, which counts the equal sounds before it. The first occurrence uses the sound type itself, so the usual sound allocates
     * no key; a sound type never equals an occurrence, so the keys stay apart.
     */
    private static final class Occurrence {
        /**
         * The odd multiplier of the hash code.
         */
        private static final int HASH_MULTIPLIER = 31;

        private final @NotNull SoundType sound;
        private final int index;

        private Occurrence(@NotNull SoundType sound, int index) {
            this.sound = sound;
            this.index = index;
        }

        /**
         * @param other the object to compare with
         * @return {@code true} if the other object is an occurrence of the same sound type and index, {@code false} otherwise
         */
        @Override
        public boolean equals(@Nullable Object other) {
            return other instanceof Occurrence occurrence && occurrence.sound == this.sound && occurrence.index == this.index;
        }

        /**
         * @return the hash of the sound type and the index
         */
        @Override
        public int hashCode() {
            return HASH_MULTIPLIER * this.sound.hashCode() + this.index;
        }
    }

    /**
     * Plays one sound of a tick through the player and takes it back through the playback the player returned.
     */
    private static final class SoundTickEffect implements TickEffect {
        private final @NotNull SoundPlayer player;
        private final @NotNull SoundEffect effect;
        private final long minimumStoppedRemainderNanos;

        private @Nullable SoundPlayback playback;

        private SoundTickEffect(@NotNull SoundPlayer player, @NotNull SoundEffect effect, long minimumStoppedRemainderNanos) {
            this.player                       = player;
            this.effect                       = effect;
            this.minimumStoppedRemainderNanos = minimumStoppedRemainderNanos;

            this.playback = null;
        }

        /**
         * Plays the effect.
         * <p>
         * Plays the sound through the player and keeps its playback.
         */
        @Override
        public void play() {
            this.playback = this.player.play(this.effect);
        }

        /**
         * Cancels the effect after a rollback removed it from its tick, where it can still be taken back (a long sound that still plays).
         * <p>
         * Stops the playback the player returned if at least the minimum stopped remainder of the sound is left; a shorter rest and a sound
         * without playback finish.
         */
        @Override
        public void cancel() {
            SoundPlayback started = this.playback;

            if (started != null && started.getRemainingNanos() >= this.minimumStoppedRemainderNanos) {
                started.stop();
            }
        }
    }


    /**
     * Finds the sound effects of a game: those it registers as its system, or else the sound service of its animation system.
     *
     * @param game the game
     * @return the sound effects, or {@code null} if the game has none
     * @throws IllegalStateException if the game registers different sound effects as its system and as the sound service of its animation system
     */
    private static @Nullable SoundEffects findSounds(@NotNull Game game) {
        SoundEffects registered = game.findSystem(SoundEffects.KEY);
        AnimationSystem animation = game.findSystem(AnimationSystem.KEY);
        SoundEffects service = animation != null ? animation.findService(SoundEffects.class) : null;

        if (registered != null && service != null && registered != service) {
            throw Exceptions.newIllegalStateException("The game's sound effects system is not its animation system's sound service.");
        }

        return registered != null ? registered : service;
    }

    /**
     * Counts the held sounds before a sound that have its source and its sound type; the sounds without a source count as one source.
     *
     * @param sounds the held sounds
     * @param index  the index of the sound
     * @param source the source entity of the sound, or {@code null} for a sound without a source
     * @param sound  the sound type of the sound
     * @return the number of equal sounds of the same source before it
     */
    private static int countEarlierEqualSounds(@NotNull SoundEffects sounds, int index, @Nullable Entity source, @NotNull SoundType sound) {
        int count = 0;

        for (int earlier = 0; earlier < index; earlier++) {
            if (sounds.getSound(earlier) == sound && Objects.equals(sounds.getSource(earlier), source)) {
                count++;
            }
        }

        return count;
    }


    private final @NotNull TickEffects journal;
    private final @NotNull SoundPlayer player;
    private final long minimumStoppedRemainderNanos;

    private @Nullable Game game;
    private @Nullable SoundEffects sounds;

    /**
     * Creates a {@link SoundEffectListener} instance that stops a cancelled sound with at least
     * {@value #DEFAULT_MINIMUM_STOPPED_REMAINDER_NANOS} nanoseconds left.
     *
     * @param journal the tick effect journal of the simulation
     * @param player  plays a sound on the client
     */
    public SoundEffectListener(@NotNull TickEffects journal, @NotNull SoundPlayer player) {
        this(journal, player, DEFAULT_MINIMUM_STOPPED_REMAINDER_NANOS);
    }

    /**
     * Creates a {@link SoundEffectListener} instance.
     *
     * @param journal                      the tick effect journal of the simulation
     * @param player                       plays a sound on the client
     * @param minimumStoppedRemainderNanos the least time in nanoseconds a cancelled sound must still play to be stopped, {@code 0} or more
     * @throws IllegalArgumentException if the time is negative
     */
    public SoundEffectListener(@NotNull TickEffects journal, @NotNull SoundPlayer player, long minimumStoppedRemainderNanos) {
        if (minimumStoppedRemainderNanos < 0L) {
            throw Exceptions.newIllegalArgumentException("Invalid minimum stopped remainder: {0} ns", minimumStoppedRemainderNanos);
        }

        this.journal                      = journal;
        this.player                       = player;
        this.minimumStoppedRemainderNanos = minimumStoppedRemainderNanos;

        this.game   = null;
        this.sounds = null;
    }

    /**
     * @return the least time in nanoseconds a sound must still play for a cancel after a rollback to stop it
     */
    public long getMinimumStoppedRemainderNanos() {
        return this.minimumStoppedRemainderNanos;
    }


    /**
     * Called after a setup tick ran, before the first tick ({@link Simulation#setupTick}). A setup tick runs once and never again: the effects
     * it raised are final, and a listener submits them with the tick {@link TickEffects#SETUP_TICK}.
     * <p>
     * Submits every sound of the setup tick to the journal and drops them.
     * <p>
     * A client that adds the listener after the game's setup ticks ran, such as one that gets the simulation from a start factory, calls it once
     * with the game: the sounds those ticks left held are then submitted with the tick {@link TickEffects#SETUP_TICK} and play at the next play
     * step.
     *
     * @param game the game in its state after the setup tick
     * @throws IllegalStateException if the game registers different sound effects as its system and as the sound service of its animation system
     */
    @Override
    public void onSetupTick(@NotNull Game game) {
        this.submitSounds(game, TickEffects.SETUP_TICK);
    }

    /**
     * Called after a tick ran, for the first time or again after a restore.
     * <p>
     * Submits every sound of the tick to the journal and drops them.
     *
     * @param game the game in its state after the tick
     * @param tick the tick, {@code 0} for the first
     * @throws IllegalStateException if the game registers different sound effects as its system and as the sound service of its animation system
     */
    @Override
    public void onTick(@NotNull Game game, int tick) {
        this.submitSounds(game, tick);
    }

    /**
     * Called after the game was restored to its state before a tick, which runs next: state derived from the later ticks is stale. The game's
     * systems rebuilt their local state already.
     * <p>
     * Drops the sounds of the run the restore discarded.
     *
     * @param game the game in its restored state
     * @param tick the tick that runs next
     * @throws IllegalStateException if the game registers different sound effects as its system and as the sound service of its animation system
     */
    @Override
    public void onRestore(@NotNull Game game, int tick) {
        SoundEffects gameSounds = this.findSoundsOf(game);

        if (gameSounds != null) {
            gameSounds.clear();
        }
    }

    /**
     * Submits every sound the game holds to the journal with a tick, keyed by its source, or the fixed key of the sounds without a source, and
     * its occurrence, and drops them.
     *
     * @param game the game
     * @param tick the tick of the sounds, {@link TickEffects#SETUP_TICK} for the sounds of a setup tick
     */
    private void submitSounds(@NotNull Game game, int tick) {
        SoundEffects gameSounds = this.findSoundsOf(game);

        if (gameSounds == null) {
            return;
        }

        for (int index = 0; index < gameSounds.getCount(); index++) {
            Entity source = gameSounds.getSource(index);
            SoundType sound = gameSounds.getSound(index);
            SoundEffect effect = new SoundEffect(source, sound, gameSounds.getX(index), gameSounds.getY(index), gameSounds.getValues(index));
            int occurrence = countEarlierEqualSounds(gameSounds, index, source, sound);
            Object sourceKey = source != null ? source : NO_SOURCE;
            Object kind = occurrence == 0 ? sound : new Occurrence(sound, occurrence);

            this.journal.submit(tick, sourceKey, kind, new SoundTickEffect(this.player, effect, this.minimumStoppedRemainderNanos));
        }

        gameSounds.clear();
    }

    private @Nullable SoundEffects findSoundsOf(@NotNull Game game) {
        if (this.game != game) {
            this.game   = game;
            this.sounds = findSounds(game);
        }

        return this.sounds;
    }
}
