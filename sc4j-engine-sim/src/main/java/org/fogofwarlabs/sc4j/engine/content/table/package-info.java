/**
 * Defines the per-game content tables: one column per stored property, one row per type, or per player and type.
 * <p>
 * {@link org.fogofwarlabs.sc4j.engine.content.table.GameContent} creates the type table and the player table of every kind with the game. The
 * values are writable by the simulation and are part of the state hash. The typed accessors take the property and the type; the column
 * accessors read by index. Neither allocates.
 */
package org.fogofwarlabs.sc4j.engine.content.table;
