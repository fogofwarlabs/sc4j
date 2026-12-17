package org.fogofwarlabs.sc4j.engine.lockstep;

import org.jetbrains.annotations.NotNull;

/**
 * Supplies the local participant's outgoing turns: each call takes the commands queued since the previous call as the next turn.
 */
@FunctionalInterface
public interface TurnSource {
    /**
     * Takes the next outgoing turn and clears the queued commands.
     *
     * @return the turn bytes, which the source may reuse at its next call
     */
    byte @NotNull [] takeTurn();
}
