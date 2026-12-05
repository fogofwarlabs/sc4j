/**
 * Defines the pool capacities of a game: open keys ({@link org.fogofwarlabs.sc4j.engine.pool.PoolCapacityKey}) that pools and systems declare
 * for their fixed-size storage, and their values ({@link org.fogofwarlabs.sc4j.engine.pool.PoolCapacities}), which the game definition sets and
 * a game setup may replace. Every entity kind has one. An entity kind is the path for entities that other systems see; a system whose entities
 * no other system sees, such as the queued orders of the standard order system, may keep a private pool instead: it declares the key of its
 * capacity as a constant, creates the pool's {@link org.fogofwarlabs.sc4j.engine.entity.pool.EntityAllocator} when it is attached, and
 * hashes and snapshots the pool itself. A pool capacity is a storage size, not a capacity kind of the content
 * ({@link org.fogofwarlabs.sc4j.engine.content.type.CapacityKind}) that units provide and use.
 */
package org.fogofwarlabs.sc4j.engine.pool;
