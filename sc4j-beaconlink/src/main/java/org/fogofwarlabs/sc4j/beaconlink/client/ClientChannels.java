package org.fogofwarlabs.sc4j.beaconlink.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkParticipant;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkPlayer;
import org.fogofwarlabs.sc4j.beaconlink.api.ParticipantChannel;
import org.fogofwarlabs.sc4j.beaconlink.channel.*;
import org.fogofwarlabs.sc4j.beaconlink.protocol.identity.IdentityKey;
import org.fogofwarlabs.sc4j.beaconlink.protocol.message.Envelope;
import org.fogofwarlabs.sc4j.beaconlink.protocol.message.ReplayCheck;
import org.fogofwarlabs.sc4j.beaconlink.protocol.message.ReplayGuard;
import org.fogofwarlabs.sc4j.beaconlink.protocol.message.SignalMessage;
import org.fogofwarlabs.sc4j.beaconlink.protocol.room.ModFingerprint;
import org.fogofwarlabs.sc4j.beaconlink.protocol.room.RoomKey;
import org.fogofwarlabs.sc4j.beaconlink.protocol.wire.WireReader;
import org.fogofwarlabs.sc4j.beaconlink.protocol.wire.WireWriter;
import org.fogofwarlabs.sc4j.net.discovery.FoundRoom;
import org.fogofwarlabs.sc4j.net.discovery.JoinRefusal;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.InetSocketAddress;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;

/**
 * Holds the {@link PeerChannel}s of a client's session to other participants: opens them, takes the node signals that open them (offers,
 * answers, refusals), checks the joins of the session's rooms and relays sealed datagrams between other participants.
 * <p>
 * A signal is taken only from a registered node, for the session's key and connection, inside the replay window, with a valid signature of
 * the sender. Its nonce is remembered under its sender, bounded per sender, and only when the session acts on it: an answer or a refusal of a
 * channel it has, an offer it waits for or keeps, a join of a room it holds. A join offer that never connects holds its channel only until
 * {@value #MAXIMUM_PENDING_JOINS} newer ones arrive; then the oldest gives way.
 * <p>
 * An offer that joins a room the session holds is answered only when the room guest's session identity (engine API version included) equals the
 * run's; otherwise the session refuses it with the first differing part ({@link JoinRefusal}). It also refuses a guest of a private room
 * that does not prove the password, and a join when the session holds the most channels it allows. A relay frame from a participant the
 * session has a direct open channel to is passed on, still sealed, to another participant it has a direct open channel to.
 */
final class ClientChannels {
    private static final @NotNull Logger LOGGER = Logger.of(ClientChannels.class);

    /**
     * The most remembered nonces of signals, in all and of one sender: a channel takes a few offers and answers per attempt.
     */
    private static final int SIGNAL_REPLAY_CAPACITY = 4096;
    private static final int SIGNAL_REPLAY_SENDER_CAPACITY = 64;

    /**
     * The most channels of one session, open or connecting.
     */
    private static final int MAXIMUM_CHANNELS = 64;
    /**
     * The most channels of joins to the session's rooms that did not open yet; a newer join takes the place of the oldest.
     */
    private static final int MAXIMUM_PENDING_JOINS = 16;

    /**
     * The most offers kept for channels the session has not opened yet.
     */
    private static final int MAXIMUM_WAITING_OFFERS = 16;
    /**
     * The time an offer for a channel the session has not opened yet is kept, in milliseconds.
     */
    private static final long WAITING_OFFER_MILLIS = PeerChannel.HANDSHAKE_RESEND_MILLIS * PeerChannel.HANDSHAKE_ATTEMPTS;

    /**
     * The largest delay a relay status reports, in milliseconds (the field is unsigned 32-bit).
     */
    private static final long MAXIMUM_REPORTED_DELAY_MILLIS = 0xffffffffL;

    /**
     * Holds an offer of a participant the session has no channel to yet, until the session opens it or the offer expires.
     */
    private static final class WaitingOffer {
        private final @NotNull ChannelOffer offer;
        private final @NotNull NodeSession node;

