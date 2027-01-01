package org.fogofwarlabs.sc4j.engine.game.system;

import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.entity.EntityKind;
import org.jetbrains.annotations.NotNull;

/**
 * Receives the columns the systems of a new game declare ({@link GameSystem#declareColumns}): the per-entity state each system keeps, which
 * the game creates in the pool of the kind, hashes and snapshots with it.
 */
public interface ColumnRegistrar {
    /**
     * @return the content of the new game, for a system whose columns depend on it (such as one column per weapon mount)
     */
    @NotNull ContentDefinition getContentDefinition();

    /**
     * @return the number of players of the game, for a column with values per player
     */
    int getPlayerCount();

    /**
     * Checks whether the game definition registers an entity kind.
     *
     * @param kind the entity kind
     * @return {@code true} if the game has a pool of the kind, {@code false} otherwise
     */
    boolean hasKind(@NotNull EntityKind<?> kind);


    /**
     * Declares a column of an entity kind; the pool creates its columns in declaration order.
     *
     * @param kind the entity kind
     * @param key  the column key
     * @throws IllegalArgumentException if the kind is not registered or the key is already declared for the kind
     */
    void addColumn(@NotNull EntityKind<?> kind, @NotNull ColumnKey<?> key);
}
