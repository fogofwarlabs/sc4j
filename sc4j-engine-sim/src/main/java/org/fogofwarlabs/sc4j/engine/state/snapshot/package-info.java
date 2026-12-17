/**
 * Defines state snapshots: the complete simulation state of a game between two ticks, with its tick and state hash
 * ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot}).
 * <p>
 * Every part of the state ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor}) writes and reads its values through
 * {@link org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter} and
 * {@link org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader}. A snapshot restores into a game created from the same definition
 * and setup. Every engine default system and pool contributes. Local state outside the snapshot is rebuilt after every restore
 * ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.LocalStateRebuilder}).
 */
package org.fogofwarlabs.sc4j.engine.state.snapshot;
