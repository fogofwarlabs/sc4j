/**
 * Defines the engine map model ({@link org.fogofwarlabs.sc4j.engine.map.MapModel}): the map's name, its grid topology and terrain, the start
 * locations, the preplaced units, the content settings and typed extensions ({@link org.fogofwarlabs.sc4j.engine.map.MapDataKey}); the reading
 * of a map format ({@link org.fogofwarlabs.sc4j.engine.map.MapLoader}), the maps a game definition serves
 * ({@link org.fogofwarlabs.sc4j.engine.map.MapSource}, {@link org.fogofwarlabs.sc4j.engine.map.MapCatalog}) and how a map is put into a new game
 * ({@link org.fogofwarlabs.sc4j.engine.map.MapPopulator}, engine default {@link org.fogofwarlabs.sc4j.engine.map.StandardMapPopulator}); and the
 * areas of the world plane that triggers act in ({@link org.fogofwarlabs.sc4j.engine.map.WorldRegion}, engine default
 * {@link org.fogofwarlabs.sc4j.engine.map.RectangleRegion}), which a game moves in its own state
 * ({@link org.fogofwarlabs.sc4j.engine.trigger.TriggerRegions}).
 */
package org.fogofwarlabs.sc4j.engine.map;
