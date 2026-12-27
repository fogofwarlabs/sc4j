package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.event.EventChannel;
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
import java.util.List;

/**
 * Holds how the players of a game treat each other: the relation of each player to each other player ({@link PlayerRelation}) and whether a
 * player shares its vision with another. Relations are directed. A player is always its own ally and always shares its vision with itself.
 * {@link Game#create} sets the relations from the teams of the setup; rules may change them during the game. Each change of a pair is announced
 * ({@link PlayerRelationChangedEvent}); setting the value a pair already has announces nothing.
 * <p>
 * Determinism contract: a change publishes its event after the state changed; the queries read the state only and allocate nothing; the sets
 * of {@link #getAllies}, {@link #getEnemies} and {@link #getVisionRecipients} are kept per player and replaced only when a change touches them.
 * The relations and the shared vision of every ordered pair are mixed into the state hash and written to the snapshot in player order.
 */
public final class PlayerRelations implements StateHashContributor, SnapshotContributor {
    /**
     * The relations by ordinal.
     */
    private static final @NotNull PlayerRelation @NotNull [] RELATIONS = PlayerRelation.values();

    /**
     * The value of a pair in the vision array whose first player shares its vision with the second.
     */
    private static final int SHARED = 1;

    private final @NotNull Player @NotNull [] players;
    private final @NotNull EventChannel<PlayerRelationChangedEvent> changed;

    private final int @NotNull [] relations;
    private final int @NotNull [] vision;

    private final @NotNull PlayerSet @NotNull [] allies;
    private final @NotNull PlayerSet @NotNull [] enemies;
    private final @NotNull PlayerSet @NotNull [] visionRecipients;

    /**
     * Creates a {@link PlayerRelations} instance for the players of a game, with every pair of players neutral and without shared vision.
     *
     * @param players the players of the game, in slot index order
     * @param changed the channel of {@link PlayerRelationChangedEvent} of the game
     * @throws IllegalArgumentException if a player's slot index is not its position in the list
     */
    @ApiStatus.Internal
    public PlayerRelations(@NotNull List<@NotNull Player> players, @NotNull EventChannel<PlayerRelationChangedEvent> changed) {
        int count = players.size();

        this.players = players.toArray(new Player[0]);
        this.changed = changed;

        this.relations = new int[count * count];
        this.vision    = new int[count * count];

        this.allies           = new PlayerSet[count];
        this.enemies          = new PlayerSet[count];
        this.visionRecipients = new PlayerSet[count];

        for (int index = 0; index < count; index++) {
            if (this.players[index].getIndex() != index) {
                throw Exceptions.newIllegalArgumentException("The player {0} is at position {1}.", this.players[index], index);
            }

            for (int other = 0; other < count; other++) {
                this.relations[index * count + other] = PlayerRelation.NEUTRAL.ordinal();
            }

            this.relations[index * count + index] = PlayerRelation.ALLY.ordinal();
            this.vision[index * count + index]    = SHARED;

            this.allies[index]           = PlayerSet.of(count, this.players[index]);
            this.enemies[index]          = PlayerSet.none(count);
            this.visionRecipients[index] = this.allies[index];
        }
    }

    /**
     * @return the number of players
     */
    public int getPlayerCount() {
        return this.players.length;
    }

    /**
     * Returns how a player treats another player.
     *
     * @param player      the player
     * @param otherPlayer the other player
     * @return the relation, {@link PlayerRelation#ALLY} for the player itself
     * @throws IndexOutOfBoundsException if a player is not a player of the game
     */
    public @NotNull PlayerRelation getRelation(@NotNull Player player, @NotNull Player otherPlayer) {
        return RELATIONS[this.relations[this.getPairIndex(player, otherPlayer)]];
    }

    /**
     * Sets how a player treats another player and announces a change ({@link PlayerRelationChangedEvent}); the other player's relation to the
     * player is not changed.
     *
     * @param player      the player
     * @param otherPlayer the other player
     * @param relation    the relation
     * @throws IllegalArgumentException  if both players are the same player
     * @throws IndexOutOfBoundsException if a player is not a player of the game
     */
    public void setRelation(@NotNull Player player, @NotNull Player otherPlayer, @NotNull PlayerRelation relation) {
        int pair = this.getPairIndex(player, otherPlayer);

        if (player == otherPlayer) {
            throw Exceptions.newIllegalArgumentException("The relation of the player {0} to itself cannot change.", player);
        }

        if (this.relations[pair] == relation.ordinal()) {
            return;
        }

        this.relations[pair] = relation.ordinal();

        this.refreshRelations(player.getIndex());
        this.announceChange(player, otherPlayer, pair);
    }

    /**
     * Checks whether a player treats another player as an ally.
     *
     * @param player      the player
     * @param otherPlayer the other player
     * @return {@code true} if the relation is {@link PlayerRelation#ALLY} or both are the same player, {@code false} otherwise
     * @throws IndexOutOfBoundsException if a player is not a player of the game
     */
    public boolean isAlly(@NotNull Player player, @NotNull Player otherPlayer) {
        return this.relations[this.getPairIndex(player, otherPlayer)] == PlayerRelation.ALLY.ordinal();
    }

    /**
     * Checks whether a player treats another player as an enemy.
     *
     * @param player      the player
     * @param otherPlayer the other player
     * @return {@code true} if the relation is {@link PlayerRelation#ENEMY}, {@code false} otherwise
     * @throws IndexOutOfBoundsException if a player is not a player of the game
     */
    public boolean isEnemy(@NotNull Player player, @NotNull Player otherPlayer) {
        return this.relations[this.getPairIndex(player, otherPlayer)] == PlayerRelation.ENEMY.ordinal();
    }

