/**
 * Defines the property families of the content schema: one declaration per field of a kind, with its name in data files, its default, its
 * column in the per-game table and its JSON codec.
 * <p>
 * {@link org.fogofwarlabs.sc4j.engine.content.property.TypeProperty} is the base of every family: {@code int}, {@code boolean}, a reference
 * to a type of another kind, a cost per resource kind, an amount per type of another kind, a set of types of another kind, a footprint, a
 * collision shape, a constant list of references, a constant value object with its own reader and a per-game value object with its own reader
 * and codec ({@link org.fogofwarlabs.sc4j.engine.content.property.ValueProperty}), which a game may change during the game.
 * The engine declares its own fields with them, and a mod declares its fields for any kind the same way; a mod may also add a family of its own
 * by extending {@code TypeProperty}. The content registry gives each property its position in its kind as its index, through which a table
 * finds the column of the property without a search.
 */
package org.fogofwarlabs.sc4j.engine.content.property;
