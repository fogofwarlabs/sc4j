package org.fogofwarlabs.sc4j.engine.column;

/**
 * Says which machines the values of a column of a pool are the same on, and so whether the state hash and which part of the state snapshot
 * hold them ({@link ColumnKey#getScope()}, {@link ColumnKey#withScope}). A content table treats every column as shared.
 */
public enum ColumnScope {
    /**
     * The values are the same on every machine that runs the game with the same inputs: the pool's state hash and the shared part of its
     * snapshot hold them. The scope of a key unless another is asked for.
     */
    SHARED,
    /**
     * The column holds one value of this machine's own per entity beside the shared state, such as a mark of this machine's view on a shared
     * unit: the state hash and the snapshot leave it out, and a restore leaves its values as they are.
     */
    LOCAL,
    /**
     * A local column whose values the local section of the snapshot carries, such as a mark of this machine's interface that the tick code
     * writes on a shared unit: the state hash and the shared part of the snapshot leave it out, a restore on this machine reads its values back
     * with the shared state, and a restore of the shared part only leaves them as they are.
     */
    RESTORED_LOCAL
}