        private final long signalMillis;
        private final long expiryMillis;

        private WaitingOffer(@NotNull ChannelOffer offer, @NotNull NodeSession node, long signalMillis, long expiryMillis) {
            this.offer = offer;
            this.node  = node;

            this.signalMillis = signalMillis;
            this.expiryMillis = expiryMillis;
        }
    }

    /**
     * Creates a relay frame: a participant in its wire form and a sealed datagram of another channel.
     *
     * @param type        {@link ChannelFrameType#RELAY_FORWARD} or {@link ChannelFrameType#RELAY_DELIVER}
     * @param participant the receiver (forward) or the sender (deliver)
     * @param datagram    the sealed datagram
     * @return the created {@link ChannelFrame} instance
     */
    static @NotNull ChannelFrame createRelayFrame(@NotNull ChannelFrameType type, @NotNull LinkParticipant participant, byte @NotNull [] datagram) {
        WireWriter body = new WireWriter(LinkParticipant.LENGTH + datagram.length);

        body.writeBytes(participant.getBytes());
        body.writeBytes(datagram);

        return new ChannelFrame(type, body.toByteArray());
    }


    private final @NotNull BeaconLinkClient client;
    private final @NotNull RandomGenerator random;
    private final @NotNull SecureRandom keyRandom;

    private final @NotNull ReplayGuard<@NotNull IdentityKey> signalGuard;

    private final @NotNull Map<@NotNull LinkParticipant, @NotNull PeerChannel> channels;
    private final @NotNull Map<@NotNull Long, @NotNull PeerChannel> channelsByNumber;

    private final @NotNull Map<@NotNull LinkParticipant, @NotNull WaitingOffer> waitingOffers;

    private int relayedCount;

    /**
     * Creates a {@link ClientChannels} instance without channels.
     *
     * @param client    the client whose session holds the channels
     * @param random    the source of the channels' receive numbers
     * @param keyRandom the source of the channels' ephemeral keys
     */
    ClientChannels(@NotNull BeaconLinkClient client, @NotNull RandomGenerator random, @NotNull SecureRandom keyRandom) {
        this.client    = client;
        this.random    = random;
        this.keyRandom = keyRandom;

        this.signalGuard = new ReplayGuard<>(BeaconLinkClient.REPLAY_WINDOW_MILLIS, SIGNAL_REPLAY_CAPACITY, SIGNAL_REPLAY_SENDER_CAPACITY);

        this.channels         = new LinkedHashMap<>();
        this.channelsByNumber = new LinkedHashMap<>();

        this.waitingOffers = new LinkedHashMap<>();

        this.relayedCount = 0;
    }

    /**
     * @return the number of sealed datagrams the session passed on between two other participants
     */
    int getRelayedCount() {
        return this.relayedCount;
    }

    /**
     * Checks whether a signal's or a push's timestamp lies inside the replay window.
     *
     * @param timestampMillis the timestamp
     * @param nowMillis       the protocol clock time
     * @return {@code true} if the timestamp lies inside the replay window, {@code false} otherwise
     */
    boolean isInWindow(long timestampMillis, long nowMillis) {
        return this.signalGuard.isInWindow(timestampMillis, nowMillis);
    }

    /**
     * Remembers the nonce of a signal the session acts on, under its sender: a replayed signal, or one of a sender that holds its share of
     * the remembered signals, is not new.
     *
     * @param envelope  the signal's envelope
     * @param nowMillis the protocol clock time
     * @return {@code true} if the signal is new, {@code false} otherwise (it is dropped)
     */
    boolean isNewSignal(@NotNull Envelope envelope, long nowMillis) {
        return this.signalGuard.check(envelope.getSender(), envelope.getSender(), envelope.getNonce(), envelope.getTimestampMillis(), nowMillis) ==
               ReplayCheck.ACCEPTED;
    }

