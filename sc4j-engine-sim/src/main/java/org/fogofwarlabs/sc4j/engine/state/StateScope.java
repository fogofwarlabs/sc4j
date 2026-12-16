package org.fogofwarlabs.sc4j.engine.state;

/**
 * Says which machines a part of the simulation state is the same on, and so which state hashes and which part of the state snapshot hold it: a
 * pool ({@link org.fogofwarlabs.sc4j.engine.game.GameDefinition.Builder#setPoolScope}), a pool column
 * ({@link org.fogofwarlabs.sc4j.engine.column.ColumnKey#withScope}), the column of a content property
 * ({@link org.fogofwarlabs.sc4j.engine.content.property.TypeProperty#getScope()}) or the state hash part of a system
 * ({@link org.fogofwarlabs.sc4j.engine.game.GameDefinition.Builder#setSystemScope}). A content property column is shared or machine.
 * <p>
 * Each scope leaves out of the hashes and the snapshot what the one before it leaves out and more, in declaration order. A column of a pool has
 * the later of the pool's scope and its own. A column that refers to the entities of a pool may refer to a pool of the same or an earlier scope
 * only ({@link org.fogofwarlabs.sc4j.engine.game.Game#create}).
 */
public enum StateScope {
    /**
     * The part is the same on every machine that runs the game with the same inputs: the shared state hash, the full state hash and the snapshot
     * hold it. The scope of a part unless one is set.
     */
    SHARED,
    /**
     * The part may differ between machines without the simulation diverging, such as entities a machine creates for its own player only or the
     * indices of such entities: the shared state hash ({@link org.fogofwarlabs.sc4j.engine.game.Game#computeSharedStateHash()}) leaves the
     * part out, while the full state hash ({@link org.fogofwarlabs.sc4j.engine.game.Game#computeStateHash()}) and the snapshot hold it and a
     * restore brings it back.
     */
    MACHINE,
    /**
     * The part is this machine's own, such as effects only this machine shows: both state hashes and the snapshot leave it out, and a restore
     * leaves it as it is. The system that owns it carries it in the local section of the snapshot
     * ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.LocalSnapshotContributor}) or rebuilds it after a restore
     * ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.LocalStateRebuilder}). A system's state hash part has no local scope.
     */
    LOCAL
}
