package org.fogofwarlabs.sc4j.engine.column;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

/**
 * Identifies one column and creates its storage. The owner declares each key once, as a constant, and declares it for an entity kind (a
 * system in its column declaration, a mod in its game definition); keys compare by identity.
 * <p>
 * A column holds state the machines of a game share, unless its key is local ({@link #toLocal()}): a local column holds one value of this
 * machine's own per entity beside the shared state, which a pool leaves out of its state hash and its state snapshot ({@link ColumnTable}).
 *
 * @param <C> the column type
 */
public final class ColumnKey<C extends Column> {
    /**
     * Creates the column of a key for one pool or one content table.
     *
     * @param <C> the column type
     */
    @FunctionalInterface
    public interface ColumnCreator<C extends Column> {
        /**
         * Creates the column.
         *
         * @param key    the key
         * @param length the number of entries, the pool capacity plus one, or the value count of a content table column
         * @return the created column
         */
        @NotNull C create(@NotNull ColumnKey<C> key, int length);
    }

    /**
     * Creates a {@link ColumnKey} instance of a column family of a mod.
     *
     * @param <C>        the column type
     * @param name       the column name, for diagnostics
     * @param columnType the column type
     * @param reset      what happens to the value when the slot is allocated again
     * @param creator    creates the column of a pool or a content table
     * @return the created {@link ColumnKey} instance
     */
    public static <C extends Column> @NotNull ColumnKey<C> of(@NotNull String name, @NotNull Class<C> columnType, @NotNull ColumnReset reset,
                                                              @NotNull ColumnCreator<C> creator) {
        return new ColumnKey<>(name, columnType, reset, creator, false);
    }

    /**
     * Creates a {@link ColumnKey} instance of an {@code int} column.
     *
     * @param name         the column name, for diagnostics
     * @param defaultValue the default value of every entity
     * @param reset        what happens to the value when the slot is allocated again
     * @return the created {@link ColumnKey} instance
     */
    public static @NotNull ColumnKey<IntColumn> ofInt(@NotNull String name, int defaultValue, @NotNull ColumnReset reset) {
        return new ColumnKey<>(name, IntColumn.class, reset, (key, length) -> new IntColumn(key, defaultValue, 1, length), false);
    }

    /**
     * Creates a {@link ColumnKey} instance of an {@code int} column with a fixed number of values per entity.
     *
     * @param name         the column name, for diagnostics
     * @param width        the number of values per entity, at least {@code 1}
     * @param defaultValue the default value of every value
     * @param reset        what happens to the values when the slot is allocated again
     * @return the created {@link ColumnKey} instance
     * @throws IllegalArgumentException if the width is below {@code 1}
     */
    public static @NotNull ColumnKey<IntColumn> ofInts(@NotNull String name, int width, int defaultValue, @NotNull ColumnReset reset) {
        if (width < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid width of the column {0}: {1}", name, width);
        }

        return new ColumnKey<>(name, IntColumn.class, reset, (key, length) -> new IntColumn(key, defaultValue, width, length), false);
    }

    /**
     * Creates a {@link ColumnKey} instance of a {@code byte} column.
     *
     * @param name         the column name, for diagnostics
     * @param defaultValue the default value of every entity
     * @param reset        what happens to the value when the slot is allocated again
     * @return the created {@link ColumnKey} instance
     */
    public static @NotNull ColumnKey<ByteColumn> ofByte(@NotNull String name, byte defaultValue, @NotNull ColumnReset reset) {
        return new ColumnKey<>(name, ByteColumn.class, reset, (key, length) -> new ByteColumn(key, defaultValue, length), false);
    }

