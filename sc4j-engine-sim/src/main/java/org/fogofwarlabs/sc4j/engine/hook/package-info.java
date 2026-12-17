/**
 * Defines hooks: typed extension points at fixed places of a system.
 * <p>
 * The owning system declares a {@link org.fogofwarlabs.sc4j.engine.hook.HookPoint} constant with the hook interface and its
 * {@link org.fogofwarlabs.sc4j.engine.hook.HookComposition}. A mod registers hook factories in a
 * {@link org.fogofwarlabs.sc4j.engine.hook.HookRegistry}; game creation creates each hook once, in registration order
 * ({@link org.fogofwarlabs.sc4j.engine.hook.HookTable}). The system resolves the {@link org.fogofwarlabs.sc4j.engine.hook.HookList} of each
 * point in its attach and calls the hooks by index. A system that implements a hook interface is registered by its key
 * ({@link org.fogofwarlabs.sc4j.engine.hook.HookRegistry#addSystem}).
 * <p>
 * Determinism contract: the hooks of a point run in registration order as its composition defines; with no hook the system runs its default
 * behavior. A hook holds no simulation state of its own, draws random values only from the game's random generator, iterates entities in pool
 * order and uses no clock and no floating point. A hook that does nothing leaves the state hash unchanged.
 */
package org.fogofwarlabs.sc4j.engine.hook;
