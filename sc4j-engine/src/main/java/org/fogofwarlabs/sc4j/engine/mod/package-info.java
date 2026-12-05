/**
 * Defines the mod API: the {@link org.fogofwarlabs.sc4j.engine.mod.Mod} life cycle, what a mod host gives a mod when it loads
 * ({@link org.fogofwarlabs.sc4j.engine.mod.ModContext}) and takes from it ({@link org.fogofwarlabs.sc4j.engine.mod.ModRegistration}), what a
 * run is given ({@link org.fogofwarlabs.sc4j.engine.mod.ModRun} with its {@link org.fogofwarlabs.sc4j.engine.mod.ModServices}) and what it is
 * asked to start ({@link org.fogofwarlabs.sc4j.engine.mod.LaunchRequest}).
 * <p>
 * One application model: the engine owns the process. A mod registers its game definition, how the engine creates its games
 * ({@link org.fogofwarlabs.sc4j.engine.mod.ModGames}, or only the games of its replays, {@link org.fogofwarlabs.sc4j.engine.mod.ModPlaybackGames}),
 * its client ({@link org.fogofwarlabs.sc4j.engine.app.ClientFactory}) and its own headless tasks
 * ({@link org.fogofwarlabs.sc4j.engine.mod.HeadlessTask}) beside the engine's defaults (subpackage {@code task}). Settings are typed
 * ({@link org.fogofwarlabs.sc4j.manifest.settings.SettingKey}): the run's settings (the manifest's and the engine's) and the mod's in-game options.
 * The tools of the manifest run inside the mod's run ({@link org.fogofwarlabs.sc4j.engine.mod.ModTool}). The host itself is in the subpackage
 * {@code host}.
 */
package org.fogofwarlabs.sc4j.engine.mod;
