package org.fogofwarlabs.sc4j.engine.net.game;

import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.jetbrains.annotations.NotNull;

/**
 * Holds one message a participant of a running game sent to this machine over {@link PeerMessages}: its sender, its channel and its bytes.
 */
public final class PeerMessage {
    private final @NotNull LockstepPeer sender;
    private final int channel;
    private final byte @NotNull [] bytes;

    /**
     * Creates a {@link PeerMessage} instance.
     *
     * @param sender  the participant that sent the message
     * @param channel the channel of the message
     * @param bytes   the message bytes, which the message keeps
     */
    public PeerMessage(@NotNull LockstepPeer sender, int channel, byte @NotNull [] bytes) {
        this.sender  = sender;
        this.channel = channel;
        this.bytes   = bytes;
    }

    /**
     * @return the participant that sent the message
     */
    public @NotNull LockstepPeer getSender() {
        return this.sender;
    }

    /**
     * @return the channel of the message
     */
    public int getChannel() {
        return this.channel;
    }

    /**
     * @return the message bytes, not copied
     */
    public byte @NotNull [] getBytes() {
        return this.bytes;
    }

    /**
     * @return the sender, the channel and the length of the message, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return "message of " + this.sender + " on channel " + this.channel + " (" + this.bytes.length + " bytes)";
    }
}
