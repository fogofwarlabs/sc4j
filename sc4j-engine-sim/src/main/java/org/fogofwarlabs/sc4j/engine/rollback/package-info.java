/**
 * Defines the tick-stamped network session: every participant sends one input per tick over a
 * {@link org.fogofwarlabs.sc4j.engine.session.TickInputTransport}, and each machine chooses its own input delay and mode
 * ({@link org.fogofwarlabs.sc4j.engine.rollback.DelayPolicy} from a {@link org.fogofwarlabs.sc4j.engine.rollback.DelayContext}, by default
 * {@link org.fogofwarlabs.sc4j.engine.rollback.AdaptiveDelayPolicy}) within the session's
 * {@link org.fogofwarlabs.sc4j.engine.session.SessionRules}: it waits for missing inputs (delay mode) or predicts them
 * ({@link org.fogofwarlabs.sc4j.engine.rollback.InputPrediction}) and rolls back on a wrong prediction (rollback mode). Both give the same
 * confirmed game. The context of a choice holds the game's current tick rate
 * ({@link org.fogofwarlabs.sc4j.engine.game.tick.GameClock#getTickRate()}), so the delay follows a game that changes its speed. Each machine
 * also chooses how often its timeline captures a snapshot ({@link org.fogofwarlabs.sc4j.engine.rollback.RollbackSession#setSnapshotInterval}),
 * which changes no confirmed tick. The {@link org.fogofwarlabs.sc4j.engine.rollback.RollbackSession} orchestrates a
 * {@link org.fogofwarlabs.sc4j.engine.timeline.Timeline}, its input history, its sender of the local inputs and its speed balance with the
 * shared session parts of {@code org.fogofwarlabs.sc4j.engine.session}.
 */
package org.fogofwarlabs.sc4j.engine.rollback;
