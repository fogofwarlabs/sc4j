package org.fogofwarlabs.sc4j.engine.script;

import org.jetbrains.annotations.NotNull;

/**
 * Receives the pauses of a {@link ScriptDebugger}. Both methods run on the machine's thread while the paused call waits; they may operate the
 * debugger at once, also resume the code, but return without waiting for other threads.
 */
public interface ScriptDebugListener {
    /**
     * Called when the code pauses.
     *
     * @param pause the pause
     */
    void onPaused(@NotNull ScriptPause pause);

    /**
     * Called when the code resumes after a pause.
     *
     * @param pause the pause, which has ended
     */
    void onResumed(@NotNull ScriptPause pause);
}
