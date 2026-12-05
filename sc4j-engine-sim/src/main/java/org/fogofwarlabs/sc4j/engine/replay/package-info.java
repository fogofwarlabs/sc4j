/**
 * Defines the engine replay format, the replay {@link org.fogofwarlabs.sc4j.engine.file.GameFileFormat} of a mod without its own
 * ({@link org.fogofwarlabs.sc4j.engine.replay.EngineReplayFormat}): a recorded game ({@link org.fogofwarlabs.sc4j.engine.replay.EngineReplay})
 * with the identity of the recording mod, its setup, the state snapshot it started from when it did not start at the first tick (a game
 * resumed from a saved game), its commands and state hash checkpoints; the recorder of the game's simulation
 * ({@link org.fogofwarlabs.sc4j.engine.replay.ReplayRecorder}), the tick inputs that hand a replay's commands over and compare its
 * checkpoints ({@link org.fogofwarlabs.sc4j.engine.replay.ReplayInputs}) and the refusal of a replay of another session identity
 * ({@link org.fogofwarlabs.sc4j.base.identity.SessionIdentityException}). A replay plays back, pauses and seeks in a
 * {@link org.fogofwarlabs.sc4j.engine.session.ReplayPlayer}. A {@link org.fogofwarlabs.sc4j.engine.replay.ReplayAutosave} writes a live game's
 * replay at its end or while a tick stalls.
 */
package org.fogofwarlabs.sc4j.engine.replay;
