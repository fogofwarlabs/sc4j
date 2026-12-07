package org.fogofwarlabs.sc4j.engine.column;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

/**
 * Identifies one column and creates its storage. The owner declares each key once, as a constant, and declares it for an entity kind (a
 * system in its column declaration, a mod in its game definition); keys compare by identity.
 * <p>
 * A key has a scope ({@link ColumnScope}): a column holds state the machines of a game share, unless its key is local ({@link ColumnScope#LOCAL}):
 * a local column holds one value of this machine's own per entity beside the shared state, which a pool leaves out of its state hash and its
 * state snapshot ({@link ColumnTable}). A restored local column ({@link ColumnScope#RESTORED_LOCAL}) is a local column whose values the local
 * section of the snapshot carries, so that a restore on this machine brings them back with the shared state. The keys of the three scopes of
 * one column are created together ({@link #withScope}).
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
        return new ColumnKey<>(name, columnType, reset, creator);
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
        return new ColumnKey<>(name, IntColumn.class, reset, (key, length) -> new IntColumn(key, defaultValue, 1, length));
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

        return new ColumnKey<>(name, IntColumn.class, reset, (key, length) -> new IntColumn(key, defaultValue, width, length));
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
        return new ColumnKey<>(name, ByteColumn.class, reset, (key, length) -> new ByteColumn(key, defaultValue, length));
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
        return new ColumnKey<>(name, BooleanColumn.class, reset, (key, length) -> new BooleanColumn(key, defaultValue, length));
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

        return new ColumnKey<>(name, columnType, reset, (key, length) -> new ValueColumn<>(key, defaultValue, codec, length));
    }

    /**
     * Holds the keys of the three scopes of one column.
     *
     * @param <C> the column type
     */
    private static final class Family<C extends Column> {
        private final @NotNull ColumnKey<C> sharedKey;
        private final @NotNull ColumnKey<C> localKey;
        private final @NotNull ColumnKey<C> restoredLocalKey;

        private Family(@NotNull ColumnKey<C> sharedKey) {
            this.sharedKey        = sharedKey;
            this.localKey         = new ColumnKey<>(sharedKey, ColumnScope.LOCAL, this);
            this.restoredLocalKey = new ColumnKey<>(sharedKey, ColumnScope.RESTORED_LOCAL, this);
        }
    }

    private final @NotNull String name;
    private final @NotNull Class<C> columnType;
    private final @NotNull ColumnReset reset;
    private final @NotNull ColumnCreator<C> creator;

    private final @NotNull ColumnScope scope;
    private final @NotNull Family<C> family;

    /**
     * Creates a {@link ColumnKey} instance of a shared column with the keys of its other scopes.
     */
    private ColumnKey(@NotNull String name, @NotNull Class<C> columnType, @NotNull ColumnReset reset, @NotNull ColumnCreator<C> creator) {
        this.name       = name;
        this.columnType = columnType;
        this.reset      = reset;
        this.creator    = creator;

        this.scope  = ColumnScope.SHARED;
        this.family = new Family<>(this);
    }

    /**
     * Creates a {@link ColumnKey} instance of another scope of the column of a shared key.
     */
    private ColumnKey(@NotNull ColumnKey<C> sharedKey, @NotNull ColumnScope scope, @NotNull Family<C> family) {
        this.name       = sharedKey.name;
        this.columnType = sharedKey.columnType;
        this.reset      = sharedKey.reset;
        this.creator    = sharedKey.creator;

        this.scope  = scope;
        this.family = family;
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
     * @return the scope of the column: which machines its values are the same on, and so whether the state hash and which part of the state snapshot hold them
     */
    public @NotNull ColumnScope getScope() {
        return this.scope;
    }

    /**
     * @return {@code true} if the column holds this machine's own values, which a pool leaves out of its state hash and the shared part of its state snapshot ({@link ColumnScope#LOCAL}, {@link ColumnScope#RESTORED_LOCAL}), {@code false} if the machines share them
     */
    public boolean isLocal() {
        return this.scope != ColumnScope.SHARED;
    }

    /**
     * @return {@code true} if the column is a restored local column, whose values the local section of a state snapshot carries ({@link ColumnScope#RESTORED_LOCAL}), {@code false} otherwise
     */
    public boolean isRestored() {
        return this.scope == ColumnScope.RESTORED_LOCAL;
    }


    /**
     * Returns the key of a scope of this key's column: the key of a column with the name, the column type, the reset and the creator of this key
     * that holds its values in the scope ({@link ColumnScope}). A pool leaves a local column out of its state hash and its state snapshot, and a
     * read of a snapshot leaves its values as they are ({@link ColumnTable}), so machines whose local values differ stay in sync; a restored
     * local column stays out of the state hash and the shared part of the snapshot too, and the local section of the snapshot carries its
     * values ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer#restore}). A local reference column of a shared pool may
     * refer to the entities of a local pool. A local pool leaves all its columns out of both parts.
     * <p>
     * A key creates the keys of its three scopes once, together with itself: every call with a scope returns the same instance, and every key
     * of the column returns the same instance for the same scope. The owner declares the key of a scope as a constant of its own, as any key:
     * {@code ColumnKey.ofInt(name, 0, ColumnReset.ON_ALLOCATE).withScope(ColumnScope.LOCAL)}.
     *
     * @param scope the scope
     * @return the key of the column in the scope, this key if it has the scope already
     */
    public @NotNull ColumnKey<C> withScope(@NotNull ColumnScope scope) {
        return switch (scope) {
            case SHARED -> this.family.sharedKey;
            case LOCAL -> this.family.localKey;
            case RESTORED_LOCAL -> this.family.restoredLocalKey;
        };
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
     * @return the column name and type, and whether it is local or restored local, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        String locality = switch (this.scope) {
            case SHARED -> ")";
            case LOCAL -> ", local)";
            case RESTORED_LOCAL -> ", restored local)";
        };

        return this.name + " (" + this.columnType.getSimpleName() + locality;
    }
}
