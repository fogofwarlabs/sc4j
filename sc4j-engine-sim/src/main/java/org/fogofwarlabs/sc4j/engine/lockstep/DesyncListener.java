package org.fogofwarlabs.sc4j.engine.lockstep;

import org.jetbrains.annotations.NotNull;

/**
 * Receives the desyncs a {@link DesyncMonitor} detects: participants whose sent sync value does not match the one of this machine.
 */
@FunctionalInterface
public interface DesyncListener {
    /**
     * Called when a participant's sync value does not match the simulation of this machine.
     *
     * @param mismatch      what was checked and did not match
     * @param currentTick   the tick about to run when the sync value was checked
     * @param mismatchCount the number of mismatches detected so far, this one included
     */
    void onDesync(@NotNull SyncMismatch mismatch, int currentTick, int mismatchCount);
}
