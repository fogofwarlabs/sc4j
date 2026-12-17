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
import java.util.ArrayList;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Random;

/**
 * Connects datagram endpoints inside one process, for tests and local multi-machine simulations of the engine's network protocols. Every
 * endpoint has its own loopback address with a port of its own and carries datagrams of at most
 * {@value UdpDatagramEndpoint#DEFAULT_MAXIMUM_DATAGRAM_LENGTH} bytes, as a UDP endpoint does; a {@code LanNetwork} over an endpoint is an
 * in-memory game network.
 * <p>
 * Each direction between two endpoints is a link with its own {@link LinkConditions} ({@link #setConditions}, {@link LinkConditions#NONE} by
 * default): a sent datagram is lost by the link's loss share, otherwise it arrives once the link's latency plus a random part of its jitter
 * passed on the network's clock, so jitter also reorders datagrams. Datagrams that arrive at the same time keep their sending order. Each link
 * draws its choices from its own random source of the network's seed and its two endpoints, so the choices on one link do not depend on the
 * traffic of the others. A network without a clock delivers every datagram that is not lost at once, in sending order.
 * <p>
 * A {@link DelayedDatagramLink} around an endpoint adds latency, jitter and loss to all of its sent datagrams instead.
 * <p>
 * The network is not thread-safe: the endpoints are used on one thread, or the caller synchronizes them.
 */
public final class InMemoryDatagramNetwork {
    /**
     * The port of the first endpoint; the later ones count up from it.
     */
    public static final int FIRST_PORT = 40000;

    /**
     * The bits of a link's seed that hold the index of its target endpoint.
     */
    private static final int TARGET_SEED_BITS = 16;

    /**
     * Holds a datagram on its way to its endpoint, with its sender, its arrival time and its sending order.
     */
    private static final class Arrival implements Comparable<Arrival> {
        private final byte @NotNull [] bytes;
        private final @NotNull InetSocketAddress source;

        private final long arrivalTime;
        private final long order;

        private Arrival(byte @NotNull [] bytes, @NotNull InetSocketAddress source, long arrivalTime, long order) {
            this.bytes  = bytes;
            this.source = source;

            this.arrivalTime = arrivalTime;
            this.order       = order;
        }

        @Override
        public int compareTo(@NotNull Arrival other) {
            int byTime = Long.compare(this.arrivalTime, other.arrivalTime);

            return byTime != 0 ? byTime : Long.compare(this.order, other.order);
        }
    }

    /**
     * Holds one direction between two endpoints: its conditions and the random source of its choices.
     */
    private static final class Link {
        private final @NotNull Random random;
        private @NotNull LinkConditions conditions;

        private Link(long seed) {
            this.random     = new Random(seed);
            this.conditions = LinkConditions.NONE;
        }
    }

    /**
     * One endpoint of the network.
     */
    private final class Endpoint implements DatagramEndpoint {
        private final int index;
        private final @NotNull InetSocketAddress address;

        private final @NotNull List<@Nullable Link> links;

        private final @NotNull PriorityQueue<@NotNull Arrival> arrivals;
        private boolean closed;

