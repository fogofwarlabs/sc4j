package org.fogofwarlabs.sc4j.engine.simulation;

/**
 * Represents one write of the client to local state between ticks, such as a change of the local person's selection: the game's
 * {@link LocalActionJournal} applies it and, after a restore undid it, applies it again before the run of its tick.
 * <p>
 * Determinism contract: an action takes the values it writes when it is made and writes only local state of this machine; applying it again
 * on the same local state gives the same result.
 */
@FunctionalInterface
public interface LocalAction {
    /**
     * Writes the values of the action to the local state.
     */
    void apply();
}
