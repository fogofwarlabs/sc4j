package org.fogofwarlabs.sc4j.engine.script;

import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.jetbrains.annotations.NotNull;

/**
 * Receives the pauses of a {@link ScriptDebugger}. Both methods run on the machine's thread while the paused call waits; they may operate the
 * debugger and resume the code, and must not wait for other threads.
 */
public interface ScriptDebugListener {
    /**
     * Called when the code pauses.
     *
     * @param pause the pause
     */
    @OpenToMods("Hands events to the inspector of the run.")
    void onPaused(@NotNull ScriptPause pause);

    /**
     * Called when the code resumes after a pause.
     *
     * @param pause the pause, which has ended
     */
    @OpenToMods("Hands events to the inspector of the run.")
    void onResumed(@NotNull ScriptPause pause);
}
