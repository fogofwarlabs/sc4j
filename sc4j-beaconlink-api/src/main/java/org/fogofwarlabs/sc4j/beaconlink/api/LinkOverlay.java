package org.fogofwarlabs.sc4j.beaconlink.api;

import org.fogofwarlabs.sc4j.net.DatagramLink;
import org.fogofwarlabs.sc4j.net.DatagramPorts;
import org.fogofwarlabs.sc4j.net.GameNetwork;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Closeable;
import java.util.List;

/**
 * Carries datagrams by participant over the channels of a Beacon.Link session: the overlay under the engine's network protocols, which
 * {@link LinkNetwork} offers as a {@link GameNetwork}. It holds a channel to every participant added to it; the members of a room add each
 * other (a full mesh), so a pair without a direct path finds a relay among them, and whether a datagram goes directly or through a relay is
 * hidden. Several protocols share the channels through ports ({@link DatagramPorts}): each protocol opens its own port ({@link #openPort}), a
 * datagram carries the port number and reaches only that port's link; a datagram of a port nobody opened, or of a participant not added, is
 * dropped. The engine's ports and the mod ports are those of {@link GameNetwork}.
 * <p>
 * A participant the overlay keeps ({@link #keepParticipant}) gets a new channel whenever its channel closes, so that a lost connection is
 * repaired instead of ending; a running game keeps its participants until its transport reports their departure, while a lobby only adds them.
 * A kept participant whose channel closed before it opened, such as one whose program ended, is lost ({@link #isLost}) until a channel to it
 * opens.
 * <p>
 * The session's {@link BeaconLinkSession#poll()} carries out the channels' work; a port's receive takes what the channels received. The
 * overlay is used by the session's thread and closes with the session.
 */
public interface LinkOverlay extends Closeable {
    /**
     * @return the participant of the overlay's session
     */
    @NotNull LinkParticipant getParticipant();

    /**
     * @return the participants added to the overlay, in the order they were added
     */
    @NotNull List<@NotNull LinkParticipant> getParticipants();

    /**
     * @param participant the participant
     * @return the overlay's channel to the participant, or {@code null} if the participant was not added
     */
    @Nullable ParticipantChannel getChannel(@NotNull LinkParticipant participant);

    /**
     * Tells whether a kept participant is lost: a channel to it closed before it opened, and no channel to it opened since. A participant
     * that is not kept is never lost.
     *
     * @param participant the participant
     * @return {@code true} if the participant is kept and lost, {@code false} otherwise
     */
    boolean isLost(@NotNull LinkParticipant participant);


    /**
     * Adds a participant: the overlay takes the session's channel to it, or opens one ({@link BeaconLinkSession#openChannel}); the other
     * participant adds this one too. A participant whose channel closed gets a new channel. Adding a participant again does nothing more.
     *
     * @param participant the participant
     * @return the channel to the participant
     * @throws IllegalArgumentException if the participant is the session's own
     * @throws IllegalStateException    if the overlay is closed or the session holds the most channels it allows
     */
    @NotNull ParticipantChannel addParticipant(@NotNull LinkParticipant participant);

    /**
     * Keeps a participant: adds it ({@link #addParticipant}), and from then on the overlay opens a new channel to it whenever its channel
     * closes, at each {@link BeaconLinkSession#poll()} and at most once per reopen interval, until the participant is released
     * ({@link #releaseParticipant}) or removed. A kept participant whose channel closed before it opened is lost ({@link #isLost}) until a
     * channel to it opens. Keeping a participant again does nothing more.
     *
     * @param participant the participant
     * @return the channel to the participant
     * @throws IllegalArgumentException if the participant is the session's own
     * @throws IllegalStateException    if the overlay is closed or the session holds the most channels it allows
     */
    @NotNull ParticipantChannel keepParticipant(@NotNull LinkParticipant participant);

    /**
     * Releases a kept participant: the overlay no longer reopens its channel, which stays until it closes or the participant is removed.
     * Releasing a participant that is not kept does nothing.
     *
     * @param participant the participant
     */
    void releaseParticipant(@NotNull LinkParticipant participant);

    /**
     * Removes a participant and closes its channel; a kept participant is released. Removing a participant that was not added does nothing.
     *
     * @param participant the participant
     */
    void removeParticipant(@NotNull LinkParticipant participant);

    /**
     * Opens a port: the link sends datagrams of the port to the added participants and receives theirs. A datagram to a participant whose
     * channel is not open is lost; a datagram is at most the link's maximum length, a channel's payload less the port number. Closing the
     * link closes the port.
     *
     * @param port the port number, {@code 0} to {@value DatagramPorts#MAXIMUM_PORT}
     * @return the port's link
     * @throws IllegalArgumentException if the port number is out of range
     * @throws IllegalStateException    if the port is open already or the overlay is closed
     */
    @NotNull DatagramLink<@NotNull LinkParticipant> openPort(int port);

    /**
     * Closes the overlay: its ports and the channels of its participants. Calling it again does nothing.
     */
    @Override
    void close();
}
