/**
 * Defines the spatial index, the area searches over unit bounds that range, rectangle and nearest-unit queries use, the unit bounds the game
 * shares as a service ({@link org.fogofwarlabs.sc4j.engine.spatial.UnitBounds}, engine default
 * {@link org.fogofwarlabs.sc4j.engine.spatial.TableUnitBounds}), the engine default index: a uniform bucket grid over the world plane
 * ({@link org.fogofwarlabs.sc4j.engine.spatial.StandardSpatialIndex}), and the index of a game that registers none, which scans the unit pool
 * ({@link org.fogofwarlabs.sc4j.engine.spatial.ScanningSpatialIndex}).
 */
package org.fogofwarlabs.sc4j.engine.spatial;