    /**
     * Lists the channels that can relay for a channel: open on a direct path with a measured delay, to another participant.
     *
     * @param channel the channel that looks for a relay
     * @return the candidates
     */
    @NotNull List<@NotNull PeerChannel> findRelayCandidates(@NotNull PeerChannel channel) {
        List<PeerChannel> candidates = new ArrayList<>();

        for (PeerChannel candidate : this.channels.values()) {
            if (candidate != channel && candidate.isDirectlyOpen()) {
                candidates.add(candidate);
            }
        }

        return candidates;
    }


    /**
     * Opens a channel to another participant, or returns the channel the session already has to it; another connection of the session's own
     * account is a participant like any other. Both participants open the channel to each other; the one with the lower key (of one account,
     * the lower connection number) sends the request through every registered node, the other waits for it.
     *
     * @param peer the other participant
     * @return the channel
     * @throws IllegalArgumentException if the participant is the session's own
     * @throws IllegalStateException    if the session holds the most channels it allows
     */
    @NotNull ParticipantChannel open(@NotNull LinkParticipant peer) {
        if (peer.equals(this.client.getParticipant())) {
            throw Exceptions.newIllegalArgumentException("The session {0} cannot open a channel to itself.", this.client.getParticipant());
        }

        PeerChannel existing = this.channels.get(peer);

        if (existing != null && !existing.isClosed()) {
            return existing;
        }

        long nowMillis = this.client.getEpochMillis();
        PeerChannel channel = this.create(peer, this.isOfferingTo(peer), nowMillis);
        WaitingOffer waiting = this.waitingOffers.remove(peer);

        if (waiting != null && channel.isAwaitingOffer() && nowMillis < waiting.expiryMillis &&
            !channel.acceptOffer(waiting.offer, waiting.node, waiting.signalMillis, nowMillis)) {
            LOGGER.debug("BEACON.LINK: the waiting offer of {0} has an invalid key", peer);
        }

        return channel;
    }

    /**
     * Joins a room: opens a channel to the room's host and asks it to let this participant join. A channel the session already has to the
     * host closes first (an open one tells the host), as the host replaces its own channel at a new join. When the session shares no node
     * with the host, it registers at the host's home nodes named by the room's advertisement.
     *
     * @param room     the room, found by a search
     * @param password the password of a private room, ignored for a public room
     * @return the channel to the host
     * @throws IllegalArgumentException if the room is the session's own
     * @throws IllegalStateException    if the session holds the most channels it allows
     */
    @NotNull ParticipantChannel join(@NotNull FoundRoom<LinkParticipant> room, @NotNull String password) {
        LinkParticipant host = room.getHost();

        if (host.equals(this.client.getParticipant())) {
            throw Exceptions.newIllegalArgumentException("The session {0} cannot join its own room.", this.client.getParticipant());
        }

        PeerChannel existing = this.channels.get(host);

        if (existing != null && !existing.isClosed()) {
            LOGGER.info("BEACON.LINK: the join of a room of {0} replaces the channel to it", host);
            existing.close();
        }

        PeerChannel channel = this.create(host, true, this.client.getEpochMillis());
        RoomKey key = new RoomKey(IdentityKey.of(host.getPlayer().getKey()), host.getConnection(), room.getNumber());

        this.client.getNodeSessions().addHostNodes(this.client.getRooms().getContacts(key), key);
        channel.setJoin(room.getNumber(), this.client.getFingerprint(), room.findJoinKey(), password);

        return channel;
    }

    /**
     * Tells which side of a channel to another participant offers: the side with the lower key, and of two connections of one account the
     * side with the lower connection number (both unsigned).
     *
     * @param peer the other participant
     * @return {@code true} if this side offers, {@code false} otherwise
     */
    private boolean isOfferingTo(@NotNull LinkParticipant peer) {
        int order = this.client.getKey().compareTo(IdentityKey.of(peer.getPlayer().getKey()));

        return order < 0 || order == 0 && Long.compareUnsigned(this.client.getConnection(), peer.getConnection()) < 0;
    }

