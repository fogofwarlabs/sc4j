package org.fogofwarlabs.sc4j.engine.game;

/**
 * Says which machines a pool of entities is the same on, and so which state hashes and which part of the state snapshot hold it
 * ({@link GameDefinition.Builder#setPoolScope}). A game whose ticks never write state of the machine they run on keeps every pool
 * {@link #SHARED}.
 * <p>
 * Each scope leaves out of the hashes and the snapshot what the one before it leaves out and more, in declaration order. A shared column
 * may refer to a pool of the same or an earlier scope only ({@link Game#create}); a local column may refer to any pool.
 */
public enum PoolScope {
    /**
     * The pool is the same on every machine that runs the game with the same inputs: the shared state hash, the full state hash and the
     * snapshot hold it. The scope of a pool unless one is set.
     */
    SHARED,
    /**
     * The tick code writes the pool by the machine it runs on, such as entities a machine creates for its own player only: the shared state
     * hash ({@link Game#computeSharedStateHash()}), which network sessions exchange and replays record, leaves the pool out, so machines whose
     * pools differ stay in sync, while the full state hash ({@link Game#computeStateHash()}) and the snapshot hold it and a restore brings it
     * back.
     */
    MACHINE,
    /**
     * The pool's entities are this machine's own, outside the game's state, such as effects only this machine shows: both state hashes and the
     * snapshot leave the pool out, a restore leaves it as it is, and the system that owns its entities clears or rebuilds them after a restore
     * ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.LocalStateRebuilder}).
     */
    LOCAL
}
