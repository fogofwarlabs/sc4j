package org.fogofwarlabs.sc4j.engine.content.table;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.type.ContentKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.List;

/**
 * Holds the content tables of one game: the type table and the player table of every kind, created from the content definition when the game is
 * created. The rules of the content (stat modifiers, damage layers) are not per-game values; they belong to the definition
 * ({@link ContentDefinition#getRules()}).
 * <p>
 * Determinism contract: the tables are created in the kind order of the definition ({@link ContentDefinition#getKinds()}), the type tables of
 * every kind and then the player tables of every kind; {@link #contributeStateHash} mixes them and the snapshot holds them in the same order.
 * An empty content mixes nothing.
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
     * Returns the type table of a kind. A system resolves the tables and columns it reads once, when it is attached.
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
     * Returns the player table of a kind. A system resolves the tables and columns it reads once, when it is attached.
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
     * Mixes the tables into the hash in the order of the class description.
     *
     * @param hash the hash being computed
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash) {
        for (TypeTable<?> table : this.tables) {
            table.contributeStateHash(hash);
        }

        for (PlayerTable<?> table : this.playerTables) {
            table.contributeStateHash(hash);
        }
    }

    /**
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
     * Reads the tables back in the order of the class description, replacing the current values.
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
