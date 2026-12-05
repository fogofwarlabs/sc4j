/**
 * Holds the content model of the engine: what kinds of things a game has and their per-game values.
 * <p>
 * Every kind of content is an open key ({@code content.type}); a mod declares one identity per type, registers its kinds, the properties of
 * each kind ({@code content.property}) and its types with their definitions ({@code content.definition}) in registration order through
 * {@code ModRegistration.getContent()} ({@code content.registry}), and every game copies the definitions into writable column tables
 * ({@code content.table}) that the simulation, map settings, triggers and saved games change. Value objects of the engine fields are in
 * {@code content.value}. Upgrades and techs act through stat modifiers and requirements are a replaceable system with a declarative engine
 * default; both are rules of the content ({@code engine.rules}), not tables. Indices follow registration order, so they are the same on every
 * machine; a mod that must match external numbers keeps its own mapping.
 */
package org.fogofwarlabs.sc4j.engine.content;
