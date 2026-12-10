package org.fogofwarlabs.sc4j.engine.game.system;

/**
 * Says which machines the state hash part of a system ({@link org.fogofwarlabs.sc4j.engine.state.StateHashContributor}) is the same on, and so
 * which state hashes hold it ({@link org.fogofwarlabs.sc4j.engine.game.GameDefinition.Builder#setSystemScope}). Local state outside both
 * hashes belongs in the local snapshot section ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.LocalSnapshotContributor}) or is rebuilt
 * after a restore ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.LocalStateRebuilder}).
 */
public enum SystemScope {
    /**
     * The system's part is the same on every machine that runs the game with the same inputs: the shared and the full state hash hold it. The
     * scope of a system unless one is set.
     */
    SHARED,
    /**
     * The tick code writes the system's part by the machine it runs on, such as the state of a sound only the machine's own player hears: the
     * shared state hash ({@link org.fogofwarlabs.sc4j.engine.game.Game#computeSharedStateHash()}) leaves it out, while the full state hash and
     * the snapshot hold it.
     */
    MACHINE
}
