package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.lockstep.PeerDeparture;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the decoded payload of one command of the {@link DepartureCommandType}: it has none, the participant who plays the command's player left
 * the session. Every command is the shared {@link #INSTANCE}.
 * <p>
 * How the participant left and the reason it sent stay with the session ({@link PeerDeparture}): they may differ between machines, the command
 * does not.
 */
public final class DepartureCommand {
    /**
     * The departure command.
     */
    public static final @NotNull DepartureCommand INSTANCE = new DepartureCommand();

    private DepartureCommand() {
    }
}
