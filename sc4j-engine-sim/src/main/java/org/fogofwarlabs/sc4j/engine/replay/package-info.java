/**
 * Defines the engine replay format ({@link org.fogofwarlabs.sc4j.engine.replay.EngineReplayFormat}), the replay
 * {@link org.fogofwarlabs.sc4j.engine.file.GameFileFormat} of a mod without its own.
 * <p>
 * An {@link org.fogofwarlabs.sc4j.engine.replay.EngineReplay} holds the recording mod's identity, the setup, the optional start snapshot, the
 * commands and the state hash checkpoints. The {@link org.fogofwarlabs.sc4j.engine.replay.ReplayRecorder} records a game and
 * {@link org.fogofwarlabs.sc4j.engine.replay.ReplayInputs} plays a replay back as tick inputs.
 */
package org.fogofwarlabs.sc4j.engine.replay;
