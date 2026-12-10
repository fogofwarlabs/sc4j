package org.fogofwarlabs.sc4j.engine.lockstep;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Checks a received turn against the local simulation: the sync value the turn carries, such as a state hash, is compared with the local
 * value of the same point.
 * <p>
 * Determinism contract: a check only reads the turn and the local sync values; it changes no simulation state.
 */
@FunctionalInterface
public interface SyncCheck {
    /**
     * Checks one received turn.
     *
     * @param turn the received turn
     * @return what did not match, or {@code null} if the turn matches or carries no sync value
     */
    @Nullable SyncMismatch check(@NotNull PeerTurn turn);
}
