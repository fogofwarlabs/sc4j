package org.fogofwarlabs.sc4j.manifest.version;

/**
 * Lists how a running version stands against the latest release of its repository ({@link ReleaseStatus}).
 */
public enum ReleaseState {
    /**
     * The latest release is being read.
     */
    CHECKING,
    /**
     * No release is newer than the running version.
     */
    UP_TO_DATE,
    /**
     * A release is newer than the running version.
     */
    UPDATE_AVAILABLE,
    /**
     * The latest release is not known: the read failed (no network, no answer, no release) or nothing was read.
     */
    UNKNOWN;

    /**
     * @return {@code true} if the latest release is known in this state, {@code false} otherwise
     */
    public boolean isLatestKnown() {
        return this == UP_TO_DATE || this == UPDATE_AVAILABLE;
    }
}
