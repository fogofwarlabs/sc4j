package org.fogofwarlabs.sc4j.engine.game.system;

/**
 * Says which machines the state hash part of a system ({@link org.fogofwarlabs.sc4j.engine.state.StateHashContributor}) is the same on, and so
 * which state hashes hold it ({@link org.fogofwarlabs.sc4j.engine.game.GameDefinition.Builder#setSystemScope}). A game whose ticks never
 * write state of the machine they run on keeps every system {@link #SHARED}. A system's own local state outside both hashes is its local
 * snapshot part ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.LocalSnapshotContributor}) or the state it rebuilds after a restore
 * ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.LocalStateRebuilder}).
 */
public enum SystemScope {
    /**
     * The system's part is the same on every machine that runs the game with the same inputs: the shared and the full state hash hold it. The
     * scope of a system unless one is set.
     */
    SHARED,
    /**
     * The tick code writes the system's part by the machine it runs on, such as the state of a sound or an alert only the machine's own player
     * hears: the shared state hash ({@link org.fogofwarlabs.sc4j.engine.game.Game#computeSharedStateHash()}), which network sessions exchange
     * and replays record, leaves it out, so machines whose parts differ stay in sync, while the full state hash and the snapshot hold it.
     */
    MACHINE
}
