/**
 * Defines the property families of the content schema: one declaration per field of a kind, with its name in data files, its default, its
 * column in the per-game table and its JSON codec.
 * <p>
 * {@link org.fogofwarlabs.sc4j.engine.content.property.TypeProperty} is the base of every family: {@code int}, {@code boolean}, a reference
 * to a type, a cost per resource kind, an amount per type, a set of types, a footprint, a collision shape, a constant list of references, a
 * constant value object and a per-game value object ({@link org.fogofwarlabs.sc4j.engine.content.property.ValueProperty}). A mod declares its
 * fields with the same families or adds its own by extending {@code TypeProperty}. The index of a property is its position in its kind.
 */
package org.fogofwarlabs.sc4j.engine.content.property;
