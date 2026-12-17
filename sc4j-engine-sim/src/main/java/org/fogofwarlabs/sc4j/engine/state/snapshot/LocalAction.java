package org.fogofwarlabs.sc4j.engine.state.snapshot;

/**
 * Represents one write of the client to local state between ticks, applied through a {@link LocalActionJournal}.
 * <p>
 * Determinism contract: an action captures its values when it is made and writes only local state of this machine; applying it again on the
 * same local state gives the same result.
 */
@FunctionalInterface
public interface LocalAction {
    /**
     * Writes the values of the action to the local state.
     */
    void apply();
}
