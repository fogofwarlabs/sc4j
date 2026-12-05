/**
 * Defines the engine save format, the saved-game {@link org.fogofwarlabs.sc4j.engine.file.GameFileFormat} of a mod without its own
 * ({@link org.fogofwarlabs.sc4j.engine.save.EngineSaveFormat}): a saved game ({@link org.fogofwarlabs.sc4j.engine.save.EngineSave}) with the
 * identity of the saving mod, its setup and the state snapshot of the game
 * ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot}), refused when another session identity loads it
 * ({@link org.fogofwarlabs.sc4j.base.identity.SessionIdentityException}). A game resumed from a saved game records a replay that starts
 * from the saved state ({@link org.fogofwarlabs.sc4j.engine.replay.EngineReplayFormat#createRecorder}).
 */
package org.fogofwarlabs.sc4j.engine.save;