        private Endpoint(int index, @NotNull InetSocketAddress address) {
            this.index   = index;
            this.address = address;

            this.links = new ArrayList<>();

            this.arrivals = new PriorityQueue<>();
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
         * Returns the link from this endpoint to another one, created with no latency, jitter or loss when it is first needed.
         */
        private @NotNull Link getLink(@NotNull Endpoint target) {
            while (this.links.size() <= target.index) {
                this.links.add(null);
            }

            Link link = this.links.get(target.index);

            if (link == null) {
                link = new Link(InMemoryDatagramNetwork.this.seed + ((long) this.index << TARGET_SEED_BITS) + target.index);
                this.links.set(target.index, link);
            }

            return link;
        }


        /**
         * Sends one datagram: the link to the target endpoint loses it or queues the remaining bytes of the buffer at the target with their
         * arrival time; a datagram to no open endpoint is lost.
         *
         * @param datagram the datagram, read from its position to its limit, at most {@link #getMaximumDatagramLength()} bytes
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
                    InMemoryDatagramNetwork.this.transmit(this, endpoint, bytes);
                }
            }
        }

        /**
         * Receives the next datagram that arrived into the buffer, from its position; a datagram longer than the remaining space is cut.
         *
         * @param buffer the buffer that receives the datagram
         * @return the sender's address, or {@code null} if no datagram arrived
         * @throws IOException if the endpoint is closed
         */
        @Override
        public @Nullable InetSocketAddress receive(@NotNull ByteBuffer buffer) throws IOException {
            this.requireOpen();

            Arrival arrival = this.arrivals.peek();

            if (arrival == null || arrival.arrivalTime > InMemoryDatagramNetwork.this.clock.getMillis()) {
                return null;
            }

            this.arrivals.poll();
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

    private final @NotNull NetworkClock clock;
    private final boolean clocked;
    private final long seed;

    private final @NotNull List<@NotNull Endpoint> endpoints;

    private long sentCount;
    private int lostCount;

    /**
     * Creates an {@link InMemoryDatagramNetwork} instance without endpoints and without a clock: every datagram that is not lost arrives at
     * once.
     */
    public InMemoryDatagramNetwork() {
        this(() -> 0L, false, 0L);
    }

    /**
     * Creates an {@link InMemoryDatagramNetwork} instance without endpoints whose links may delay datagrams by a clock.
     *
     * @param clock the clock of the arrival times
     * @param seed  the seed of the links' jitter and loss choices
     */
    public InMemoryDatagramNetwork(@NotNull NetworkClock clock, long seed) {
        this(clock, true, seed);
    }

    private InMemoryDatagramNetwork(@NotNull NetworkClock clock, boolean clocked, long seed) {
        this.clock   = clock;
        this.clocked = clocked;
        this.seed    = seed;

        this.endpoints = new ArrayList<>();

        this.sentCount = 0L;
        this.lostCount = 0;
    }

    /**
     * Returns the conditions of the link from one endpoint to another.
     *
     * @param source the sending endpoint
     * @param target the receiving endpoint
     * @return the conditions, {@link LinkConditions#NONE} for a link that was never set
     * @throws IllegalArgumentException if an endpoint is not one of this network
     */
    public @NotNull LinkConditions getConditions(@NotNull DatagramEndpoint source, @NotNull DatagramEndpoint target) {
        return this.requireEndpoint(source).getLink(this.requireEndpoint(target)).conditions;
    }

    /**
     * Sets the conditions of the link from one endpoint to another, one direction only; the datagrams on their way keep their arrival times.
     *
     * @param source     the sending endpoint
     * @param target     the receiving endpoint
     * @param conditions the latency, jitter and loss of the link
     * @throws IllegalArgumentException if an endpoint is not one of this network
     * @throws IllegalStateException    if the conditions delay datagrams and the network has no clock
     */
    public void setConditions(@NotNull DatagramEndpoint source, @NotNull DatagramEndpoint target, @NotNull LinkConditions conditions) {
        if (!this.clocked && conditions.isDelayed()) {
            throw Exceptions.newIllegalStateException("An in-memory network without a clock cannot delay datagrams: {0}", conditions);
        }

        this.requireEndpoint(source).getLink(this.requireEndpoint(target)).conditions = conditions;
    }

    /**
     * @return the datagrams the links lost so far
     */
    public int getLostCount() {
        return this.lostCount;
    }


    /**
     * Opens an endpoint of the network at the next loopback port; the caller closes it.
     *
     * @return the opened endpoint
     */
    public @NotNull DatagramEndpoint open() {
        int index = this.endpoints.size();
        Endpoint endpoint = new Endpoint(index, new InetSocketAddress(InetAddress.getLoopbackAddress(), FIRST_PORT + index));

        this.endpoints.add(endpoint);

        return endpoint;
    }

    /**
     * Sends a datagram over the link from one endpoint to another: lost, or queued at the target with its arrival time.
     */
    private void transmit(@NotNull Endpoint source, @NotNull Endpoint target, byte @NotNull [] bytes) {
        Link link = source.getLink(target);
        long transitMillis = link.conditions.chooseTransitMillis(link.random);

        if (transitMillis == LinkConditions.LOST) {
            this.lostCount++;

            return;
        }

        target.arrivals.add(new Arrival(bytes, source.address, this.clock.getMillis() + transitMillis, this.sentCount++));
    }

    private @NotNull Endpoint requireEndpoint(@NotNull DatagramEndpoint endpoint) {
        int index = this.endpoints.indexOf(endpoint);

        if (index < 0) {
            throw Exceptions.newIllegalArgumentException("{0} is not an endpoint of the in-memory network.", endpoint);
        }

        return this.endpoints.get(index);
    }
}
