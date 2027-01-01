package org.fogofwarlabs.sc4j.base.permission;

/**
 * Names what the user decided about a {@link Permission} in a run.
 */
public enum PermissionStatus {
    /**
     * The user allowed it, or it needs no answer.
     */
    GRANTED,
    /**
     * The user refused it, or nobody could be asked. It stays refused until the run ends.
     */
    DENIED,
    /**
     * The user was not asked yet.
     */
    UNDECIDED
}
