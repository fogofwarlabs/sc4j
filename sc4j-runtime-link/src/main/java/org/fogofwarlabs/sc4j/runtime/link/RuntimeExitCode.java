package org.fogofwarlabs.sc4j.runtime.link;

import org.jetbrains.annotations.Nullable;

/**
 * Lists the exit codes of the runtime process: the runtime ends with one of them, the launcher reads them to tell the user why a run ended. A
 * tool that runs to its end gives the process its own status instead.
 */
public enum RuntimeExitCode {
    /**
     * The run ended normally.
     */
    SUCCESS(0),
    /**
     * The mod failed while it ran.
     */
    RUN_FAILURE(1),
    /**
     * The command line, a path or the saved settings are invalid, for example a required setting has no value.
     */
    CONFIGURATION_ERROR(2),
    /**
     * The mod cannot be loaded or validated, or it refused the run: broken manifest, unsupported engine version, failing entry class, a mod
     * exception from the mod.
     */
    MOD_FAILURE(3);

    /**
     * Finds the exit code of a process exit status.
     *
     * @param status the process exit status
     * @return the exit code, or {@code null} for a status the runtime does not use (the process ended outside the runtime's control)
     */
    public static @Nullable RuntimeExitCode fromStatus(int status) {
        for (RuntimeExitCode exitCode : values()) {
            if (exitCode.status == status) {
                return exitCode;
            }
        }

        return null;
    }


    private final int status;

    /**
     * Creates a {@link RuntimeExitCode} instance.
     *
     * @param status the process exit status
     */
    RuntimeExitCode(int status) {
        this.status = status;
    }

    /**
     * @return the process exit status
     */
    public int getStatus() {
        return this.status;
    }
}
