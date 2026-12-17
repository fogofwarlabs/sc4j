/**
 * Defines the pool capacities of a game: open keys ({@link org.fogofwarlabs.sc4j.engine.pool.PoolCapacityKey}) that pools and systems declare
 * for their fixed-size storage, and their values ({@link org.fogofwarlabs.sc4j.engine.pool.PoolCapacities}), which the game definition sets and
 * a game setup may replace. Every entity kind has one key. A system with a private pool declares its key as a constant, creates the pool's
 * {@link org.fogofwarlabs.sc4j.engine.entity.pool.EntityAllocator} when it is attached, and hashes and snapshots the pool itself.
 * <p>
 * A pool capacity is a storage size, not a {@link org.fogofwarlabs.sc4j.engine.content.type.CapacityKind} of the content.
 */
package org.fogofwarlabs.sc4j.engine.pool;
