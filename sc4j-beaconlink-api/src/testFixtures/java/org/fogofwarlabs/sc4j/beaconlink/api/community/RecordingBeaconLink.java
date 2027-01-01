package org.fogofwarlabs.sc4j.beaconlink.api.community;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.beaconlink.api.*;
import org.fogofwarlabs.sc4j.net.FirewallState;
import org.fogofwarlabs.sc4j.net.discovery.FoundRoom;
import org.fogofwarlabs.sc4j.net.discovery.RoomDescription;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Fakes Beacon.Link for tests of the community and room screens: every session it opens is registered at one node while that node observes an
 * address, its community part is a given session (for example a {@link RecordingCommunitySession}) and its room searches find a fixed list of
 * rooms at once. Nothing is bound or sent; publishing, joining and channels are refused.
 */
public final class RecordingBeaconLink implements BeaconLink {
    /**
     * The address the sessions' one node shows; nothing is sent to it.
     */
    public static final @NotNull String NODE_ADDRESS = "127.0.0.1:7455";

    private static final @NotNull String UNUSED_MESSAGE = "The recorded Beacon.Link publishes, joins and opens nothing.";
    private static final int PLAYER_KEY_BYTE = 0x5A;
    private static final long SESSION_CONNECTION = 0x5A5AL;
    /**
     * The id of the recorded account.
     */
    private static final @NotNull String ACCOUNT_ID = "5a5a5a5a5a5a5a5a";

    /**
     * Holds a node that registered the session.
     */
    private static final class Node implements LinkNode {
        private final @Nullable InetSocketAddress observedAddress;

        private Node(@Nullable InetSocketAddress observedAddress) {
            this.observedAddress = observedAddress;
        }

        /**
         * @return the node's address as listed, {@code host:port} with an IPv6 host in brackets
         */
        @Override
        public @NotNull String getAddress() {
            return NODE_ADDRESS;
        }

        /**
         * @return how the session stands with the node
         */
        @Override
        public @NotNull LinkNodeState getState() {
            return LinkNodeState.REGISTERED;
        }

        /**
         * @return the source address the node last observed for the session, or {@code null} if it never answered
         */
        @Override
        public @Nullable InetSocketAddress findObservedAddress() {
            return this.observedAddress;
        }
    }

    /**
     * Holds a room search that finds the fixed rooms at once: those without a join refusal are this run's, the others another version's.
     */
    private static final class FixedSearch implements LinkRoomSearch {
        private final @NotNull List<@NotNull FoundRoom<LinkParticipant>> rooms;

        private FixedSearch(@NotNull List<@NotNull FoundRoom<LinkParticipant>> rooms) {
            this.rooms = rooms;
        }

        /**
         * @return {@code true} if every source of rooms answered or failed, or the answer time passed, {@code false} otherwise
         */
        @Override
        public boolean isComplete() {
            return true;
        }

        /**
         * Returns the rooms of this machine's session identity found so far. The list is complete when {@link #isComplete()} is {@code true}.
         *
         * @return the rooms, in the order the network lists them
         */
        @Override
        public @NotNull List<@NotNull FoundRoom<LinkParticipant>> getRooms() {
            return this.rooms.stream().filter(room -> room.findJoinRefusal() == null).toList();
        }

        /**
         * Returns the rooms of another version or content of the run's mod found so far, each with the refusal its host gives this machine
         * ({@link FoundRoom#findJoinRefusal()}). The list is complete when {@link #isComplete()} is {@code true}.
         *
         * @return the rooms, in the order the network lists them
         */
        @Override
        public @NotNull List<@NotNull FoundRoom<LinkParticipant>> getOtherRooms() {
            return this.rooms.stream().filter(room -> room.findJoinRefusal() != null).toList();
        }

        /**
         * @return why no node could be searched, or {@code null} while the search runs or if at least one node answered
         */
        @Override
        public @Nullable LinkFailure findFailure() {
            return null;
        }
    }

    /**
     * Holds a session at one node whose community part is the given one; its searches find the fixed rooms and it opens no channels.
     */
    private final class Session implements BeaconLinkSession {
        private final @NotNull CommunitySession community;
        private final @NotNull List<@NotNull FoundRoom<LinkParticipant>> rooms;

        private final @NotNull LinkParticipant participant;

        private boolean closed;

