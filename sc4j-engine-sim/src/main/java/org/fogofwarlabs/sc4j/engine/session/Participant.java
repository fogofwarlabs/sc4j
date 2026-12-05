package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds one participant of a network game on this machine: its peer on the transport and the player of this machine's game it plays, or none
 * for an observer, whose inputs carry no command. Several participants may play the same player.
 * <p>
 * A participant is immutable; a {@link SessionRoster} holds the participants of one session in execution order.
 */
public final class Participant {
    private final @NotNull LockstepPeer peer;
    private final @Nullable Player player;

    /**
     * Creates a {@link Participant} instance.
     *
     * @param peer   the participant's peer on the transport
     * @param player the player of this machine's game the participant plays, or {@code null} for an observer
     */
    public Participant(@NotNull LockstepPeer peer, @Nullable Player player) {
        this.peer   = peer;
        this.player = player;
    }

    /**
     * @return the participant's peer on the transport
     */
    public @NotNull LockstepPeer getPeer() {
        return this.peer;
    }

    /**
     * @return the player of this machine's game the participant plays, or {@code null} for an observer
     */
    public @Nullable Player getPlayer() {
        return this.player;
    }

    /**
     * @return {@code true} if the participant plays no player and only watches, {@code false} otherwise
     */
    public boolean isObserver() {
        return this.player == null;
    }


    /**
     * @return the peer and the player, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return "Participant[" + this.peer + ", " + (this.player == null ? "observer" : this.player) + "]";
    }
}