    /**
     * Checks whether a player shares its vision with another player: what the player's units see, the other player sees too.
     *
     * @param player      the player
     * @param otherPlayer the other player
     * @return {@code true} if the player shares its vision with the other player or both are the same player, {@code false} otherwise
     * @throws IndexOutOfBoundsException if a player is not a player of the game
     */
    public boolean sharesVision(@NotNull Player player, @NotNull Player otherPlayer) {
        return this.vision[this.getPairIndex(player, otherPlayer)] == SHARED;
    }

    /**
     * Sets whether a player shares its vision with another player and announces a change ({@link PlayerRelationChangedEvent}); the other
     * player's vision is not changed.
     *
     * @param player      the player
     * @param otherPlayer the other player
     * @param shared      whether the player shares its vision with the other player
     * @throws IllegalArgumentException  if both players are the same player
     * @throws IndexOutOfBoundsException if a player is not a player of the game
     */
    public void setSharedVision(@NotNull Player player, @NotNull Player otherPlayer, boolean shared) {
        int pair = this.getPairIndex(player, otherPlayer);

        if (player == otherPlayer) {
            throw Exceptions.newIllegalArgumentException("The player {0} always shares its vision with itself.", player);
        }

        int value = shared ? SHARED : 0;

        if (this.vision[pair] == value) {
            return;
        }

        this.vision[pair] = value;

        this.refreshVision(player.getIndex());
        this.announceChange(player, otherPlayer, pair);
    }

    /**
     * Returns the players a player treats as allies.
     *
     * @param player the player
     * @return the allies, the player included
     * @throws IndexOutOfBoundsException if the player is not a player of the game
     */
    public @NotNull PlayerSet getAllies(@NotNull Player player) {
        return this.allies[this.checkPlayer(player)];
    }

    /**
     * Returns the players a player treats as enemies.
     *
     * @param player the player
     * @return the enemies
     * @throws IndexOutOfBoundsException if the player is not a player of the game
     */
    public @NotNull PlayerSet getEnemies(@NotNull Player player) {
        return this.enemies[this.checkPlayer(player)];
    }

    /**
     * Returns the players a player shares its vision with.
     *
     * @param player the player
     * @return the players that see what the player sees, the player included
     * @throws IndexOutOfBoundsException if the player is not a player of the game
     */
    public @NotNull PlayerSet getVisionRecipients(@NotNull Player player) {
        return this.visionRecipients[this.checkPlayer(player)];
    }


    /**
     * Mixes this part of the simulation state into the hash: the relation and the shared vision of every ordered pair of players.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        hash.mixArray(this.relations);
        hash.mixArray(this.vision);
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
     * Writes this part of the simulation state: the relation and the shared vision of every ordered pair of players.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInts(this.relations);
        writer.writeInts(this.vision);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early, holds another number of values or names no relation
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        reader.readInts(this.relations);
        reader.readInts(this.vision);

        for (int relation : this.relations) {
            if (relation < 0 || relation >= RELATIONS.length) {
                throw Exceptions.newIOException("The state snapshot names the player relation {0}.", relation);
            }
        }

        for (int index = 0; index < this.players.length; index++) {
            this.refreshRelations(index);
            this.refreshVision(index);
        }
    }

    private int checkPlayer(@NotNull Player player) {
        int index = player.getIndex();

        if (index < 0 || index >= this.players.length || this.players[index] != player) {
            throw Exceptions.newIndexOutOfBoundsException("The player {0} is not one of the {1} players of the game.", player, this.players.length);
        }

        return index;
    }

    private int getPairIndex(@NotNull Player player, @NotNull Player otherPlayer) {
        return this.checkPlayer(player) * this.players.length + this.checkPlayer(otherPlayer);
    }

    /**
     * Publishes the relation and the shared vision of a changed pair if the event is listened.
     */
    private void announceChange(@NotNull Player player, @NotNull Player otherPlayer, int pair) {
        EventChannel<PlayerRelationChangedEvent> channel = this.changed;

        if (channel.isListened()) {
            PlayerRelationChangedEvent event = channel.prepare();

            event.set(player, otherPlayer, RELATIONS[this.relations[pair]], this.vision[pair] == SHARED);
            channel.publish(event);
        }
    }

    /**
     * Replaces the ally and enemy sets of a player if they differ from the player's relations.
     */
    private void refreshRelations(int index) {
        if (!this.matches(this.allies[index], this.relations, index, PlayerRelation.ALLY.ordinal())) {
            this.allies[index] = this.createSet(this.relations, index, PlayerRelation.ALLY.ordinal());
        }

        if (!this.matches(this.enemies[index], this.relations, index, PlayerRelation.ENEMY.ordinal())) {
            this.enemies[index] = this.createSet(this.relations, index, PlayerRelation.ENEMY.ordinal());
        }
    }

    /**
     * Replaces the vision recipient set of a player if it differs from the player's shared vision.
     */
    private void refreshVision(int index) {
        if (!this.matches(this.visionRecipients[index], this.vision, index, SHARED)) {
            this.visionRecipients[index] = this.createSet(this.vision, index, SHARED);
        }
    }

    private boolean matches(@NotNull PlayerSet set, int @NotNull [] values, int index, int value) {
        for (int other = 0; other < this.players.length; other++) {
            if (set.contains(this.players[other]) != (values[index * this.players.length + other] == value)) {
                return false;
            }
        }

        return true;
    }

    private @NotNull PlayerSet createSet(int @NotNull [] values, int index, int value) {
        PlayerSet created = PlayerSet.none(this.players.length);

        for (int other = 0; other < this.players.length; other++) {
            if (values[index * this.players.length + other] == value) {
                created = created.with(this.players[other]);
            }
        }

        return created;
    }
}
