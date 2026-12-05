/**
 * Defines the per-game content tables: one column per stored property, one row per type, or per player and type.
 * <p>
 * {@link org.fogofwarlabs.sc4j.engine.content.table.GameContent} creates the type table and the player table of every kind when the game is
 * created. The values are writable during the game, by the simulation only, and are part of the state hash. The typed accessors name the
 * property and the type; a system that reads many values resolves the column of each property once and reads it by index. Neither form
 * allocates.
 */
package org.fogofwarlabs.sc4j.engine.content.table;