        private Session(@NotNull CommunitySession community, @NotNull List<@NotNull FoundRoom<LinkParticipant>> rooms) {
            this.community = community;
            this.rooms     = rooms;

            this.participant = LinkParticipant.of(createPlayer(), SESSION_CONNECTION);

            this.closed = false;
        }

        /**
         * Returns the participant of this session, which every node, room and channel of the session names. Other sessions of the account are
         * other participants.
         *
         * @return the account's player with the session's connection number
         */
        @Override
        public @NotNull LinkParticipant getParticipant() {
            return this.participant;
        }

        /**
         * @return the session's nodes in list order: the run's seeds, then the learned peers it contacts
         */
        @Override
        public @NotNull List<@NotNull LinkNode> getNodes() {
            return List.of(new Node(RecordingBeaconLink.this.observedAddress));
        }

        /**
         * @return the address the first registered node observed for this session, or {@code null} while no node is registered
         */
        @Override
        public @Nullable InetSocketAddress findObservedAddress() {
            return RecordingBeaconLink.this.observedAddress;
        }

        /**
         * @return {@code true} if a node is registered, {@code false} otherwise
         */
        @Override
        public boolean isRegistered() {
            return RecordingBeaconLink.this.observedAddress != null;
        }

        /**
         * @return what the session knows of its network's direct connections: {@link LinkConnectivity#UNKNOWN}, since one node observes it
         */
        @Override
        public @NotNull LinkConnectivity getConnectivity() {
            return LinkConnectivity.UNKNOWN;
        }

        /**
         * @return why the session cannot reach Beacon.Link, or {@code null} while a node is registered or still being contacted for the first time
         */
        @Override
        public @Nullable LinkFailure findFailure() {
            return RecordingBeaconLink.this.failure;
        }

        /**
         * @return {@code true} if the session was closed ({@link #close()}) and carries nothing more, {@code false} otherwise
         */
        @Override
        public boolean isClosed() {
            return this.closed;
        }

        /**
         * @return {@link FirewallState#NOT_NEEDED}: the recorded session checks no firewall
         */
        @Override
        public @NotNull FirewallState getFirewallState() {
            return FirewallState.NOT_NEEDED;
        }

        /**
         * Adds a listener; the recorded session has nothing to tell it.
         *
         * @param listener the listener
         */
        @Override
        public void addListener(@NotNull LinkSessionListener listener) {
        }

        /**
         * Removes a listener; the recorded session keeps none.
         *
         * @param listener the listener
         */
        @Override
        public void removeListener(@NotNull LinkSessionListener listener) {
        }


        /**
         * Receives the waiting datagrams and carries out the due work. The recorded session has none.
         *
         * @throws IOException if the socket of the sessions fails ({@link RecordingBeaconLink#setSocketFailure})
         */
        @Override
        public void poll() throws IOException {
            IOException socketFailure = RecordingBeaconLink.this.socketFailure;

            if (socketFailure != null) {
                throw socketFailure;
            }
        }

        /**
         * Publishes a room; the recorded session publishes none.
         *
         * @param description the room's description
         * @param password    the password a guest must prove, empty for a public room
         * @return never
         * @throws UnsupportedOperationException always
         */
        @Override
        public @NotNull HostedRoom publishRoom(@NotNull RoomDescription description, @NotNull String password) {
            throw Exceptions.newUnsupportedOperationException(UNUSED_MESSAGE);
        }

        /**
         * Starts a room search that finds the fixed rooms.
         *
         * @return the search
         */
        @Override
        public @NotNull LinkRoomSearch searchRooms() {
            return new FixedSearch(this.rooms);
        }

        /**
         * Opens a channel to a participant; the recorded session opens none.
         *
         * @param peer the participant
         * @return never
         * @throws UnsupportedOperationException always
         */
        @Override
        public @NotNull ParticipantChannel openChannel(@NotNull LinkParticipant peer) {
            throw Exceptions.newUnsupportedOperationException(UNUSED_MESSAGE);
        }

        /**
         * Joins a room; the recorded session joins none.
         *
         * @param room     the room
         * @param password the password of a private room, ignored for a public room
         * @return never
         * @throws UnsupportedOperationException always
         */
        @Override
        public @NotNull ParticipantChannel joinRoom(@NotNull FoundRoom<LinkParticipant> room, @NotNull String password) {
            throw Exceptions.newUnsupportedOperationException(UNUSED_MESSAGE);
        }

