/**
 * Defines the path finding system: path updates, waypoints and reachability of units over the terrain. The engine default
 * {@link org.fogofwarlabs.sc4j.engine.path.StandardPathfindingSystem} searches paths over the walk cells of the map's terrain with their
 * clearance for each movement layer (A* over the walk grid topology, string pulled into straight legs, structures blocking their cells); a
 * game that registers none moves its units in straight lines ({@link org.fogofwarlabs.sc4j.engine.path.StraightLinePathfinding}).
 */
package org.fogofwarlabs.sc4j.engine.path;
