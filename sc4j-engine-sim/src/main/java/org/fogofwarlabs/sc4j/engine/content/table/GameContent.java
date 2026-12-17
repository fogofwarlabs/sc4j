package org.fogofwarlabs.sc4j.engine.content.table;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.type.ContentKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.List;

/**
 * Holds the content tables of one game: the type table and the player table of every kind, created from the content definition.
 * <p>
 * The tables follow the kind order of the definition ({@link ContentDefinition#getKinds()}), the type tables of every kind first and then the
 * player tables; {@link #contributeStateHash} and the snapshot use the same order. An empty content mixes nothing. The shared state hash leaves
 * the {@link StateScope#MACHINE} columns of the tables out ({@link PropertyTable#contributeStateHash}).
 */
public final class GameContent implements StateHashContributor, SnapshotContributor {
    /**
     * Creates a {@link GameContent} instance: every table from the definitions, in the order of the class description.
     *
     * @param definition  the content definition
     * @param playerCount the number of players of the player tables
     * @return the created {@link GameContent} instance
     * @throws IllegalArgumentException if the player count is negative or a definition refers to a type that is not registered in the content
     */
    public static @NotNull GameContent create(@NotNull ContentDefinition definition, int playerCount) {
        if (playerCount < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid player count: {0}", playerCount);
        }

        return new GameContent(definition, playerCount);
    }


    private final @NotNull ContentDefinition definition;

    private final @NotNull TypeTable<?> @NotNull [] tables;
    private final @NotNull PlayerTable<?> @NotNull [] playerTables;

    private GameContent(@NotNull ContentDefinition definition, int playerCount) {
        List<ContentKind<?>> kinds = definition.getKinds();

        this.definition = definition;

        this.tables       = new TypeTable<?>[kinds.size()];
        this.playerTables = new PlayerTable<?>[kinds.size()];

        for (int index = 0; index < kinds.size(); index++) {
            this.tables[index] = new TypeTable<>(definition, kinds.get(index));
        }

        for (int index = 0; index < kinds.size(); index++) {
            this.playerTables[index] = new PlayerTable<>(definition, kinds.get(index), playerCount);
        }
    }

    /**
     * @return the content definition the tables were created from
     */
    public @NotNull ContentDefinition getDefinition() {
        return this.definition;
    }

    /**
     * Returns the type table of a kind.
     *
     * @param <T>  the identity type
     * @param kind the kind
     * @return the type table
     * @throws IllegalArgumentException if the kind is not registered in the content
     */
    @SuppressWarnings("unchecked")
    public <T extends ContentType> @NotNull TypeTable<T> getTable(@NotNull ContentKind<T> kind) {
        for (TypeTable<?> table : this.tables) {
            if (table.getKind() == kind) {
                // The table of a kind holds the types of the kind.
                return (TypeTable<T>) table;
            }
        }

        throw Exceptions.newIllegalArgumentException("The content has no kind {0}.", kind);
    }

    /**
     * Returns the player table of a kind.
     *
     * @param <T>  the identity type
     * @param kind the kind
     * @return the player table
     * @throws IllegalArgumentException if the kind is not registered in the content
     */
    @SuppressWarnings("unchecked")
    public <T extends ContentType> @NotNull PlayerTable<T> getPlayerTable(@NotNull ContentKind<T> kind) {
        for (PlayerTable<?> table : this.playerTables) {
            if (table.getKind() == kind) {
                // The table of a kind holds the types of the kind.
                return (PlayerTable<T>) table;
            }
        }

        throw Exceptions.newIllegalArgumentException("The content has no kind {0}.", kind);
    }


    /**
     * Mixes this part of the simulation state into the hash, as the pass of a scope holds it.
     * <p>
     * Mixes the tables in the order of the class description, each as the pass holds it ({@link PropertyTable#contributeStateHash}). Allocates
     * nothing.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        for (TypeTable<?> table : this.tables) {
            table.contributeStateHash(hash, scope);
        }

        for (PlayerTable<?> table : this.playerTables) {
            table.contributeStateHash(hash, scope);
        }
    }

    /**
     * Checks whether this part holds state its shared pass leaves out. The game asks its content, pools and systems once, after its systems are
     * attached ({@link Game#hasMachineState()}). A part made of other contributors answers for them too.
     * <p>
     * Checks every type table and player table for a {@link StateScope#MACHINE} column ({@link PropertyTable#hasMachineState()}).
     *
     * @return {@code true} if a table has a machine column, {@code false} otherwise
     */
    @Override
    public boolean hasMachineState() {
        for (TypeTable<?> table : this.tables) {
            if (table.hasMachineState()) {
                return true;
            }
        }

        for (PlayerTable<?> table : this.playerTables) {
            if (table.hasMachineState()) {
                return true;
            }
        }

        return false;
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes
     * only state that no other part's {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or getter reads, and writes the same
     * values on any thread. It never runs while the game runs a tick or while the same part writes its state for another capture. A part made of
     * other contributors answers for them too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that answers {@code false} is written
     * alone, after every part before it and before every part after it, as a single writer writes it.
     * <p>
     * Every type table and player table must be ready.
     *
     * @return {@code true} if this part can write its state concurrently with other parts, {@code false} otherwise
     */
    @Override
    public boolean canCaptureConcurrently() {
        for (TypeTable<?> table : this.tables) {
            if (!table.canCaptureConcurrently()) {
                return false;
            }
        }

        for (PlayerTable<?> table : this.playerTables) {
            if (!table.canCaptureConcurrently()) {
                return false;
            }
        }

        return true;
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes the tables in the order of the class description.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        for (TypeTable<?> table : this.tables) {
            table.writeSnapshot(writer);
        }

        for (PlayerTable<?> table : this.playerTables) {
            table.writeSnapshot(writer);
        }
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     * <p>
     * Reads the tables in the order of the class description.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or a table holds other rows or columns
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        for (TypeTable<?> table : this.tables) {
            table.readSnapshot(reader);
        }

        for (PlayerTable<?> table : this.playerTables) {
            table.readSnapshot(reader);
        }
    }
}
