package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.fogofwarlabs.sc4j.net.LatencyEstimate;
import org.fogofwarlabs.sc4j.net.PeerReachability;
import org.fogofwarlabs.sc4j.net.reliable.MessageFraming;
import org.fogofwarlabs.sc4j.net.reliable.ReliableStream;
import org.fogofwarlabs.sc4j.net.reliable.RoundTripEstimator;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Carries the messages of a network lobby between the host and one member, reliably and in order: the framed messages
 * ({@link MessageFraming}) of a {@link ReliableStream} on the network's lobby port. The stream's port sends and receives its datagrams.
 *
 * @param <A> the type of the network's addresses
 */
final class LobbyConnection<A> {
    /**
     * The longest message a lobby connection takes, in bytes.
     */
    static final int MAXIMUM_MESSAGE_LENGTH = 1 << 24;

    private final @NotNull ReliableStream<A> stream;
    private final @NotNull MessageFraming framing;

    LobbyConnection(@NotNull ReliableStream<A> stream) {
        this.stream  = stream;
        this.framing = new MessageFraming(MAXIMUM_MESSAGE_LENGTH);
    }

    /**
     * @return the other end's address on the network
     */
    @NotNull A getRemote() {
        return this.stream.getRemote();
    }

    /**
     * Returns the round trip time to the other end: the one the network last measured ({@link PeerReachability#getLatencyEstimate}), or the one
     * the connection measured on a network that measures none.
     *
     * @param reachability the reachability of the connection's network
     * @return the round trip time, or {@link LatencyEstimate#UNKNOWN} before a measurement
     */
    @NotNull LatencyEstimate getLatencyEstimate(@NotNull PeerReachability<A> reachability) {
        LatencyEstimate measured = reachability.getLatencyEstimate(this.stream.getRemote());

        if (measured.isKnown()) {
            return measured;
        }

        RoundTripEstimator roundTrip = this.stream.getRoundTrip();

        return roundTrip.isMeasured() ? LatencyEstimate.of(roundTrip.getRoundTripMillis()) : LatencyEstimate.UNKNOWN;
    }

    /**
     * @return {@code true} if the connection was closed by either end or failed, {@code false} otherwise
     */
    boolean isClosed() {
        return this.stream.isClosed();
    }

    /**
     * @return {@code true} if the other end closed the connection, {@code false} otherwise
     */
    boolean isClosedByPeer() {
        return this.stream.isClosedByPeer();
    }

    /**
     * @return {@code true} if the other end never answered within the stream's timeout, {@code false} otherwise
     */
    boolean isFailed() {
        return this.stream.isFailed();
    }


    /**
     * Sends a message at once; resends go out with the polls of the lobby port.
     *
     * @param message the message bytes
     * @throws IOException if the link cannot send
     */
    void send(byte @NotNull [] message) throws IOException {
        this.framing.write(this.stream, message);
        this.stream.flush();
    }

    /**
     * Reads every complete message the connection holds.
     *
     * @return the messages in their order
     * @throws IOException if a message is longer than {@link #MAXIMUM_MESSAGE_LENGTH}
     */
    @NotNull List<byte @NotNull []> receive() throws IOException {
        byte[] message = this.framing.read(this.stream);

        if (message == null) {
            return List.of();
        }

        List<byte[]> messages = new ArrayList<>();

        while (message != null) {
            messages.add(message);
            message = this.framing.read(this.stream);
        }

        return messages;
    }

    /**
     * Closes the connection once the queued messages were acknowledged.
     *
     * @throws IOException if the link cannot send
     */
    void closeAfterWrites() throws IOException {
        this.stream.closeAfterWrites();
    }

    /**
     * Closes the connection and tells the other end.
     */
    void close() {
        this.stream.close();
    }
}
