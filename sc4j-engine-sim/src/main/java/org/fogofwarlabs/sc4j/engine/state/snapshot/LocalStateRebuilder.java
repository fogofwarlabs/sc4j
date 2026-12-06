package org.fogofwarlabs.sc4j.engine.state.snapshot;

/**
 * Represents a game system that keeps local state beside the shared state: this machine's own values, such as the entities of a local pool
 * ({@link org.fogofwarlabs.sc4j.engine.game.GameDefinition.Builder#setLocalPool}), the local columns of a shared pool
 * ({@link org.fogofwarlabs.sc4j.engine.column.ColumnKey#toLocal()}) or fields the state hash and the state snapshot leave out. Local state in
 * the local section of the snapshot ({@link LocalSnapshotContributor}, {@link org.fogofwarlabs.sc4j.engine.column.ColumnKey#toRestoredLocal()})
 * is restored; local state outside it is rebuilt. A read of a snapshot replaces the shared state and leaves the local state outside the local
 * section as it is, so a local value that follows a shared entity may then belong to an entity the read removed, or name another entity in the
 * same slot once the ticks run again; the system brings that local state in line with the read state after the read.
 * <p>
 * Every system of a game that implements it hears every restore of the game's state from a snapshot, in registration order, once the values
 * and the local section are read ({@link org.fogofwarlabs.sc4j.engine.game.Game#rebuildLocalState()}): the restore of a timeline (a rollback, a
 * replay seek), a saved game, the start of a replay resumed from a save, and a restore of the shared part only
 * ({@link StateSnapshotBuffer#restoreShared}). The listeners of the simulation's ticks hear a restore after the rebuild
 * ({@link org.fogofwarlabs.sc4j.engine.simulation.TickListener#onRestore}).
 * <p>
 * Determinism contract: the rebuild writes only local state: the local pools, the local columns and the other values the state hash and the
 * snapshot leave out, and nothing they cover (no shared pool, shared column or hashed entity field, no system state, no random draw, no
 * command). A restore that checks the state hash (a saved game, a replay start, a checked timeline restore) checks after each rebuild that the
 * state hash is still the captured one and fails the restore otherwise ({@link org.fogofwarlabs.sc4j.engine.game.Game#rebuildLocalState(long)}).
 */
public interface LocalStateRebuilder {
    /**
     * Brings the local state in line with the shared state the game just read from a snapshot: clears or rebuilds the local values that follow
     * the shared entities, such as the local entities derived from them.
     */
    void rebuildLocalState();
}