    private @NotNull PeerChannel create(@NotNull LinkParticipant peer, boolean initiator, long nowMillis) {
        this.removeClosed();

        if (this.channels.size() >= MAXIMUM_CHANNELS) {
            throw Exceptions.newIllegalStateException("The session {0} holds the most channels it allows, {1}.", this.client.getParticipant(),
                                                      MAXIMUM_CHANNELS);
        }

        long number = this.random.nextLong();

        while (number == 0L || this.channelsByNumber.containsKey(number)) {
            number = this.random.nextLong();
        }

        PeerChannel channel = new PeerChannel(this.client, peer, initiator, number, EphemeralKeyPair.generate(this.keyRandom), nowMillis);

        this.channels.put(peer, channel);
        this.channelsByNumber.put(number, channel);

        return channel;
    }

    private void removeClosed() {
        this.channels.values().removeIf(PeerChannel::isClosed);
        this.channelsByNumber.values().removeIf(PeerChannel::isClosed);
    }

    /**
     * Hands a channel datagram to the channel of its receive number.
     *
     * @param data      the bytes, from the first one
     * @param length    the datagram length
     * @param source    the datagram's source
     * @param nowMillis the protocol clock time
     * @return {@code true} if the channel took the datagram, {@code false} otherwise (it is dropped)
     */
    boolean receiveDatagram(byte @NotNull [] data, int length, @NotNull InetSocketAddress source, long nowMillis) {
        PeerChannel channel = this.channelsByNumber.get(ChannelDatagramUtils.readReceiveNumber(data, 0));

        return channel != null && channel.receiveDatagram(data, 0, length, source, nowMillis);
    }

    /**
     * Acts on a relay frame that came on a direct open channel: answers a relay query, hands a relay status to the channel that asked,
     * passes a sealed datagram on to another participant, or hands a passed-on datagram to its channel.
     *
     * @param from      the channel the frame came on
     * @param frame     the relay frame
     * @param nowMillis the protocol clock time
     * @return {@code true} if the frame was taken, {@code false} otherwise (it was dropped)
     */
    boolean handleRelayFrame(@NotNull PeerChannel from, @NotNull ChannelFrame frame, long nowMillis) {
        WireReader body = frame.readBody();
        byte[] otherBytes = body.readBytes(LinkParticipant.LENGTH);
        LinkParticipant other = body.isFailed() ? null : LinkParticipant.of(otherBytes);
        PeerChannel channel = other == null || other.equals(from.getPeer()) ? null : this.channels.get(other);

        if (channel == null) {
            return false;
        }

        switch (frame.getType()) {
            case RELAY_QUERY -> {
                boolean available = channel.isDirectlyOpen();
                WireWriter status = new WireWriter(LinkParticipant.LENGTH + 1 + Integer.BYTES);

                status.writeBytes(otherBytes);
                status.writeUnsigned8(available ? 1 : 0);
                status.writeUnsigned32(available ? Math.min(channel.getLatencyEstimate().getRoundTripMillis(), MAXIMUM_REPORTED_DELAY_MILLIS) : 0L);

                return from.sendOnPath(new ChannelFrame(ChannelFrameType.RELAY_STATUS, status.toByteArray()));
            }
            case RELAY_STATUS -> {
                boolean available = body.readUnsigned8() == 1;
                long delayMillis = body.readUnsigned32();

                if (available) {
                    channel.offerRelay(from, delayMillis);
                }

                return true;
            }
            case RELAY_FORWARD -> {
                byte[] datagram = body.readBytes(body.getRemaining());

                if (!channel.isDirectlyOpen() || !ChannelDatagramUtils.isChannelDatagram(datagram, 0, datagram.length) ||
                    !from.takeRelayBudget(other, nowMillis)) {
                    return false;
                }

                this.relayedCount++;

                return channel.sendOnPath(createRelayFrame(ChannelFrameType.RELAY_DELIVER, from.getPeer(), datagram));
            }
            case RELAY_DELIVER -> {
                byte[] datagram = body.readBytes(body.getRemaining());

                return ChannelDatagramUtils.isChannelDatagram(datagram, 0, datagram.length) &&
                       this.channelsByNumber.get(ChannelDatagramUtils.readReceiveNumber(datagram, 0)) == channel &&
                       channel.receiveRelayed(datagram, from, nowMillis);
            }
            default -> {
                return false;
            }
        }
    }

