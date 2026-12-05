/**
 * Defines what the formats of a mod's game files share: the format of one kind of files
 * ({@link org.fogofwarlabs.sc4j.engine.file.GameFileFormat}, replays and saved games), its factory, which the mod registers before the run's
 * session identity is known ({@link org.fogofwarlabs.sc4j.engine.file.GameFileFormatFactory}) and creates with the run's context
 * ({@link org.fogofwarlabs.sc4j.engine.file.GameFileContext}), the recording and the playback of a replay with the player it creates
 * ({@link org.fogofwarlabs.sc4j.engine.file.GamePlayback}), what a file list shows of a file
 * ({@link org.fogofwarlabs.sc4j.engine.file.GameFileSummary}) and the frame the engine formats write around their contents: magic, format
 * version, the writer's session identity and a checksum ({@link org.fogofwarlabs.sc4j.engine.file.IdentityFileFrame}).
 */
package org.fogofwarlabs.sc4j.engine.file;
