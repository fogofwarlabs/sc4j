package org.fogofwarlabs.sc4j.beaconlink.api;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.fogofwarlabs.sc4j.net.discovery.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Finds, hosts and joins rooms on Beacon.Link: one session of the run's {@link BeaconLink} that the room list and the rooms share. The room list
 * starts once a node registered the session and searches every {@value #SEARCH_INTERVAL_MILLIS} ms.
 * <p>
 * The session, with the friends and chat of its community, goes on during a room and after it. An open room keeps the session after the room network
 * closed; the last of them closes it.
 */
public final class LinkRoomNetwork implements RoomNetwork<LinkParticipant> {
    /**
     * The least time between the starts of two room searches, in milliseconds.
     */
    public static final long SEARCH_INTERVAL_MILLIS = 5_000L;

    private static final @NotNull Logger LOGGER = Logger.of(LinkRoomNetwork.class);

    private final @NotNull BeaconLink beaconLink;
    private final @NotNull LinkAdmission admission;

    private @Nullable BeaconLinkSession session;
    private @Nullable RoomList<LinkParticipant> list;
    private int openRooms;

    private @Nullable String failure;
    private boolean closed;

    /**
     * Creates a {@link LinkRoomNetwork} instance whose hosted rooms take every participant they accept, and opens its session.
     *
     * @param beaconLink the Beacon.Link of the run
     */
    public LinkRoomNetwork(@NotNull BeaconLink beaconLink) {
        this(beaconLink, LinkAdmission.ALL);
    }

    /**
     * Creates a {@link LinkRoomNetwork} instance and opens its session. A session that cannot be opened fails the network ({@link #getState()}).
     *
     * @param beaconLink the Beacon.Link of the run
     * @param admission  the decision on each participant whose join a hosted room accepted
     */
    public LinkRoomNetwork(@NotNull BeaconLink beaconLink, @NotNull LinkAdmission admission) {
        this.beaconLink = beaconLink;
        this.admission  = admission;

        this.session   = null;
        this.list      = null;
        this.openRooms = 0;

        this.failure = null;
        this.closed  = false;

        this.open();
    }

    /**
     * Finds the session the network opened, for its nodes and its community; the network polls and closes it.
     *
     * @return the session, or {@code null} while none is open
     */
    public @Nullable BeaconLinkSession findSession() {
        return this.session;
    }

    /**
     * @return {@link RoomNetworkState#READY} while a node is registered, {@link RoomNetworkState#CONNECTING} while none is,
     *         {@link RoomNetworkState#FAILED} after the session failed or the account signed out, {@link RoomNetworkState#CLOSED} once closed
     */
    @Override
    public @NotNull RoomNetworkState getState() {
        BeaconLinkSession current = this.session;

        if (this.closed) {
            return RoomNetworkState.CLOSED;
        }

        if (current == null || current.findFailure() == LinkFailure.SIGNED_OUT) {
            return RoomNetworkState.FAILED;
        }

        return current.isRegistered() ? RoomNetworkState.READY : RoomNetworkState.CONNECTING;
    }

    /**
     * Describes why the network does not reach anybody.
     *
     * @param locale the language of the text
     * @return the reason to show, or {@code null} if nothing failed
     */
    @Override
    public @Nullable String describeFailure(@NotNull Locale locale) {
        BeaconLinkSession current = this.session;
        LinkFailure linkFailure = current == null ? null : current.findFailure();

        return linkFailure != null ? linkFailure.get(locale) : this.failure;
    }

    /**
     * @return the rooms of the last complete search, the ones this machine can join first, then those of another version of the mod
     */
    @Override
    public @NotNull List<@NotNull FoundRoom<LinkParticipant>> getRooms() {
        RoomList<LinkParticipant> current = this.list;

        return current == null ? List.of() : current.getRooms();
    }

    /**
     * @return {@code true} if the last complete search could ask nobody, {@code false} otherwise
     */
    @Override
    public boolean isSearchFailed() {
        RoomList<LinkParticipant> current = this.list;

        return current != null && current.isFailed();
    }


    /**
     * Polls the session and carries out the searches of the room list. A session whose socket fails is closed.
     *
     * @return {@code true} if a search was completed, {@code false} otherwise
     */
    @Override
    public boolean update() {
        BeaconLinkSession current = this.session;

        if (current == null || this.closed) {
            return false;
        }

        try {
            current.poll();
        } catch (IOException exception) {
            this.fail(exception);
            this.discard(current);

            return false;
        }

        RoomList<LinkParticipant> searched = this.list;

        if (searched != null) {
            return searched.update();
        }

        if (current.isRegistered()) {
            LinkNetwork network = new LinkNetwork(current, () -> {
            });

            this.list = new RoomList<>(new LinkRoomDirectory(network), NetworkClock.SYSTEM, SEARCH_INTERVAL_MILLIS);
        }

        return false;
    }

    /**
     * Searches again at once, or opens a new session if the last one failed or its account signed out. Does nothing while no node is registered or once closed.
     */
    @Override
    public void refresh() {
        BeaconLinkSession used = this.session;

        if (used != null && !this.closed && used.findFailure() == LinkFailure.SIGNED_OUT) {
            this.discard(used);
        }

        RoomList<LinkParticipant> current = this.list;

        if (current != null) {
            current.refresh();
        } else if (this.session == null && !this.closed) {
            this.open();
        }
    }

    /**
     * Opens the connection of a room this machine hosts, over the session.
     *
     * @return the connection, which the caller closes
     * @throws IllegalStateException if no node is registered or the network is closed
     */
    @Override
    public @NotNull RoomConnection<LinkParticipant> openHost() {
        return this.connect();
    }

    /**
     * Opens the connection to a room of another machine, over the session.
     *
     * @param host the participant that hosts the room
     * @return the connection, which the caller closes
     * @throws IllegalStateException if no node is registered or the network is closed
     */
    @Override
    public @NotNull RoomConnection<LinkParticipant> openGuest(@NotNull LinkParticipant host) {
        return this.connect();
    }

    private @NotNull RoomConnection<LinkParticipant> connect() {
        BeaconLinkSession current = this.session;

        if (current == null || this.closed || !current.isRegistered()) {
            throw Exceptions.newIllegalStateException("Beacon.Link is not connected.");
        }

        LinkNetwork network = new LinkNetwork(current, () -> this.onRoomClosed(current));

        this.openRooms++;

        return new RoomConnection<>(network, new LinkRoomDirectory(network, this.admission));
    }

    /**
     * Closes a session that reaches nobody any more, with the rooms open over it.
     */
    private void discard(@NotNull BeaconLinkSession used) {
        this.session   = null;
        this.list      = null;
        this.openRooms = 0;

        used.close();
    }

    private void onRoomClosed(@NotNull BeaconLinkSession used) {
        if (used != this.session) {
            return;
        }

        this.openRooms--;

        this.closeUnusedSession();
    }

    private void closeUnusedSession() {
        BeaconLinkSession current = this.session;

        if (current == null || !this.closed || this.openRooms > 0) {
            return;
        }

        this.session = null;

        current.close();
    }

    private void open() {
        try {
            this.session = this.beaconLink.open();
            this.failure = null;
        } catch (IOException | IllegalArgumentException exception) {
            this.fail(exception);
        }
    }

    private void fail(@NotNull Exception exception) {
        LOGGER.warning("BEACON.LINK: the session of the rooms failed: {0}", exception.getMessage());

        this.failure = Objects.requireNonNullElse(exception.getMessage(), exception.toString());
    }


    /**
     * Closes the network, and its session unless a room still uses it. Calling it again does nothing.
     */
    @Override
    public void close() {
        this.closed = true;
        this.list   = null;

        this.closeUnusedSession();
    }
}