    /**
     * Called when a channel closed: the channels it relayed for look for another relay.
     *
     * @param closed the closed channel
     */
    void onChannelClosed(@NotNull PeerChannel closed) {
        if (this.client.isClosed() || this.client.isSignedOut()) {
            return;
        }

        long nowMillis = this.client.getEpochMillis();

        for (PeerChannel channel : List.copyOf(this.channels.values())) {
            if (channel != closed) {
                channel.onChannelClosed(closed, nowMillis);
            }
        }
    }

    /**
     * Takes a signal for the session's key and connection from a registered node: the payload names the sender's connection, which with the
     * envelope's signed sender key is the participant the signal comes from.
     *
     * @param envelope  the signal's envelope
     * @param source    the observed source address
     * @param nowMillis the protocol clock time
     * @return {@code true} if the signal was taken, {@code false} otherwise (it is dropped)
     */
    boolean handleSignal(@NotNull Envelope envelope, @NotNull InetSocketAddress source, long nowMillis) {
        NodeSession node = this.client.getNodeSessions().find(source);
        ChannelSignal payload = envelope.getBody() instanceof SignalMessage signal && signal.getTarget().equals(this.client.getKey()) &&
                                signal.getTargetConnection() == this.client.getConnection()
                                ? ChannelSignal.read(signal.getPayload())
                                : null;
        LinkParticipant sender = payload == null ? null : LinkParticipant.of(LinkPlayer.of(envelope.getSender().getBytes()),
                                                                             payload.getSenderConnection());

        if (node == null || !node.isRegistered() || sender == null || sender.equals(this.client.getParticipant()) ||
            !this.signalGuard.isInWindow(envelope.getTimestampMillis(), nowMillis) || !envelope.isSignatureValid()) {
            return false;
        }

        PeerChannel channel = this.channels.get(sender);

        if (channel != null && channel.isClosed()) {
            channel = null;
        }

        return switch (payload) {
            case ChannelOffer offer -> this.handleOffer(envelope, sender, offer, channel, node, nowMillis);
            case ChannelAnswer answer -> channel != null && this.isNewSignal(envelope, nowMillis) &&
                                         channel.acceptAnswer(answer, envelope.getTimestampMillis(), nowMillis);
            case ChannelRefusal refusal -> channel != null && this.isNewSignal(envelope, nowMillis) && channel.acceptRefusal(refusal);
            default -> false;
        };
    }

    private boolean handleOffer(@NotNull Envelope envelope, @NotNull LinkParticipant sender, @NotNull ChannelOffer offer,
                                @Nullable PeerChannel channel, @NotNull NodeSession node, long nowMillis) {
        if (offer.isJoin()) {
            return this.handleJoin(envelope, sender, offer, channel, node, nowMillis);
        }

        long signalMillis = envelope.getTimestampMillis();

        // A replayed offer of an answered channel only repeats the answer and needs no remembered nonce.
        if (channel != null && channel.isAwaitingOffer()) {
            return this.isNewSignal(envelope, nowMillis) && channel.acceptOffer(offer, node, signalMillis, nowMillis);
        }

        if (channel != null && channel.repeatAnswer(offer, node)) {
            return true;
        }

        WaitingOffer waiting = this.waitingOffers.get(sender);

        // An offer signed before the standing channel's signal or the waiting offer is a late copy of an older one.
        if (this.isOfferingTo(sender) ||
            channel != null && !channel.isOlderThan(signalMillis) ||
            waiting != null && signalMillis <= waiting.signalMillis ||
            waiting == null && this.waitingOffers.size() >= MAXIMUM_WAITING_OFFERS ||
            !this.isNewSignal(envelope, nowMillis)) {
            return false;
        }

        // A new offer of a participant whose channel still stands here: the participant left that channel.
        if (channel != null) {
            channel.replace();
        }

        this.waitingOffers.put(sender, new WaitingOffer(offer, node, signalMillis, nowMillis + WAITING_OFFER_MILLIS));

        return true;
    }

