/**
 * Defines how a mod registers its content and the frozen result.
 * <p>
 * {@link org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry} receives the content kinds, the properties and per-player properties of
 * each kind, the types with their definitions, the animation library and the stat modifiers; the engine kinds and properties come first.
 * Building it freezes every registry into a {@link org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition}, from which every game
 * creates its tables. Both are a {@link org.fogofwarlabs.sc4j.engine.content.registry.ContentSchema}.
 */
package org.fogofwarlabs.sc4j.engine.content.registry;
