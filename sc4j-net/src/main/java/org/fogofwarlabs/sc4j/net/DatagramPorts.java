package org.fogofwarlabs.sc4j.net;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Closeable;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Shares one {@link DatagramLink} between several protocols by port: every datagram on the link is its port number (one byte) and the
 * port's datagram. Each protocol opens its own port ({@link #open}), whose link sends with the port number and receives only the datagrams of
 * that port; a datagram of a port nobody opened is dropped. A port's receive takes datagrams from the shared link until one of its own comes
 * and queues the others at their ports, at most {@value #MAXIMUM_QUEUED_DATAGRAMS} per port (more are lost like any datagram). Sends and
 * receives use buffers the multiplexer reuses, so they allocate nothing once the queues are warm.
 * <p>
 * The multiplexer owns the shared link and closes it; it is not thread-safe.
 *
 * @param <A> the type of the addresses
 */
public final class DatagramPorts<A> implements Closeable {
    /**
     * The largest port number.
     */
    public static final int MAXIMUM_PORT = 0xFF;
    /**
     * The bytes of the port number in front of every datagram.
     */
    public static final int PORT_LENGTH = 1;
    /**
     * The most datagrams queued at one port.
     */
    public static final int MAXIMUM_QUEUED_DATAGRAMS = 1024;

    private static final int PORT_MASK = 0xFF;

    /**
     * Holds one datagram queued at a port with its sender.
     */
    private static final class Arrival<A> {
        private final byte @NotNull [] bytes;
        private @Nullable A sender;
        private int length;

        private Arrival(int capacity) {
            this.bytes  = new byte[capacity];
            this.sender = null;
            this.length = 0;
        }
    }

    /**
     * The link of one open port.
     */
    private final class Port implements DatagramLink<A> {
        private final int number;

        private final @NotNull ArrayDeque<@NotNull Arrival<A>> arrivals;

        private boolean closed;

        private Port(int number) {
            this.number = number;

            this.arrivals = new ArrayDeque<>();

            this.closed = false;
        }

        /**
         * @return the longest datagram the link carries, in bytes: the shared link's less the port number
         */
        @Override
        public int getMaximumDatagramLength() {
            return DatagramPorts.this.getMaximumDatagramLength();
        }


        /**
         * Sends one datagram of the port: the remaining bytes of the buffer behind the port number.
         *
         * @param datagram the datagram, read from its position to its limit, at most {@link #getMaximumDatagramLength()} bytes
         * @param target   the receiver's address
         * @throws IOException if the port is closed, the datagram is too long or the shared link cannot send
         */
        @Override
        public void send(@NotNull ByteBuffer datagram, @NotNull A target) throws IOException {
            this.requireOpen();

            DatagramPorts.this.send(this.number, datagram, target);
        }

        /**
         * Receives the next datagram of the port into the buffer, from its position; a datagram longer than the remaining space is cut.
         * Returns at once when none is waiting.
         *
         * @param buffer the buffer that receives the datagram
         * @return the sender's address, or {@code null} if no datagram is waiting
         * @throws IOException if the port is closed or the shared link cannot receive
         */
        @Override
        public @Nullable A receive(@NotNull ByteBuffer buffer) throws IOException {
            this.requireOpen();

            Arrival<A> arrival = this.arrivals.pollFirst();

            if (arrival != null) {
                A sender = arrival.sender;

                buffer.put(arrival.bytes, 0, Math.min(arrival.length, buffer.remaining()));
                DatagramPorts.this.recycle(arrival);

                return sender;
            }

            return DatagramPorts.this.receiveFor(this, buffer);
        }

        private void queue(@NotNull A sender, @NotNull ByteBuffer datagram) {
            if (this.arrivals.size() >= MAXIMUM_QUEUED_DATAGRAMS) {
                return;
            }

            Arrival<A> arrival = DatagramPorts.this.obtainArrival();
            int length = datagram.remaining();

            datagram.get(arrival.bytes, 0, length);
            arrival.sender = sender;
            arrival.length = length;
            this.arrivals.addLast(arrival);
        }

        private void requireOpen() throws IOException {
            if (this.closed || DatagramPorts.this.closed) {
                throw Exceptions.newIOException("The port {0} is closed.", this.number);
            }
        }


        /**
         * Closes the port: it receives and sends nothing afterwards, and the port number may be opened again.
         */
        @Override
        public void close() {
            if (this.closed) {
                return;
            }

            this.closed = true;

            for (Arrival<A> arrival : this.arrivals) {
                DatagramPorts.this.recycle(arrival);
            }

            this.arrivals.clear();

            if (DatagramPorts.this.ports.get(this.number) == this) {
                DatagramPorts.this.ports.set(this.number, null);
            }
        }
    }

    private final @NotNull DatagramLink<A> link;

    private final @NotNull List<@Nullable Port> ports;

    private final @NotNull ByteBuffer receiveBuffer;
    private final @NotNull ByteBuffer sendBuffer;
    private final @NotNull ArrayDeque<@NotNull Arrival<A>> spareArrivals;

    private boolean closed;

    /**
     * Creates a {@link DatagramPorts} instance over a link without open ports.
     *
     * @param link the shared link, which the multiplexer owns and closes
     * @throws IllegalArgumentException if a datagram of the link cannot hold the port number and a byte
     */
    public DatagramPorts(@NotNull DatagramLink<A> link) {
        int length = link.getMaximumDatagramLength();

        if (length <= PORT_LENGTH) {
            throw Exceptions.newIllegalArgumentException("A datagram of {0} bytes holds no port datagram.", length);
        }

        this.link = link;

        this.ports = new ArrayList<>(Collections.nCopies(MAXIMUM_PORT + 1, null));

        this.receiveBuffer = ByteBuffer.allocate(length);
        this.sendBuffer    = ByteBuffer.allocate(length);
        this.spareArrivals = new ArrayDeque<>();

        this.closed = false;
    }

    /**
     * @return the longest datagram a port carries, in bytes: the shared link's less the port number
     */
    public int getMaximumDatagramLength() {
        return this.link.getMaximumDatagramLength() - PORT_LENGTH;
    }

    /**
     * @param port the port number
     * @return {@code true} if the port is open, {@code false} otherwise
     */
    public boolean isOpen(int port) {
        return port >= 0 && port <= MAXIMUM_PORT && this.ports.get(port) != null;
    }


    /**
     * Opens a port: the returned link sends and receives the datagrams of the port. Closing the link closes the port.
     *
     * @param port the port number, {@code 0} to {@value #MAXIMUM_PORT}
     * @return the port's link
     * @throws IllegalArgumentException if the port number is out of range
     * @throws IllegalStateException    if the port is open already or the multiplexer is closed
     */
    public @NotNull DatagramLink<A> open(int port) {
        if (port < 0 || port > MAXIMUM_PORT) {
            throw Exceptions.newIllegalArgumentException("Invalid port: {0}", port);
        }

        if (this.closed || this.ports.get(port) != null) {
            throw Exceptions.newIllegalStateException("The port {0} is open already or the link is closed.", port);
        }

        Port opened = new Port(port);

        this.ports.set(port, opened);

        return opened;
    }

    private void send(int port, @NotNull ByteBuffer datagram, @NotNull A target) throws IOException {
        if (datagram.remaining() > this.getMaximumDatagramLength()) {
            throw Exceptions.newIOException("A datagram of the port {0} has at most {1} bytes, not {2}.",
                                            port, this.getMaximumDatagramLength(), datagram.remaining());
        }

        ByteBuffer buffer = this.sendBuffer.clear();

        buffer.put((byte) port).put(datagram).flip();
        this.link.send(buffer, target);
    }

    /**
     * Receives from the shared link until a datagram of a port comes, which goes into its buffer; the datagrams of other open ports are
     * queued there.
     */
    private @Nullable A receiveFor(@NotNull Port port, @NotNull ByteBuffer buffer) throws IOException {
        while (true) {
            ByteBuffer datagram = this.receiveBuffer.clear();
            A sender = this.link.receive(datagram);

            if (sender == null) {
                return null;
            }

            datagram.flip();

            if (datagram.remaining() < PORT_LENGTH) {
                continue;
            }

            Port target = this.ports.get(datagram.get() & PORT_MASK);

            if (target == port) {
                int length = Math.min(datagram.remaining(), buffer.remaining());

                buffer.put(datagram.array(), datagram.position(), length);

                return sender;
            }

            if (target != null) {
                target.queue(sender, datagram);
            }
        }
    }

    private @NotNull Arrival<A> obtainArrival() {
        Arrival<A> spare = this.spareArrivals.pollLast();

        return spare != null ? spare : new Arrival<>(this.receiveBuffer.capacity());
    }

    private void recycle(@NotNull Arrival<A> arrival) {
        arrival.sender = null;
        this.spareArrivals.addLast(arrival);
    }


    /**
     * Closes every open port and the shared link. Calling it again does nothing.
     *
     * @throws IOException if the shared link cannot be closed
     */
    @Override
    public void close() throws IOException {
        if (this.closed) {
            return;
        }

        for (Port port : this.ports) {
            if (port != null) {
                port.close();
            }
        }

        this.closed = true;
        this.link.close();
    }
}
