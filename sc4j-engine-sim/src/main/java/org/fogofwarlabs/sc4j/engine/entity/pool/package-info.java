/**
 * Defines the entity pools: slot storage with a deterministic allocation order, a fixed capacity unless a growth adds slots
 * ({@link org.fogofwarlabs.sc4j.engine.entity.pool.PoolGrowth}), and one-based or zero-based entity indices.
 * <p>
 * An {@link org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool} creates every entity object and column array up front; allocation and release
 * only relink slot indices ({@link org.fogofwarlabs.sc4j.engine.entity.pool.SlotList}). The pool's
 * {@link org.fogofwarlabs.sc4j.engine.entity.pool.SlotPolicy} decides which free slot the next allocation takes and owns the free list.
 * Callers iterate the used slots read-only; only the owner of a kind allocates and frees, through its
 * {@link org.fogofwarlabs.sc4j.engine.entity.pool.EntityAllocator}. A retired slot (a dying unit) is invisible to iteration of the used slots
 * and to references, and is not allocated again until it is released.
 * <p>
 * An entity that outlives a tick is named by an {@link org.fogofwarlabs.sc4j.engine.entity.EntityRef} or stored in a reference column
 * ({@link org.fogofwarlabs.sc4j.engine.entity.pool.EntityRefColumn}), which reads a freed entity as {@code null}. Arrays sized by a pool's
 * capacity follow it through a {@link org.fogofwarlabs.sc4j.engine.entity.pool.PoolCapacityListener}. A temporary stand-in entity is the
 * pool's scratch slot ({@link org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool#acquireScratch()}).
 */
package org.fogofwarlabs.sc4j.engine.entity.pool;
