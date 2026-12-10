package org.fogofwarlabs.sc4j.engine.column;

/**
 * Defines which machines the values of a pool column are the same on, and so which part of the state hash and snapshot holds them
 * ({@link ColumnKey#getScope()}, {@link ColumnKey#withScope}). A content table treats every column as shared.
 */
public enum ColumnScope {
    /**
     * The values are the same on every machine that runs the game with the same inputs; the state hash and the shared part of the snapshot
     * hold them. The default scope of a key.
     */
    SHARED,
    /**
     * The values belong to this machine only. The state hash and the snapshot leave them out, and a restore leaves them as they are.
     */
    LOCAL,
    /**
     * The values belong to this machine only and the local section of the snapshot carries them. The state hash and the shared part of the
     * snapshot leave them out; a restore of the shared part only leaves them as they are.
     */
    RESTORED_LOCAL
}
