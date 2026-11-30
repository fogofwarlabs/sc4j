package org.fogofwarlabs.sc4j.engine.net.beaconlink;

import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.net.DatagramLink;
import org.fogofwarlabs.sc4j.engine.net.DatagramLockstepTransport;
import org.fogofwarlabs.sc4j.engine.net.NetworkClock;
import org.fogofwarlabs.sc4j.engine.net.TransportTimeouts;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Carries the turns of a lockstep session over a port of a Beacon.Link overlay ({@link LinkOverlay#GAME_PORT}): the engine's lockstep
 * transport ({@link DatagramLockstepTransport}) between Beacon.Link participants, each reached on its channel, directly or through a relay. A
 * datagram from another participant than the sender is ignored. The wire format, the resends, the departures and the drop agreement are those
 * of {@link DatagramLockstepTransport}, the same as on a local network; a datagram is at most {@value LinkOverlay#MAXIMUM_DATAGRAM_LENGTH}
 * bytes.
 * <p>
 * The transport keeps the other participants in the overlay ({@link LinkOverlay#keepParticipant}) from its creation until it reports their
 * departure, and releases all of them once it reports the local participant's drop: a channel lost meanwhile is opened again, so only the
 * transport's timeouts and a person's drop decide a departure.
 */
public final class LinkLockstepTransport extends DatagramLockstepTransport<LinkParticipant> {
    private final @NotNull LinkOverlay overlay;
    private final @NotNull List<@NotNull LinkParticipant> keptParticipants;

    /**
     * Creates a {@link LinkLockstepTransport} instance before the first turn and keeps the other participants in the overlay.
     * <p>
     * The participants must not be empty, must name each participant once with a peer number up to {@code 0xFFFF} and must include the local
     * participant.
     *
     * @param overlay      the overlay of this machine's Beacon.Link session, which opened the port
     * @param port         this machine's port of the overlay, which the caller closes after the session
     * @param clock        the clock of the resends and timeouts
     * @param timeouts     the timing
     * @param sessionId    the id of the session, the same on every machine (the lobby's), which tells its datagrams from others
     * @param participants every participant in execution order with its Beacon.Link participant, the local one included; copied
     * @param localPeer    the local participant, one of the participants
     * @throws IllegalArgumentException if the participants break these rules
     * @throws IllegalStateException    if the overlay is closed or the session holds the most channels it allows
     */
    public LinkLockstepTransport(@NotNull LinkOverlay overlay, @NotNull DatagramLink<@NotNull LinkParticipant> port, @NotNull NetworkClock clock,
                                 @NotNull TransportTimeouts timeouts, int sessionId, @NotNull List<@NotNull LinkPeer> participants,
                                 @NotNull LockstepPeer localPeer) {
        super(port, LinkOverlay.MAXIMUM_DATAGRAM_LENGTH, clock, timeouts, sessionId, participants, localPeer);

        this.overlay          = overlay;
        this.keptParticipants = new ArrayList<>(participants.size());

        for (LinkPeer participant : participants) {
            if (participant.getPeer() != localPeer) {
                overlay.keepParticipant(participant.getAddress());
                this.keptParticipants.add(participant.getAddress());
            }
        }
    }

    /**
     * Releases the departed participant in the overlay, or every kept participant at the local participant's drop.
     *
     * @param address the departed participant's Beacon.Link participant
     */
    @Override
    protected void onParticipantDeparted(@NotNull LinkParticipant address) {
        if (address.equals(this.overlay.getParticipant())) {
            for (LinkParticipant kept : this.keptParticipants) {
                this.overlay.releaseParticipant(kept);
            }

            this.keptParticipants.clear();
        } else if (this.keptParticipants.remove(address)) {
            this.overlay.releaseParticipant(address);
        }
    }
}
