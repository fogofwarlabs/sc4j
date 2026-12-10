/**
 * Defines the engine save format ({@link org.fogofwarlabs.sc4j.engine.save.EngineSaveFormat}), the saved-game
 * {@link org.fogofwarlabs.sc4j.engine.file.GameFileFormat} of a mod without its own. A saved game
 * ({@link org.fogofwarlabs.sc4j.engine.save.EngineSave}) holds the session identity of the saving mod, the setup and the state snapshot
 * ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot}); another session identity cannot load it
 * ({@link org.fogofwarlabs.sc4j.base.identity.SessionIdentityException}).
 */
package org.fogofwarlabs.sc4j.engine.save;
