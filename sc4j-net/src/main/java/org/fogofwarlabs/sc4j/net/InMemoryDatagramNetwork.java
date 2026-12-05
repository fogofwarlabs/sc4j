package org.fogofwarlabs.sc4j.net;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.net.udp.DatagramEndpoint;
import org.fogofwarlabs.sc4j.net.udp.UdpDatagramEndpoint;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Connects datagram endpoints inside one process, for tests and local multi-machine simulations of the engine's network protocols: a sent
 * datagram is queued at its target endpoint at once and received in sending order. Every endpoint has its own loopback address with a port
 * of its own and carries datagrams of at most {@value UdpDatagramEndpoint#DEFAULT_MAXIMUM_DATAGRAM_LENGTH} bytes, as a UDP endpoint does. A
 * {@link DelayedDatagramLink} around an endpoint adds latency, jitter and loss; a {@code LanNetwork} over an endpoint is an in-memory game
 * network.
 * <p>
 * The network is not thread-safe: the endpoints are used on one thread, or the caller synchronizes them.
 */
public final class InMemoryDatagramNetwork {
    /**
     * The port of the first endpoint; the later ones count up from it.
     */
    public static final int FIRST_PORT = 40000;

    /**
     * Holds a queued datagram and its sender.
     */
    private static final class Arrival {
        private final byte @NotNull [] bytes;
        private final @NotNull InetSocketAddress source;

        private Arrival(byte @NotNull [] bytes, @NotNull InetSocketAddress source) {
            this.bytes  = bytes;
            this.source = source;
        }
    }

    /**
     * One endpoint of the network.
     */
    private final class Endpoint implements DatagramEndpoint {
        private final @NotNull InetSocketAddress address;

        private final @NotNull ArrayDeque<@NotNull Arrival> arrivals;
        private boolean closed;

        private Endpoint(@NotNull InetSocketAddress address) {
            this.address = address;

            this.arrivals = new ArrayDeque<>();
            this.closed   = false;
        }

        /**
         * @return the local address the endpoint receives at
         * @throws IOException if the endpoint is closed
         */
        @Override
        public @NotNull InetSocketAddress getLocalAddress() throws IOException {
            this.requireOpen();

            return this.address;
        }

        /**
         * @return the longest datagram the link carries, in bytes
         */
        @Override
        public int getMaximumDatagramLength() {
            return UdpDatagramEndpoint.DEFAULT_MAXIMUM_DATAGRAM_LENGTH;
        }


        /**
         * Sends one datagram: queues the remaining bytes of the buffer at the target endpoint; a datagram to no open endpoint is lost.
         *
         * @param datagram the datagram, read from its position to its limit
         * @param target   the receiver's address
         * @throws IOException if the endpoint is closed or the datagram is too long
         */
        @Override
        public void send(@NotNull ByteBuffer datagram, @NotNull InetSocketAddress target) throws IOException {
            this.requireOpen();

            if (datagram.remaining() > this.getMaximumDatagramLength()) {
                throw Exceptions.newIOException("An in-memory datagram has at most {0} bytes, not {1}.",
                                                this.getMaximumDatagramLength(), datagram.remaining());
            }

            byte[] bytes = new byte[datagram.remaining()];

            datagram.get(bytes);

            for (Endpoint endpoint : InMemoryDatagramNetwork.this.endpoints) {
                if (endpoint.address.equals(target) && !endpoint.closed) {
                    endpoint.arrivals.addLast(new Arrival(bytes, this.address));
                }
            }
        }

        /**
         * Receives the next queued datagram into the buffer, from its position; a datagram longer than the remaining space is cut.
         *
         * @param buffer the buffer that receives the datagram
         * @return the sender's address, or {@code null} if no datagram is waiting
         * @throws IOException if the endpoint is closed
         */
        @Override
        public @Nullable InetSocketAddress receive(@NotNull ByteBuffer buffer) throws IOException {
            this.requireOpen();

            Arrival arrival = this.arrivals.pollFirst();

            if (arrival == null) {
                return null;
            }

            buffer.put(arrival.bytes, 0, Math.min(arrival.bytes.length, buffer.remaining()));

            return arrival.source;
        }

        private void requireOpen() throws IOException {
            if (this.closed) {
                throw Exceptions.newIOException("The in-memory endpoint {0} is closed.", this.address);
            }
        }

        /**
         * Closes the endpoint; it receives and sends nothing afterwards, and datagrams to it are lost.
         */
        @Override
        public void close() {
            this.closed = true;
            this.arrivals.clear();
        }
    }

    private final @NotNull List<@NotNull Endpoint> endpoints;

    /**
     * Creates an {@link InMemoryDatagramNetwork} instance without endpoints.
     */
    public InMemoryDatagramNetwork() {
        this.endpoints = new ArrayList<>();
    }


    /**
     * Opens an endpoint of the network at the next loopback port; the caller closes it.
     *
     * @return the opened endpoint
     */
    public @NotNull DatagramEndpoint open() {
        Endpoint endpoint = new Endpoint(new InetSocketAddress(InetAddress.getLoopbackAddress(), FIRST_PORT + this.endpoints.size()));

        this.endpoints.add(endpoint);

        return endpoint;
    }
}
