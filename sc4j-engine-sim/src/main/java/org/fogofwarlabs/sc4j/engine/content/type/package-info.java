/**
 * Defines the content identities, their {@link org.fogofwarlabs.sc4j.engine.content.type.ContentId}, their kinds and the registries that own
 * their indices.
 * <p>
 * An identity ({@link org.fogofwarlabs.sc4j.engine.content.type.UnitType}, the faction, resource kind, damage kind, stat, animation kind and the
 * other subclasses of {@link org.fogofwarlabs.sc4j.engine.content.type.ContentType}) holds no values: it is a constant or a loaded element a mod
 * refers to in source, named by its content id in data files, maps, saves and diagnostics. Every identity belongs to one
 * {@link org.fogofwarlabs.sc4j.engine.content.type.ContentKind}, an open key: the engine kinds are the {@code KIND} constants of the engine
 * identity classes, and a mod declares its own kinds with their own identity classes. A
 * {@link org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry} gives each identity the index of its registration position and freezes it with
 * the registry; the index belongs to the registry, so one identity may have different indices in different registries. A
 * {@link org.fogofwarlabs.sc4j.engine.content.type.TypeResolver} finds the registry of a kind in a content.
 */
package org.fogofwarlabs.sc4j.engine.content.type;
