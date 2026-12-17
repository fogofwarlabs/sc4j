package org.fogofwarlabs.sc4j.engine.lockstep;

import org.jetbrains.annotations.NotNull;

/**
 * Holds one participant's turn as a {@link LockstepTransport} received it: the sending participant and the turn bytes, kept without copying. A
 * transport may reuse the instance for a participant at every receive ({@link #setTurn}).
 */
public final class PeerTurn {
    private final @NotNull LockstepPeer peer;

    private byte @NotNull [] turn;

    /**
     * Creates a {@link PeerTurn} instance.
     *
     * @param peer the sending participant
     * @param turn the turn bytes, kept without copying
     */
    public PeerTurn(@NotNull LockstepPeer peer, byte @NotNull [] turn) {
        this.peer = peer;
        this.turn = turn;
    }

    /**
     * @return the sending participant
     */
    public @NotNull LockstepPeer getPeer() {
        return this.peer;
    }

    /**
     * @return the turn bytes, without copying
     */
    public byte @NotNull [] getTurn() {
        return this.turn;
    }

    /**
     * Sets the turn bytes of the next receive.
     *
     * @param turn the turn bytes, kept without copying
     */
    public void setTurn(byte @NotNull [] turn) {
        this.turn = turn;
    }
}