    /**
     * Creates a {@link ColumnKey} instance of a {@code boolean} column.
     *
     * @param name         the column name, for diagnostics
     * @param defaultValue the default value of every entity
     * @param reset        what happens to the value when the slot is allocated again
     * @return the created {@link ColumnKey} instance
     */
    public static @NotNull ColumnKey<BooleanColumn> ofBoolean(@NotNull String name, boolean defaultValue, @NotNull ColumnReset reset) {
        return new ColumnKey<>(name, BooleanColumn.class, reset, (key, length) -> new BooleanColumn(key, defaultValue, length), false);
    }

    /**
     * Creates a {@link ColumnKey} instance of a column of immutable value objects.
     *
     * @param <V>          the value type, immutable
     * @param name         the column name, for diagnostics
     * @param defaultValue the default value of every entity
     * @param codec        mixes the values into the state hash and writes them to the state snapshot and back
     * @param reset        what happens to the value when the slot is allocated again
     * @return the created {@link ColumnKey} instance
     */
    @SuppressWarnings("unchecked")
    public static <V> @NotNull ColumnKey<ValueColumn<V>> ofValue(@NotNull String name, @NotNull V defaultValue, @NotNull ValueCodec<V> codec,
                                                                 @NotNull ColumnReset reset) {
        // Every value column is a ValueColumn; the class object has no value type.
        Class<ValueColumn<V>> columnType = (Class<ValueColumn<V>>) (Class<?>) ValueColumn.class;

        return new ColumnKey<>(name, columnType, reset, (key, length) -> new ValueColumn<>(key, defaultValue, codec, length), false);
    }

    private final @NotNull String name;
    private final @NotNull Class<C> columnType;
    private final @NotNull ColumnReset reset;
    private final @NotNull ColumnCreator<C> creator;

    private final boolean local;
    private final @NotNull ColumnKey<C> localKey;

    private ColumnKey(@NotNull String name, @NotNull Class<C> columnType, @NotNull ColumnReset reset, @NotNull ColumnCreator<C> creator,
                      boolean local) {
        this.name       = name;
        this.columnType = columnType;
        this.reset      = reset;
        this.creator    = creator;

        this.local    = local;
        this.localKey = local ? this : new ColumnKey<>(name, columnType, reset, creator, true);
    }

    /**
     * @return the column name, for diagnostics
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the column type
     */
    public @NotNull Class<C> getColumnType() {
        return this.columnType;
    }

    /**
     * @return what happens to the value when the slot is allocated again
     */
    public @NotNull ColumnReset getReset() {
        return this.reset;
    }

    /**
     * @return {@code true} if the column holds this machine's own values, which a pool leaves out of its state hash and its state snapshot ({@link #toLocal()}), {@code false} if the machines share them
     */
    public boolean isLocal() {
        return this.local;
    }


    /**
     * Returns the local key of this key: the key of a column with the name, the column type, the reset and the creator of this key that holds
     * one value of this machine's own per entity beside the shared state, such as a mark of the local person's view on a shared unit. A pool
     * leaves a local column out of its state hash and its state snapshot, and a read of a snapshot leaves its values as they are
     * ({@link ColumnTable}), so machines whose local values differ stay in sync. A local reference column of a shared pool may refer to the
     * entities of a local pool. A content table treats every column as shared.
     * <p>
     * A key creates its local key once, together with itself: every call returns the same instance, which is another key than this one. The
     * owner declares the local key as a constant of its own, as any key: {@code ColumnKey.ofInt(name, 0, ColumnReset.ON_ALLOCATE).toLocal()}.
     *
     * @return the local key of this key, this key if it is local already
     */
    public @NotNull ColumnKey<C> toLocal() {
        return this.localKey;
    }

    /**
     * Creates the column of this key for one pool or one content table, every value at the default.
     *
     * @param length the number of values, the pool capacity plus one, or the value count of a content table column
     * @return the created column
     */
    public @NotNull C createColumn(int length) {
        return this.creator.create(this, length);
    }

    /**
     * @return the column name and type, and whether it is local, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.name + " (" + this.columnType.getSimpleName() + (this.local ? ", local)" : ")");
    }
}
