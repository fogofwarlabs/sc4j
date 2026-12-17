package org.fogofwarlabs.sc4j.engine.lockstep;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Detects desyncs of a lockstep session: checks every received turn with a {@link SyncCheck}, counts the mismatches and reports each one to a
 * {@link DesyncListener}. A mismatch does not stop the session.
 */
public final class DesyncMonitor {
    private final @NotNull SyncCheck check;
    private final @Nullable DesyncListener listener;

    private int mismatchCount;

    /**
     * Creates a {@link DesyncMonitor} instance without mismatches.
     *
     * @param check    the check of the received turns
     * @param listener the receiver of the detected desyncs, or {@code null} to only count them
     */
    public DesyncMonitor(@NotNull SyncCheck check, @Nullable DesyncListener listener) {
        this.check    = check;
        this.listener = listener;

        this.mismatchCount = 0;
    }

    /**
     * @return the number of mismatches counted so far by {@link #check} and {@link #report}
     */
    public int getMismatchCount() {
        return this.mismatchCount;
    }


    /**
     * Checks one received turn and reports a mismatch.
     *
     * @param turn the received turn
     * @param tick the tick about to run
     * @return {@code true} if the turn matches or carries no sync value, {@code false} otherwise
     */
    public boolean check(@NotNull PeerTurn turn, int tick) {
        SyncMismatch mismatch = this.check.check(turn);

        if (mismatch == null) {
            return true;
        }

        this.report(mismatch, tick);

        return false;
    }

    /**
     * Counts and reports a mismatch that the session found itself.
     *
     * @param mismatch    what was checked and did not match
     * @param currentTick the tick about to run
     */
    public void report(@NotNull SyncMismatch mismatch, int currentTick) {
        this.mismatchCount++;

        DesyncListener desyncListener = this.listener;

        if (desyncListener != null) {
            desyncListener.onDesync(mismatch, currentTick, this.mismatchCount);
        }
    }
}
