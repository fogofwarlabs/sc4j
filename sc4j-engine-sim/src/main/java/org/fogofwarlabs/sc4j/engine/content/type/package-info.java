/**
 * Defines the content identities, their {@link org.fogofwarlabs.sc4j.engine.content.type.ContentId}, their kinds and the registries that own
 * their indices.
 * <p>
 * An identity (a subclass of {@link org.fogofwarlabs.sc4j.engine.content.type.ContentType}, such as
 * {@link org.fogofwarlabs.sc4j.engine.content.type.UnitType}) holds no values and is named by its content id in data files, maps and saved
 * games. Every identity belongs to one {@link org.fogofwarlabs.sc4j.engine.content.type.ContentKind}; a mod may declare its own kinds. A
 * {@link org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry} gives each identity the index of its registration position; one identity may
 * have different indices in different registries. A {@link org.fogofwarlabs.sc4j.engine.content.type.TypeResolver} finds the registry of a
 * kind.
 */
package org.fogofwarlabs.sc4j.engine.content.type;
