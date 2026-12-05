/**
 * Defines how a mod registers its content and the frozen result.
 * <p>
 * {@link org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry} receives the content kinds, the properties and per-player properties of
 * each kind, the types with their definitions, the animation library and the stat modifiers during the registration; the engine kinds and
 * properties are registered first. Building it freezes every registry into a
 * {@link org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition}, which every game of the session creates its tables from. Both are a
 * {@link org.fogofwarlabs.sc4j.engine.content.registry.ContentSchema}, the description data file readers and tables are driven by.
 */
package org.fogofwarlabs.sc4j.engine.content.registry;
