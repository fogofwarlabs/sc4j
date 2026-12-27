/**
 * Defines the engine's default headless tasks, which every mod that registers its games ({@link org.fogofwarlabs.sc4j.engine.mod.ModGames})
 * has: {@link org.fogofwarlabs.sc4j.engine.mod.task.SimulateTask} (a game of computer players with its per-tick state hashes),
 * {@link org.fogofwarlabs.sc4j.engine.mod.task.PlayReplayTask} (a replay played back and checked),
 * {@link org.fogofwarlabs.sc4j.engine.mod.task.NetworkTestTask} (a network game of two machines in one process) and
 * {@link org.fogofwarlabs.sc4j.engine.mod.task.NetworkGameTask} (one machine of a network game of two runtimes, over the loopback address or
 * Beacon.Link). A mod that registers only the games of its replays ({@link org.fogofwarlabs.sc4j.engine.mod.ModPlaybackGames}) has the replay
 * playback alone. The runtime runs one with {@code --task <name>}; {@link org.fogofwarlabs.sc4j.engine.mod.task.TaskArguments} reads a task's
 * arguments.
 */
package org.fogofwarlabs.sc4j.engine.mod.task;
