/**
 * Reads maps of the engine JSON map format ({@link org.fogofwarlabs.sc4j.engine.map.format.json.JsonMapLoader}) into the engine map model and
 * writes them back ({@link org.fogofwarlabs.sc4j.engine.map.format.json.JsonMapWriter}), with the format's own data as an extension
 * ({@link org.fogofwarlabs.sc4j.engine.map.format.json.StandardMapData}). Triggers with their player selectors are read and written by type
 * name ({@link org.fogofwarlabs.sc4j.engine.map.format.json.JsonTriggerTypes}), mod sections by field name
 * ({@link org.fogofwarlabs.sc4j.engine.map.format.json.JsonMapSections}).
 */
package org.fogofwarlabs.sc4j.engine.map.format.json;
