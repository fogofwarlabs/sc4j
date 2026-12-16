package org.fogofwarlabs.sc4j.engine.entity.pool;

import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.entity.EntityKind;
import org.jetbrains.annotations.NotNull;

/**
 * Holds one entity index per entity, naming a slot of the pool of a target kind, or a value the owner chooses for none. Unlike a reference
 * column ({@link EntityRefColumn}) it keeps no generation: a value names the slot, whatever entity the slot holds now. The owner resolves the
 * values through the target pool.
 * <p>
 * The column reads and writes as an {@link IntColumn}; its target kind lets {@link org.fogofwarlabs.sc4j.engine.game.Game#create} check that the
 * target pool's scope comes no later than the column's ({@link EntityLinkColumn}).
 */
public final class EntityIndexColumn extends IntColumn implements EntityLinkColumn {
    /**
     * Creates a {@link ColumnKey} instance of an entity index column.
     *
     * @param name         the column name, for diagnostics
     * @param target       the kind of the entities the values name
     * @param defaultValue the default value of every entity, the value for none
     * @param reset        what happens to the value when the slot is allocated again
     * @return the created {@link ColumnKey} instance
     */
    public static @NotNull ColumnKey<EntityIndexColumn> key(@NotNull String name, @NotNull EntityKind<?> target, int defaultValue,
                                                            @NotNull ColumnReset reset) {
        return ColumnKey.of(name, EntityIndexColumn.class, reset, (key, length) -> new EntityIndexColumn(key, target, defaultValue, length));
    }

    private final @NotNull EntityKind<?> target;

    private EntityIndexColumn(@NotNull ColumnKey<EntityIndexColumn> key, @NotNull EntityKind<?> target, int defaultValue, int length) {
        super(key, defaultValue, 1, length);

        this.target = target;
    }

    /**
     * @return the kind of the entities the values name
     */
    @Override
    public @NotNull EntityKind<?> getTarget() {
        return this.target;
    }


    /**
     * @return the column name and the target kind, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.getKey() + " -> " + this.target;
    }
}
