package org.fogofwarlabs.sc4j.beaconlink.client;

import org.fogofwarlabs.sc4j.beaconlink.protocol.coordinate.CoordinateReport;
import org.fogofwarlabs.sc4j.beaconlink.protocol.identity.IdentityKeyPair;
import org.fogofwarlabs.sc4j.beaconlink.protocol.message.*;
import org.jetbrains.annotations.NotNull;

import java.net.InetSocketAddress;
import java.util.*;
import java.util.random.RandomGenerator;

/**
 * Sends the requests of a client's session to nodes and matches their replies. A request that waits for its reply is resent with a new
 * timestamp and nonce after the resend time and times out after the configured attempts; a timeout marks the node as not answering. A reply
 * is taken only from the request's node, inside the replay window, with a valid signature of the node's key and a nonce not seen before; the
 * nonces are remembered per node. The round trip time of an answered request that was not resent is a sample of the session's network
 * coordinate.
 */
final class NodeRequests {
    private static final long REQUEST_NUMBER_MASK = 0xffffffffL;

    /**
     * The most remembered nonces of node replies, in all and of one node.
     */
    private static final int REPLY_REPLAY_CAPACITY = 4096;
    private static final int REPLY_REPLAY_NODE_CAPACITY = 1024;


    private final @NotNull BeaconLinkClient client;
    private final @NotNull MessageEncoder encoder;
    private final @NotNull ReplayGuard<@NotNull InetSocketAddress> replyGuard;

    private final @NotNull Map<@NotNull Long, @NotNull PendingRequest> pending;
    private long nextRequestNumber;

    /**
     * Creates a {@link NodeRequests} instance with a random first request number.
     *
     * @param client  the client whose session sends the requests
     * @param keyPair the player's key pair, which signs the requests
     * @param random  the source of nonces and the first request number
     */
    NodeRequests(@NotNull BeaconLinkClient client, @NotNull IdentityKeyPair keyPair, @NotNull RandomGenerator random) {
        this.client     = client;
        this.encoder    = new MessageEncoder(keyPair, client.getClock(), random);
        this.replyGuard = new ReplayGuard<>(BeaconLinkClient.REPLAY_WINDOW_MILLIS, REPLY_REPLAY_CAPACITY, REPLY_REPLAY_NODE_CAPACITY);

        this.pending           = new LinkedHashMap<>();
        this.nextRequestNumber = random.nextLong() & REQUEST_NUMBER_MASK;
    }

    /**
     * Checks whether a reply answers a waiting request from that request's node.
     *
     * @param reply  the reply
     * @param source the observed source address
     * @return {@code true} if a request with the reply's number waits and was sent to the source address, {@code false} otherwise
     */
    boolean isAwaitedReply(@NotNull Envelope reply, @NotNull InetSocketAddress source) {
        PendingRequest request = this.pending.get(reply.getRequestNumber());

        return request != null && source.equals(request.getNode().getSocketAddress());
    }

    /**
     * Checks whether a request waits for its reply.
     *
     * @param number the request number
     * @return {@code true} if a request with the number waits, {@code false} otherwise
     */
    boolean isWaiting(long number) {
        return this.pending.containsKey(number);
    }

    /**
     * Checks whether a reply's timestamp lies inside the replay window.
     *
     * @param timestampMillis the reply's timestamp
     * @param nowMillis       the protocol clock time
     * @return {@code true} if the timestamp lies inside the replay window, {@code false} otherwise
     */
    boolean isInWindow(long timestampMillis, long nowMillis) {
        return this.replyGuard.isInWindow(timestampMillis, nowMillis);
    }


    /**
     * Sends a request to a node and waits for its reply, resending it until the attempts are used up.
     *
     * @param node    the node, with a resolved address
     * @param message the body
     * @param padded  whether the request is padded to the length of its longest answer (a registration, a lookup request)
     * @param owner   the owner of the outcome
     * @return the request number
     */
    long send(@NotNull NodeSession node, @NotNull Message message, boolean padded, @NotNull RequestOwner owner) {
        long number = this.takeRequestNumber();
        long nowMillis = this.client.getEpochMillis();
        ClientConfiguration configuration = this.client.getConfiguration();
        PendingRequest request = new PendingRequest(number, node, message, padded,
                                                    owner,
                                                    nowMillis, configuration.getRequestAttempts() - 1, nowMillis + configuration.getResendMillis());

        this.pending.put(number, request);
        this.transmit(node, message, padded, number);

        return number;
    }

    /**
     * Sends a request once to a peer that is not one of the session's nodes, without a waiting request: a whisper to a target's home node,
     * whose owner matches the reply by its number.
     *
     * @param message the body
     * @param target  the peer's address
     * @return the request number
     */
    long sendDirect(@NotNull Message message, @NotNull InetSocketAddress target) {
        long number = this.takeRequestNumber();

        this.client.sendDatagram(this.encoder.encodeRequest(message, number), target);

        return number;
    }

