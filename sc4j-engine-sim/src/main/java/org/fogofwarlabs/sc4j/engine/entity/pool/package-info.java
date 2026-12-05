/**
 * Defines the entity pools: slot storage with a documented allocation order, of a fixed capacity unless a growth adds slots while the game runs
 * ({@link org.fogofwarlabs.sc4j.engine.entity.pool.PoolGrowth}), with one-based or zero-based entity indices.
 * <p>
 * An {@link org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool} creates every entity object and every column array when the game is created;
 * allocation and release only relink slot indices ({@link org.fogofwarlabs.sc4j.engine.entity.pool.SlotList}). Which free slot the next allocation
 * takes follows the pool's {@link org.fogofwarlabs.sc4j.engine.entity.pool.SlotPolicy}, so two runs with the same calls always use the same slots,
 * and a mod that must reproduce another engine's slot order supplies its own policy, which may read the link fields of its game's own lists from
 * declared columns. Callers iterate the used slots through the pool, read-only; only the owner of a kind allocates and frees through its
 * {@link org.fogofwarlabs.sc4j.engine.entity.pool.EntityAllocator}, and only the policy sees a slot list; the free list and the free-list links of
 * allocated slots are the policy's (the link contract of {@link org.fogofwarlabs.sc4j.engine.entity.pool.SlotPolicy}). A slot may be retired before
 * it is freed (a dying unit): no iteration of the used slots and no reference sees it, while the presentation iterates the retired slots. Other code
 * names an entity that outlives a tick by an {@link org.fogofwarlabs.sc4j.engine.entity.EntityRef}; an entity stores a reference to another in a
 * reference column ({@link org.fogofwarlabs.sc4j.engine.entity.pool.EntityRefColumn}), which the pool hashes, its allocator snapshots and which reads
 * a reference to a freed entity as {@code null}. A part of the game with arrays of its own sized by a pool's capacity follows the pool's growth
 * through a capacity listener ({@link org.fogofwarlabs.sc4j.engine.entity.pool.PoolCapacityListener}). A temporary stand-in entity that is no game
 * state is the scratch slot of a pool that has one ({@link org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool#acquireScratch()}) and otherwise
 * stays outside every pool.
 */
package org.fogofwarlabs.sc4j.engine.entity.pool;
