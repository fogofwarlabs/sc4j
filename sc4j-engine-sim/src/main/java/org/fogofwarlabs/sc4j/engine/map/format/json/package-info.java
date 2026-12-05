/**
 * Reads maps of the engine map format, a JSON file ({@link org.fogofwarlabs.sc4j.engine.map.format.json.JsonMapLoader}), into the engine map
 * model with the format's own data ({@link org.fogofwarlabs.sc4j.engine.map.format.json.StandardMapData}: tileset, tile codes, neutral slot,
 * locations and triggers) as an extension. The map's triggers are built by name from the condition and action types of
 * {@link org.fogofwarlabs.sc4j.engine.map.format.json.JsonTriggerTypes}, to which a game adds its own readers.
 */
package org.fogofwarlabs.sc4j.engine.map.format.json;
