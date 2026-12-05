/**
 * Defines the collision system: blocking between units, free positions for placing a unit and immovable units, the hook point of the blocking
 * rule, its engine default ({@link org.fogofwarlabs.sc4j.engine.collision.StandardCollisionSystem}), which searches free positions on the
 * rings of the map's topology, and the system of a game that registers none, under which units never block each other
 * ({@link org.fogofwarlabs.sc4j.engine.collision.NoCollision}).
 */
package org.fogofwarlabs.sc4j.engine.collision;
