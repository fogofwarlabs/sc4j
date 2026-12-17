/**
 * Defines the typed columns that pools and content tables store their values in: per-entity state of an entity kind and the values of each
 * property of a content table.
 * <p>
 * The owner declares a {@link org.fogofwarlabs.sc4j.engine.column.ColumnKey} constant for an entity kind; each pool creates one array per
 * declared column in declaration order ({@link org.fogofwarlabs.sc4j.engine.column.ColumnTable}). A column holds one value or a fixed number
 * of values per entity or row ({@link org.fogofwarlabs.sc4j.engine.column.ColumnKey#ofInts}). A system resolves its columns in its attach and
 * reads and writes plain arrays without lookup, boxing or allocation. A {@link org.fogofwarlabs.sc4j.engine.column.ValueColumn} holds
 * immutable value objects with their {@link org.fogofwarlabs.sc4j.engine.column.ValueCodec}. A mod adds a column family by extending
 * {@link org.fogofwarlabs.sc4j.engine.column.Column}. A column key's {@link org.fogofwarlabs.sc4j.engine.state.StateScope} decides which state
 * hashes mix the column and whether the snapshot holds it.
 * <p>
 * The package depends on no entity or content class.
 */
package org.fogofwarlabs.sc4j.engine.column;
