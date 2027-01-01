package org.fogofwarlabs.sc4j.beaconlink.client;

import org.fogofwarlabs.sc4j.beaconlink.channel.ChannelAnswer;
import org.fogofwarlabs.sc4j.beaconlink.channel.ChannelOffer;
import org.fogofwarlabs.sc4j.beaconlink.channel.EphemeralKeyPair;
import org.fogofwarlabs.sc4j.beaconlink.channel.JoinProofUtils;
import org.fogofwarlabs.sc4j.beaconlink.protocol.identity.IdentityKey;
import org.fogofwarlabs.sc4j.beaconlink.protocol.message.Envelope;
import org.fogofwarlabs.sc4j.beaconlink.protocol.message.ResultMessage;
import org.fogofwarlabs.sc4j.beaconlink.protocol.message.ResultStatus;
import org.fogofwarlabs.sc4j.beaconlink.protocol.message.SignalMessage;
import org.fogofwarlabs.sc4j.beaconlink.protocol.room.ModFingerprint;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.InetSocketAddress;
import java.util.List;

/**
 * Sends the node signals of one {@link PeerChannel}: the initiator's {@link ChannelOffer} through every registered node, again after the
 * handshake resend time, at most {@value PeerChannel#HANDSHAKE_ATTEMPTS} times, and the responder's {@link ChannelAnswer} through the node the
 * offer came through. An offer to join a room carries the room number, this side's session identity and, for a private room, the proof of
 * the password. Both carry this side's address candidates; the handshake notes how many candidates the other side sent and whether this side
 * sent its mapped address, for the log of a channel that cannot connect.
 */
final class ChannelHandshake implements RequestOwner {
    private final @NotNull BeaconLinkClient client;

    private final @NotNull IdentityKey peer;
    private final long peerConnection;

    private final long receiveNumber;
    private final @NotNull EphemeralKeyPair ephemeral;

    private long roomNumber;
    private @Nullable ModFingerprint joinIdentity;
    private byte @Nullable [] joinProof;

    private int offersLeft;
    private long nextOfferMillis;
    private long offerSentMillis;
    private boolean delivered;

    private @Nullable ChannelAnswer answer;
    private final long awaitEndMillis;

    private int remoteCandidateCount;
    private boolean mappedCandidateSent;

    /**
     * Creates a {@link ChannelHandshake} instance: an initiator sends its first offer with the next maintenance, a responder waits for the
     * offer until the handshake runs out of time.
     *
     * @param client         the client
     * @param peer           the other participant's key
     * @param peerConnection the other participant's connection number
     * @param receiveNumber  the number under which this side receives the channel's datagrams
     * @param ephemeral      this side's ephemeral key pair of the channel
     * @param nowMillis      the protocol clock time
     */
    ChannelHandshake(@NotNull BeaconLinkClient client, @NotNull IdentityKey peer, long peerConnection,
                     long receiveNumber, @NotNull EphemeralKeyPair ephemeral, long nowMillis) {
        this.client = client;

        this.peer           = peer;
        this.peerConnection = peerConnection;

        this.receiveNumber = receiveNumber;
        this.ephemeral     = ephemeral;

        this.roomNumber   = ChannelOffer.NO_ROOM;
        this.joinIdentity = null;
        this.joinProof    = null;

        this.offersLeft      = PeerChannel.HANDSHAKE_ATTEMPTS;
        this.nextOfferMillis = nowMillis;
        this.offerSentMillis = nowMillis;
        this.delivered       = false;

        this.answer         = null;
        this.awaitEndMillis = nowMillis + PeerChannel.HANDSHAKE_RESEND_MILLIS * (PeerChannel.HANDSHAKE_ATTEMPTS + 1);

        this.remoteCandidateCount = 0;
        this.mappedCandidateSent  = false;
    }

    /**
     * @return {@code true} if this side's offer joins a room of the other participant, {@code false} otherwise
     */
    boolean isJoin() {
        return this.joinIdentity != null;
    }

    /**
     * @return {@code true} if a node reported that it delivered an offer to the other participant, {@code false} otherwise
     */
    boolean isDelivered() {
        return this.delivered;
    }

    /**
     * @return {@code true} if this side answered an offer, {@code false} otherwise
     */
    boolean hasAnswer() {
        return this.answer != null;
    }

    /**
     * @return the protocol clock time of the last offer this side sent
     */
    long getOfferSentMillis() {
        return this.offerSentMillis;
    }

    /**
     * @return the protocol clock time at which a responder stops waiting for the offer
     */
    long getAwaitEndMillis() {
        return this.awaitEndMillis;
    }

    /**
     * Checks whether the next round of offers is due.
     *
     * @param nowMillis the protocol clock time
     * @return {@code true} if the next round of offers is due, {@code false} otherwise
     */
    boolean isOfferDue(long nowMillis) {
        return nowMillis >= this.nextOfferMillis;
    }

