/**
 * Defines state snapshots: the complete simulation state of a game between two ticks, with the tick and the state hash of the tick
 * ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot}), written and read by every part of the state
 * ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor}) through
 * {@link org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter} and
 * {@link org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader}. A snapshot is restored into another game created from the same
 * definition and setup, which then runs on as the captured game; save games and replay seeks are built on it. Snapshots are optional for a
 * mod: every engine default system and pool contributes, so an engine-only mod gets complete snapshots. A game system with local state beside
 * the shared state brings it in line after every restore ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.LocalStateRebuilder}).
 */
package org.fogofwarlabs.sc4j.engine.state.snapshot;
