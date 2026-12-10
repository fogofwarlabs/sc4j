/**
 * Defines the tick-stamped network session ({@link org.fogofwarlabs.sc4j.engine.rollback.RollbackSession}): every participant sends one input
 * per tick over a {@link org.fogofwarlabs.sc4j.engine.session.TickInputTransport}.
 * <p>
 * Each machine chooses its own input delay and mode within the session's {@link org.fogofwarlabs.sc4j.engine.session.SessionRules}
 * ({@link org.fogofwarlabs.sc4j.engine.rollback.DelayPolicy}, by default {@link org.fogofwarlabs.sc4j.engine.rollback.AdaptiveDelayPolicy}). In
 * delay mode it waits for missing inputs; in rollback mode it predicts them ({@link org.fogofwarlabs.sc4j.engine.rollback.InputPrediction}) and
 * rolls back on a wrong prediction. Both give the same confirmed game.
 */
package org.fogofwarlabs.sc4j.engine.rollback;
