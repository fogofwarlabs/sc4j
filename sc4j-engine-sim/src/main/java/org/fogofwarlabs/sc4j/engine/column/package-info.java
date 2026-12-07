/**
 * Defines the typed columns that pools and content tables store their values in: the per-entity state the systems and the mod keep for an
 * entity kind, and the values of each property of a content table.
 * <p>
 * The owner of a column declares its {@link org.fogofwarlabs.sc4j.engine.column.ColumnKey} as a constant and declares it for an entity kind (a
 * system in its column declaration, a mod in its game definition); when a game is created, each pool creates one array per declared column,
 * indexed by the entity index, in declaration order ({@link org.fogofwarlabs.sc4j.engine.column.ColumnTable}). A column holds one value or a
 * fixed number of values per entity ({@link org.fogofwarlabs.sc4j.engine.column.ColumnKey#ofInts}); a content property creates its own column
 * through its key, one value or a fixed number of values per row. A system resolves its columns once, when it is attached, and keeps the typed
 * column in a field; the hot path then reads and writes plain arrays without lookup, boxing or allocation. A column of immutable value objects
 * ({@link org.fogofwarlabs.sc4j.engine.column.ValueColumn}) mixes and writes its values through the codec of its value type
 * ({@link org.fogofwarlabs.sc4j.engine.column.ValueCodec}). A mod may add a column family by extending
 * {@link org.fogofwarlabs.sc4j.engine.column.Column}; the entity reference columns of the pools are one. A column holds state the machines
 * share, unless its key has a local scope ({@link org.fogofwarlabs.sc4j.engine.column.ColumnScope}): this machine's own values, which a pool
 * leaves out of its state hash and its state snapshot, or carries in the snapshot's local section. The package depends on no entity or content
 * class, so both build on it.
 */
package org.fogofwarlabs.sc4j.engine.column;