        /**
         * Signs the account out everywhere else; the recorded session has no other devices.
         *
         * @throws UnsupportedOperationException always
         */
        @Override
        public void signOutOtherDevices() {
            throw Exceptions.newUnsupportedOperationException(UNUSED_MESSAGE);
        }

        /**
         * @return the community part: the given community session
         */
        @Override
        public @NotNull CommunitySession getCommunity() {
            return this.community;
        }

        /**
         * Returns the overlay; the recorded session has none.
         *
         * @return never
         * @throws UnsupportedOperationException always
         */
        @Override
        public @NotNull LinkOverlay getOverlay() {
            throw Exceptions.newUnsupportedOperationException(UNUSED_MESSAGE);
        }

        /**
         * Closes the session. The recorded session holds nothing.
         */
        @Override
        public void close() {
            this.closed = true;
        }
    }

    /**
     * Creates the player of every session and of the recorded account, whose key bytes are all equal.
     *
     * @return the created {@link LinkPlayer} instance
     */
    private static @NotNull LinkPlayer createPlayer() {
        byte[] key = new byte[LinkPlayer.KEY_LENGTH];

        Arrays.fill(key, (byte) PLAYER_KEY_BYTE);

        return LinkPlayer.of(key);
    }


    private final @NotNull CommunitySession community;
    private final @NotNull List<@NotNull FoundRoom<LinkParticipant>> rooms;

    private final @Nullable String accountName;

    private final @NotNull List<@NotNull String> displayNames;

    private @Nullable InetSocketAddress observedAddress;
    private @Nullable LinkFailure failure;
    private @Nullable IOException socketFailure;

    /**
     * Creates a {@link RecordingBeaconLink} instance.
     *
     * @param community       the community part of every session
     * @param rooms           the rooms every search finds; those with a join refusal are another version's
     * @param observedAddress the address the node observed for the sessions, or {@code null} for none
     * @param accountName     the name of the run's account, whose key is the sessions' key, or {@code null} for a run without an account
     */
    public RecordingBeaconLink(@NotNull CommunitySession community, @NotNull List<@NotNull FoundRoom<LinkParticipant>> rooms,
                               @Nullable InetSocketAddress observedAddress, @Nullable String accountName) {
        this.community = community;
        this.rooms     = List.copyOf(rooms);

        this.accountName = accountName;

        this.displayNames = new ArrayList<>();

        this.observedAddress = observedAddress;
        this.failure         = null;
        this.socketFailure   = null;
    }

    /**
     * Sets the address the node observes for every session, which registers the sessions at the node.
     *
     * @param observedAddress the address, or {@code null} for sessions that no node registered
     */
    public void setObservedAddress(@Nullable InetSocketAddress observedAddress) {
        this.observedAddress = observedAddress;
    }

    /**
     * Sets the failure every session reports, for example {@link LinkFailure#TOO_MANY_CONNECTIONS}.
     *
     * @param failure the failure, or {@code null} for none
     */
    public void setFailure(@Nullable LinkFailure failure) {
        this.failure = failure;
    }

    /**
     * Sets the failure every poll of a session throws, as a session whose socket broke does.
     *
     * @param socketFailure the failure, or {@code null} for none
     */
    public void setSocketFailure(@Nullable IOException socketFailure) {
        this.socketFailure = socketFailure;
    }

    /**
     * @return the display names of the opened sessions, in opening order: the account's name, or {@value BeaconLink#GUEST_NAME} without an account
     */
    public @NotNull List<@NotNull String> getDisplayNames() {
        return List.copyOf(this.displayNames);
    }

    /**
     * @return the run's account, whose name the mod shows as the player's name and the sessions show, or {@code null} for a run without an account
     */
    @Override
    public @Nullable LinkAccount findAccount() {
        return this.accountName == null ? null : new LinkAccount(ACCOUNT_ID, this.accountName, createPlayer());
    }


    /**
     * Opens a session, named after the account.
     *
     * @return a recorded session
     */
    @Override
    public @NotNull BeaconLinkSession open() {
        this.displayNames.add(this.accountName == null ? GUEST_NAME : this.accountName);

        return new Session(this.community, this.rooms);
    }
}