    /**
     * Sends a request once without waiting for its reply, such as a withdrawal at the close, the unregistration or a join refusal.
     *
     * @param node    the node, with a resolved address
     * @param message the body
     * @param padded  whether the request is padded to the length of its longest answer
     */
    void sendOnce(@NotNull NodeSession node, @NotNull Message message, boolean padded) {
        this.transmit(node, message, padded, this.takeRequestNumber());
    }

    /**
     * Forgets the waiting requests of an owner; their replies are dropped.
     *
     * @param owner the owner
     */
    void cancel(@NotNull RequestOwner owner) {
        this.pending.values().removeIf(request -> request.getOwner() == owner);
    }

    /**
     * Takes a reply to a waiting request: it must come from the request's node, inside the replay window, with a valid signature and a nonce
     * not seen before. A reply signed by another key than the node's expected one ends the request as unanswered and marks the node.
     *
     * @param reply     the reply
     * @param source    the observed source address
     * @param nowMillis the protocol clock time
     * @return {@code true} if the reply was taken, {@code false} otherwise (it is dropped)
     */
    boolean handleReply(@NotNull Envelope reply, @NotNull InetSocketAddress source, long nowMillis) {
        PendingRequest request = reply.isReply() ? this.pending.get(reply.getRequestNumber()) : null;

        if (request == null || !source.equals(request.getNode().getSocketAddress()) ||
            !this.replyGuard.isInWindow(reply.getTimestampMillis(), nowMillis) || !reply.isSignatureValid()) {
            return false;
        }

        NodeSession node = request.getNode();

        if (!node.acceptsKey(reply.getSender())) {
            this.pending.remove(request.getNumber());
            node.markWrongKey(reply.getSender(), nowMillis);
            request.getOwner().onNoAnswer(node, request.getNumber(), nowMillis);

            return true;
        }

        ReplayCheck replay = this.replyGuard.check(source, reply.getSender(), reply.getNonce(), reply.getTimestampMillis(), nowMillis);

        if (replay != ReplayCheck.ACCEPTED) {
            return false;
        }

        this.pending.remove(request.getNumber());
        this.sampleCoordinate(node, request, reply, nowMillis);
        request.getOwner().onReply(node, reply, nowMillis);

        return true;
    }

    /**
     * Takes the round trip time of an answered request as a sample of the session's coordinate, against the node's coordinate from this answer
     * or its last answer that carried one; the answer to a resent request gives none.
     *
     * @param node      the node that answered
     * @param request   the answered request
     * @param reply     the reply
     * @param nowMillis the protocol clock time
     */
    private void sampleCoordinate(@NotNull NodeSession node, @NotNull PendingRequest request, @NotNull Envelope reply, long nowMillis) {
        CoordinateReport carried = switch (reply.getBody()) {
            case ObservedAddressMessage observed -> observed.getCoordinate();
            case PeersMessage peers -> peers.getCoordinate();
            default -> null;
        };

        if (carried != null) {
            node.setCoordinate(carried);
        }

        CoordinateReport known = node.getCoordinate();

        if (known != null && !request.isResent()) {
            this.client.getCoordinates().update(reply.getSender(), known, nowMillis - request.getSentMillis(), nowMillis);
        }
    }

    /**
     * Resends the due requests and ends the ones whose attempts are used up: their nodes are marked as not answering and their owners learn
     * that no answer came.
     *
     * @param nowMillis the protocol clock time
     */
    void maintain(long nowMillis) {
        List<PendingRequest> unanswered = new ArrayList<>();
        Iterator<PendingRequest> requests = this.pending.values().iterator();

        while (requests.hasNext()) {
            PendingRequest request = requests.next();

            if (nowMillis < request.getNextSendMillis()) {
                continue;
            }

            if (request.hasSendsLeft()) {
                request.countResend(nowMillis + this.client.getConfiguration().getResendMillis());
                this.transmit(request.getNode(), request.getMessage(), request.isPadded(), request.getNumber());
            } else {
                requests.remove();
                unanswered.add(request);
            }
        }

        for (PendingRequest request : unanswered) {
            request.getNode().markNotAnswering(nowMillis);
            request.getOwner().onNoAnswer(request.getNode(), request.getNumber(), nowMillis);
        }
    }

    private void transmit(@NotNull NodeSession node, @NotNull Message message, boolean padded, long number) {
        InetSocketAddress address = node.getSocketAddress();

        if (address == null) {
            return;
        }

        this.client.sendDatagram(padded ? this.encoder.encodePaddedRequest(message, number) : this.encoder.encodeRequest(message, number), address);
    }

    private long takeRequestNumber() {
        long number = this.nextRequestNumber;

        this.nextRequestNumber = (number + 1L) & REQUEST_NUMBER_MASK;

        return number;
    }

    /**
     * Forgets every waiting request; their replies are dropped.
     */
    void clear() {
        this.pending.clear();
    }
}