    /**
     * @return {@code true} if this side may send another round of offers, {@code false} if every attempt is used up
     */
    boolean hasOffersLeft() {
        return this.offersLeft != 0;
    }

    /**
     * Describes the address candidates of the two sides, for the log of a channel that cannot connect.
     *
     * @return the number of the other side's candidates and whether this side sent its mapped address
     */
    @NotNull String describeCandidates() {
        return this.remoteCandidateCount + " candidates of the other, own mapped address " + (this.mappedCandidateSent ? "sent" : "none");
    }


    /**
     * Makes the offer one to join a room of the other participant; called before the first maintenance. The offer to a private room carries
     * the proof of the password, made with this side's ephemeral key and the room's join key ({@link JoinProofUtils}).
     *
     * @param roomNumber the room number
     * @param identity   this side's session identity in its wire form
     * @param joinKey    the private room's join key, or {@code null} for a public room
     * @param password   the password of a private room
     */
    void setJoin(long roomNumber, @NotNull ModFingerprint identity, byte @Nullable [] joinKey, @NotNull String password) {
        this.roomNumber   = roomNumber;
        this.joinIdentity = identity;
        this.joinProof    = joinKey == null ? null
                                            : JoinProofUtils.create(this.ephemeral, joinKey, this.peer, roomNumber, this.client.getKey(), password);
    }

    /**
     * Notes how many address candidates the other side's offer or answer carried.
     *
     * @param candidates the other side's candidates
     */
    void noteRemoteCandidates(@NotNull List<@NotNull InetSocketAddress> candidates) {
        this.remoteCandidateCount = candidates.size();
    }

    /**
     * Sends this side's offer through every registered node and counts one attempt.
     *
     * @param nowMillis the protocol clock time
     */
    void sendOffers(long nowMillis) {
        ChannelOffer offer = new ChannelOffer(this.client.getConnection(), this.receiveNumber, this.ephemeral.getPublicKey(),
                                              this.roomNumber, this.joinIdentity, this.joinProof,
                                              this.listCandidates());
        byte[] payload = offer.write();

        for (NodeSession node : this.client.getNodeSessions().getAll()) {
            if (node.isRegistered()) {
                this.client.getRequests().send(node, new SignalMessage(this.peer, this.peerConnection, payload), false, this);
            }
        }

        this.offersLeft--;
        this.nextOfferMillis = nowMillis + PeerChannel.HANDSHAKE_RESEND_MILLIS;
        this.offerSentMillis = nowMillis;
    }

    /**
     * Creates this side's answer to the other participant's offer.
     *
     * @param offerNumber the receive number of the other side, which its offer carried
     */
    void createAnswer(long offerNumber) {
        this.answer = new ChannelAnswer(this.client.getConnection(), offerNumber,
                                        this.receiveNumber, this.ephemeral.getPublicKey(),
                                        this.listCandidates());
    }

    /**
     * Sends this side's answer through a node, if this side answered and the node is registered.
     *
     * @param node the node the offer came through
     */
    void sendAnswer(@NotNull NodeSession node) {
        ChannelAnswer current = this.answer;

        if (current != null && node.isRegistered()) {
            this.client.getRequests().send(node, new SignalMessage(this.peer, this.peerConnection, current.write()), false, this);
        }
    }

    /**
     * Lists the session's address candidates for an offer or an answer, and notes whether they hold the session's mapped address.
     *
     * @return the candidates
     */
    private @NotNull List<@NotNull InetSocketAddress> listCandidates() {
        ClientReachability reachability = this.client.getReachability();
        List<InetSocketAddress> candidates = reachability.getCandidates();
        InetSocketAddress mapped = reachability.findMappedAddress();

        this.mappedCandidateSent |= mapped != null && candidates.contains(mapped);

        return candidates;
    }

    /**
     * Called when a node answered a request: the reply came from the node's address, with the node's key, inside the replay window and with
     * a valid signature.
     *
     * @param node      the node
     * @param reply     the reply; its request number is the request's
     * @param nowMillis the protocol clock time
     */
    @Override
    public void onReply(@NotNull NodeSession node, @NotNull Envelope reply, long nowMillis) {
        if (reply.getBody() instanceof ResultMessage result && result.getStatus() == ResultStatus.DELIVERED) {
            this.delivered = true;
        }
    }

    /**
     * Called when a node did not answer a request after every attempt, or answered with another key than the expected one.
     *
     * @param node          the node
     * @param requestNumber the request number
     * @param nowMillis     the protocol clock time
     */
    @Override
    public void onNoAnswer(@NotNull NodeSession node, long requestNumber, long nowMillis) {
        // The offer is sent again after the handshake resend time; the timeout decides.
    }
}
