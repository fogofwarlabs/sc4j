package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.hook.HookComposition;
import org.fogofwarlabs.sc4j.engine.hook.HookList;
import org.fogofwarlabs.sc4j.engine.hook.HookPoint;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.player.PlayerSet;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.Arrays;

/**
 * Holds where each player of a game stands ({@link PlayerOutcome}) and whether the game is over. Rules decide about players ({@link #decide});
 * a player's outcome changes once, from {@link PlayerOutcome#PLAYING}, and the {@link #PLAYER_DECIDED} hooks hear each decision. The game is
 * over when every participant, a player of a non-neutral setup slot, is decided.
 * <p>
 * Determinism contract: a decision calls the hooks in registration order; the queries read the state only and allocate nothing. The outcome of
 * every player is mixed into the state hash and written to the snapshot in player order.
 */
public final class GameOutcome implements StateHashContributor, SnapshotContributor {
    /**
     * The point a player's outcome change is announced at ({@link HookComposition#EVERY_IN_ORDER}).
     */
    public static final @NotNull HookPoint<PlayerOutcomeHook> PLAYER_DECIDED = HookPoint.of("game.player-decided", PlayerOutcomeHook.class,
                                                                                            HookComposition.EVERY_IN_ORDER);

    /**
     * The outcomes by ordinal.
     */
    private static final @NotNull PlayerOutcome @NotNull [] OUTCOMES = PlayerOutcome.values();

    private final @NotNull PlayerSet participants;
    private final @NotNull HookList<PlayerOutcomeHook> hooks;

    private final int @NotNull [] outcomes;

    /**
     * Creates a {@link GameOutcome} instance with every player playing.
     *
     * @param participants the players whose outcome decides whether the game is over, sized to the player count of the game
     * @param hooks        the hooks of {@link #PLAYER_DECIDED}
     */
    @ApiStatus.Internal
    public GameOutcome(@NotNull PlayerSet participants, @NotNull HookList<PlayerOutcomeHook> hooks) {
        this.participants = participants;
        this.hooks        = hooks;

        this.outcomes = new int[participants.getPlayerCount()];

        Arrays.fill(this.outcomes, PlayerOutcome.PLAYING.ordinal());
    }

    /**
     * @return the players whose outcome decides whether the game is over: the players of the setup slots that are not neutral
     */
    public @NotNull PlayerSet getParticipants() {
        return this.participants;
    }

    /**
     * Returns where a player stands.
     *
     * @param player the player
     * @return the outcome
     * @throws IndexOutOfBoundsException if the player is not a player of the game
     */
    public @NotNull PlayerOutcome getOutcome(@NotNull Player player) {
        return OUTCOMES[this.outcomes[this.checkPlayer(player)]];
    }

    /**
     * Checks whether the game is over.
     *
     * @return {@code true} if every participant has an outcome other than {@link PlayerOutcome#PLAYING}, {@code false} otherwise
     */
    public boolean isGameOver() {
        for (int index = this.participants.findNextIndex(0); index >= 0; index = this.participants.findNextIndex(index + 1)) {
            if (this.outcomes[index] == PlayerOutcome.PLAYING.ordinal()) {
                return false;
            }
        }

        return true;
    }


    /**
     * Decides about a player and announces it to the {@link #PLAYER_DECIDED} hooks in registration order; a decided player keeps its outcome.
     *
     * @param player  the player
     * @param outcome the outcome, {@link PlayerOutcome#VICTORY}, {@link PlayerOutcome#DEFEAT} or {@link PlayerOutcome#DRAW}
     * @return {@code true} if the player was playing and is decided now, {@code false} if it was decided before
     * @throws IllegalArgumentException  if the outcome is {@link PlayerOutcome#PLAYING}
     * @throws IndexOutOfBoundsException if the player is not a player of the game
     */
    public boolean decide(@NotNull Player player, @NotNull PlayerOutcome outcome) {
        int index = this.checkPlayer(player);

        if (outcome == PlayerOutcome.PLAYING) {
            throw Exceptions.newIllegalArgumentException("A decision cannot make the player {0} play again.", player);
        }

        if (this.outcomes[index] != PlayerOutcome.PLAYING.ordinal()) {
            return false;
        }

        this.outcomes[index] = outcome.ordinal();

        for (int hookIndex = 0; hookIndex < this.hooks.size(); hookIndex++) {
            this.hooks.get(hookIndex).onOutcome(player, outcome);
        }

        return true;
    }

    /**
     * Mixes this part of the simulation state into the hash: the outcome of every player in player order.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        hash.mixArray(this.outcomes);
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes
     * only state that no other part's {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or getter reads, and writes the same
     * values on any thread. It never runs while the game runs a tick or while the same part writes its state for another capture. A part made of
     * other contributors answers for them too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that answers {@code false} is written
     * alone, after every part before it and before every part after it, as a single writer writes it.
     * <p>
     * Writing reads only this part's own state.
     *
     * @return {@code true}
     */
    @Override
    public boolean canCaptureConcurrently() {
        return true;
    }

    /**
     * Writes this part of the simulation state: the outcome of every player in player order.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInts(this.outcomes);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early, holds another number of players or names no outcome
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        reader.readInts(this.outcomes);

        for (int outcome : this.outcomes) {
            if (outcome < 0 || outcome >= OUTCOMES.length) {
                throw Exceptions.newIOException("The state snapshot names the player outcome {0}.", outcome);
            }
        }
    }

    private int checkPlayer(@NotNull Player player) {
        int index = player.getIndex();

        if (index < 0 || index >= this.outcomes.length) {
            throw Exceptions.newIndexOutOfBoundsException("No player {0}; the game has {1}.", index, this.outcomes.length);
        }

        return index;
    }
}
