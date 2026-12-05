/**
 * Defines the type definitions and the engine schema: the immutable initial values of the types and the properties the engine registers for
 * its kinds.
 * <p>
 * A {@link org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition} holds the values of the properties one type sets; it is built once,
 * while the mod registers, and references to other content are identities that must be registered in the same content. The property
 * declarations of the engine kinds ({@link org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties} and the other {@code *Properties}
 * classes) and the per-player properties ({@link org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties}) are registered by every
 * content.
 */
package org.fogofwarlabs.sc4j.engine.content.definition;
