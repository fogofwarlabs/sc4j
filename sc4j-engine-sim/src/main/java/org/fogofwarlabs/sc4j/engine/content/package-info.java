/**
 * Holds the content model of the engine: the kinds of content a game has and their per-game values.
 * <p>
 * A mod registers its kinds ({@code content.type}), the properties of each kind ({@code content.property}) and its types with their definitions
 * ({@code content.definition}) through {@code ModRegistration.getContent()} ({@code content.registry}). Every game copies the definitions into
 * writable column tables ({@code content.table}). Value objects of the engine fields are in {@code content.value}. Indices follow registration
 * order and are the same on every machine.
 */
package org.fogofwarlabs.sc4j.engine.content;
