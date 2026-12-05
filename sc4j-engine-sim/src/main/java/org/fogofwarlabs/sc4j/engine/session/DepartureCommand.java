package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.lockstep.DepartureKind;
import org.fogofwarlabs.sc4j.engine.lockstep.PeerDeparture;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the decoded payload of one command of the {@link DepartureCommandType}: how a participant left a network session and the departure
 * reason it sent, as the session's transport reported the departure ({@link PeerDeparture}). The command's player names the participant.
 * <p>
 * A command is immutable.
 */
public final class DepartureCommand {
    private final @NotNull DepartureKind kind;
    private final int reason;

    /**
     * Creates a {@link DepartureCommand} instance.
     *
     * @param kind   how the participant left
     * @param reason the departure reason it sent, the session's own code, or {@link PeerDeparture#NO_REASON}
     */
    public DepartureCommand(@NotNull DepartureKind kind, int reason) {
        this.kind   = kind;
        this.reason = reason;
    }

    /**
     * @return how the participant left
     */
    public @NotNull DepartureKind getKind() {
        return this.kind;
    }

    /**
     * @return the departure reason the participant sent, the session's own code, or {@link PeerDeparture#NO_REASON}
     */
    public int getReason() {
        return this.reason;
    }


    /**
     * @return the kind and the reason, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.kind + " (" + this.reason + ")";
    }
}
