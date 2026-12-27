package org.fogofwarlabs.sc4j.engine.state.snapshot;

/**
 * Represents a part of a game with local state outside the local section of a snapshot, such as a local pool or the local columns of a pool
 * ({@link org.fogofwarlabs.sc4j.engine.state.StateScope#LOCAL}). A restore leaves that state unchanged; the part rebuilds it from the
 * restored shared state.
 * <p>
 * A game calls the parts registered while its systems attach ({@link org.fogofwarlabs.sc4j.engine.game.Game#addStateContributor}) in
 * registration order after every restore from a snapshot, once the shared state and the local section are read
 * ({@link org.fogofwarlabs.sc4j.engine.game.Game#rebuildLocalState()}), and before
 * {@link org.fogofwarlabs.sc4j.engine.simulation.TickListener#onRestore}.
 * <p>
 * Determinism contract: the rebuild writes only local state, nothing the state hash or the shared snapshot covers, and draws no random value.
 * A restore that checks the state hash fails if the hash changed during the rebuild
 * ({@link org.fogofwarlabs.sc4j.engine.game.Game#rebuildLocalState(long)}).
 */
public interface LocalStateRebuilder {
    /**
     * Rebuilds the local state from the shared state just read from a snapshot.
     */
    void rebuildLocalState();
}