    private boolean handleJoin(@NotNull Envelope envelope, @NotNull LinkParticipant sender, @NotNull ChannelOffer offer,
                               @Nullable PeerChannel channel, @NotNull NodeSession node, long nowMillis) {
        boolean replacing = channel != null;

        if (channel != null) {
            if (channel.repeatAnswer(offer, node)) {
                return true;
            }

            // A join signed before the standing channel's offer is a late copy of an older join.
            if (!channel.isOlderThan(envelope.getTimestampMillis()) || !this.isNewSignal(envelope, nowMillis)) {
                return false;
            }

            // A new join of a participant whose channel still stands here: the participant left that channel.
            channel.replace();
        }

        ClientRooms rooms = this.client.getRooms();
        ClientHostedRoom room = rooms.find(offer.getRoomNumber());
        ModFingerprint guestFingerprint = offer.findIdentity();
        JoinRefusal refusal = room == null || guestFingerprint == null ? null : rooms.findJoinRefusal(guestFingerprint);

        if (room != null && refusal == null && !room.acceptsPassword(envelope.getSender(), offer)) {
            refusal = JoinRefusal.WRONG_PASSWORD;
        }

        // A replayed refused join only repeats the refusal and needs no remembered nonce.
        if (room == null || refusal != null) {
            this.refuseJoin(sender, offer, refusal, node);

            return true;
        }

        if (!replacing && !this.isNewSignal(envelope, nowMillis)) {
            return false;
        }

        this.removeClosed();
        this.makeRoomForJoin();

        if (this.channels.size() >= MAXIMUM_CHANNELS) {
            this.refuseJoin(sender, offer, JoinRefusal.ROOM_FULL, node);

            return true;
        }

        PeerChannel accepted = this.create(sender, false, nowMillis);

        accepted.setRoom(room);

        return accepted.acceptOffer(offer, node, envelope.getTimestampMillis(), nowMillis);
    }

    private void refuseJoin(@NotNull LinkParticipant sender, @NotNull ChannelOffer offer, @Nullable JoinRefusal refusal, @NotNull NodeSession node) {
        ChannelRefusal answer = new ChannelRefusal(this.client.getConnection(), offer.getReceiveNumber(), refusal);
        SignalMessage message = new SignalMessage(IdentityKey.of(sender.getPlayer().getKey()), sender.getConnection(), answer.write());

        LOGGER.info("BEACON.LINK: refused the join of {0}: {1}", sender, refusal == null ? "no such room" : refusal);
        this.client.getRequests().sendOnce(node, message, false);
    }

    /**
     * Closes the oldest join channel that did not open yet when {@value #MAXIMUM_PENDING_JOINS} of them are waiting.
     */
    private void makeRoomForJoin() {
        PeerChannel oldest = null;
        int pending = 0;

        for (PeerChannel channel : this.channels.values()) {
            if (channel.isPendingJoin()) {
                pending++;

                if (oldest == null) {
                    oldest = channel;
                }
            }
        }

        if (pending >= MAXIMUM_PENDING_JOINS) {
            LOGGER.info("BEACON.LINK: the join of {0} gives way to a newer join", oldest.getPeer());
            oldest.close();
            this.removeClosed();
        }
    }

    /**
     * Carries out the due work of every channel (offers, probes, relay queries, pings, timeouts), drops the closed channels and the expired
     * waiting offers.
     *
     * @param nowMillis the protocol clock time
     */
    void maintain(long nowMillis) {
        for (PeerChannel channel : List.copyOf(this.channels.values())) {
            channel.maintain(nowMillis);
        }

        this.removeClosed();
        this.waitingOffers.values().removeIf(waiting -> nowMillis >= waiting.expiryMillis);
    }

    /**
     * Closes every channel and forgets the waiting offers.
     */
    void close() {
        for (PeerChannel channel : List.copyOf(this.channels.values())) {
            channel.close();
        }

        this.channels.clear();
        this.channelsByNumber.clear();
        this.waitingOffers.clear();
    }
}
