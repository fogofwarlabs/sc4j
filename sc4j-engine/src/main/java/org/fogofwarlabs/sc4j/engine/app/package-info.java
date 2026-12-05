/**
 * Runs the client of a mod: the engine's {@link org.fogofwarlabs.sc4j.engine.app.ClientShell} opens the window and the devices from
 * the run's engine settings, starts the mod's first scene ({@link org.fogofwarlabs.sc4j.engine.app.ClientFactory}) on a
 * {@link org.fogofwarlabs.sc4j.engine.app.SceneClient} and runs its main loop (input, scene update, drawing). Scenes reach the window's
 * display mode, size, vertical sync and frame limit through the client's {@link org.fogofwarlabs.sc4j.engine.app.ClientDisplay}; the
 * client's audio buses follow volumes of the run's settings or options ({@link org.fogofwarlabs.sc4j.engine.app.SettingVolume}).
 * Scenes of such a client are {@link org.fogofwarlabs.sc4j.engine.app.ClientScene}s; the engine default scene of stored games
 * ({@link org.fogofwarlabs.sc4j.engine.app.GameFileListScene}) lists the replays or saved games a mod's registered formats read.
 */
package org.fogofwarlabs.sc4j.engine.app;
