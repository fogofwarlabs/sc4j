package org.fogofwarlabs.sc4j.engine.replay;

/**
 * Holds one state hash checkpoint of an {@link EngineReplay}: the state hash of a tick, between ticks before the tick's commands.
 */
final class StateCheckpoint {
    private final int tick;
    private final long stateHash;

    /**
     * Creates a {@link StateCheckpoint} instance.
     *
     * @param tick      the tick the hash belongs to, counted from {@code 0}
     * @param stateHash the state hash of the game there
     */
    StateCheckpoint(int tick, long stateHash) {
        this.tick      = tick;
        this.stateHash = stateHash;
    }

    /**
     * @return the tick the hash belongs to, counted from {@code 0}
     */
    int getTick() {
        return this.tick;
    }

    /**
     * @return the state hash of the tick
     */
    long getStateHash() {
        return this.stateHash;
    }
}
