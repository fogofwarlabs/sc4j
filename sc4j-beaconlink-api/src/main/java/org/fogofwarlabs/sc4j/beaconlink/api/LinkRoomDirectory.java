package org.fogofwarlabs.sc4j.beaconlink.api;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.net.discovery.FoundRoom;
import org.fogofwarlabs.sc4j.net.discovery.JoinRefusal;
import org.fogofwarlabs.sc4j.net.discovery.RoomDescription;
import org.fogofwarlabs.sc4j.net.discovery.RoomDirectory;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Lists the rooms of a Beacon.Link network: the engine's {@link RoomDirectory} of a {@link LinkNetwork}. A published room is a
 * {@link HostedRoom} of the network's session, kept at its nodes; a search lists the rooms of the run's mod topic at the nodes
 * ({@link LinkRoomSearch}); a join opens the channel to the room's host, whose session checks the session identity and the password before
 * the channel opens, and shows the channel's state and failure ({@link LinkRoomJoin}). The directory's poll hands every
 * participant whose join a published room accepted to the directory's {@link LinkAdmission}, which may apply a game's own rules, such as a
 * member cap or an address the game assigns each member; an admitted participant joins the overlay, and a refused participant's channel is
 * closed. A guest's lobby reads the channel's refusal from the join and greets without the password, which the host's lobby does not check
 * again ({@link HostedRoom#isCheckingPassword()}).
 * <p>
 * The directory is used by the session's thread; the network polls the session.
 */
public final class LinkRoomDirectory implements RoomDirectory<LinkParticipant> {
    private static final @NotNull Logger LOGGER = Logger.of(LinkRoomDirectory.class);

    private final @NotNull LinkNetwork network;
    private final @NotNull LinkAdmission admission;

    private final @NotNull List<@NotNull HostedRoom> rooms;
    private boolean closed;

    /**
     * Creates a {@link LinkRoomDirectory} instance over a network's session that admits every participant whose join a published room accepted.
     *
     * @param network the network, whose session publishes, searches and joins the rooms; the caller polls and closes it
     */
    public LinkRoomDirectory(@NotNull LinkNetwork network) {
        this(network, LinkAdmission.ALL);
    }

    /**
     * Creates a {@link LinkRoomDirectory} instance over a network's session.
     *
     * @param network   the network, whose session publishes, searches and joins the rooms; the caller polls and closes it
     * @param admission the decision on each participant whose join a published room accepted
     */
    public LinkRoomDirectory(@NotNull LinkNetwork network, @NotNull LinkAdmission admission) {
        this.network   = network;
        this.admission = admission;

        this.rooms  = new ArrayList<>();
        this.closed = false;
    }


    /**
     * Starts publishing a room at the session's nodes ({@link BeaconLinkSession#publishRoom(RoomDescription, String)}).
     *
     * @param description the room's description; its privacy follows from the password
     * @param password    the password a guest must prove, empty for a public room
     * @return the published room, a {@link HostedRoom}
     * @throws IllegalArgumentException if a name is longer than the room advertisement allows
     * @throws IllegalStateException    if the directory is closed
     */
    @Override
    public @NotNull HostedRoom publish(@NotNull RoomDescription description, @NotNull String password) {
        this.checkOpen();

        HostedRoom room = this.network.getSession().publishRoom(description, password);

        this.rooms.add(room);

        return room;
    }

    /**
     * Starts a search for the rooms of the run's mod at the session's nodes ({@link BeaconLinkSession#searchRooms()}).
     *
     * @return the search, a {@link LinkRoomSearch}
     * @throws IllegalStateException if the directory is closed
     */
    @Override
    public @NotNull LinkRoomSearch search() {
        this.checkOpen();

        return this.network.getSession().searchRooms();
    }

    /**
     * Joins a room: opens the channel to its host with the join request ({@link BeaconLinkSession#joinRoom(FoundRoom, String)}), which replaces
     * a channel the session already has to the host, and adds the host to the overlay. A channel the overlay cannot take is closed.
     *
     * @param room     the room
     * @param password the password of a private room, ignored for a public room
     * @return the join over the channel to the host: its refusal, state and failure are the channel's
     * @throws IllegalArgumentException if the room is the session's own
     * @throws IllegalStateException    if the session holds the most channels it allows, or the overlay or the directory is closed
     */
    @Override
    public @NotNull LinkRoomJoin join(@NotNull FoundRoom<LinkParticipant> room, @NotNull String password) {
        this.checkOpen();

        ParticipantChannel channel = this.network.getSession().joinRoom(room, password);

        try {
            this.network.getReachability().connect(channel.getPeer());
        } catch (IllegalStateException exception) {
            channel.close();

            throw exception;
        }

        return new LinkRoomJoin(channel);
    }

    /**
     * Hands the participants whose join a published room accepted to the admission: adds an admitted participant to the overlay and closes the
     * channel of a refused one with the refusal ({@link ParticipantChannel#refuse}). An admitted participant the overlay cannot take (the overlay
     * is closed or the session holds the most channels it allows) has its channel closed too; the failure is logged and reported to the admission
     * ({@link LinkAdmission#onAdmissionFailed}), and the poll goes on with the other participants. Then forgets the withdrawn rooms.
     */
    @Override
    public void poll() {
        for (HostedRoom room : this.rooms) {
            for (ParticipantChannel accepted = room.acceptChannel(); accepted != null; accepted = room.acceptChannel()) {
                JoinRefusal refusal = this.admission.findRefusal(room, accepted);

                if (refusal == null) {
                    this.addParticipant(room, accepted);
                } else {
                    accepted.refuse(refusal);
                }
            }
        }

        this.rooms.removeIf(HostedRoom::isWithdrawn);
    }

    private void addParticipant(@NotNull HostedRoom room, @NotNull ParticipantChannel channel) {
        try {
            this.network.getReachability().connect(channel.getPeer());
        } catch (IllegalStateException exception) {
            channel.close();
            LOGGER.warning("ROOM GUEST NOT ADDED: {0} ({1})", channel.getPeer(), exception.getMessage());
            this.admission.onAdmissionFailed(room, channel, exception);
        }
    }

    private void checkOpen() {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The room directory is closed.");
        }
    }


    /**
     * Withdraws the published rooms; the session stays open. Calling it again does nothing.
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;

        for (HostedRoom room : this.rooms) {
            room.withdraw();
        }

        this.rooms.clear();
    }
}
