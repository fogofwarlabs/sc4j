package org.fogofwarlabs.sc4j.net.udp;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.net.DatagramLink;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;

/**
 * Puts the mark of the engine's local network in front of every datagram and drops the received datagrams without it, so that a
 * {@link LanNetwork} talks only with others of its version. The mark is {@code 9C 5C F9} and the version ({@value #PROTOCOL_VERSION}), which
 * starts no request of NAT-PMP, PCP, SSDP, DNS, STUN, DTLS, NTP, CoAP or QUIC.
 *
 * @param <A> the type of the link's addresses
 */
final class MarkedDatagramLink<A> implements DatagramLink<A> {
    /**
     * The length of the mark in bytes.
     */
    static final int MARK_LENGTH = Integer.BYTES;
    /**
     * The version of the local network's datagrams, the last byte of the mark.
     */
    static final int PROTOCOL_VERSION = 1;

    private static final int MARK = 0x9C5CF900 | PROTOCOL_VERSION;

    private final @NotNull DatagramLink<A> link;
    private final int maximumDatagramLength;

    private final @NotNull ByteBuffer sendBuffer;
    private final @NotNull ByteBuffer receiveBuffer;

    /**
     * Creates a {@link MarkedDatagramLink} instance.
     *
     * @param link the link that carries the marked datagrams, which this one closes
     */
    MarkedDatagramLink(@NotNull DatagramLink<A> link) {
        this.link                  = link;
        this.maximumDatagramLength = link.getMaximumDatagramLength() - MARK_LENGTH;

        this.sendBuffer    = ByteBuffer.allocate(link.getMaximumDatagramLength());
        this.receiveBuffer = ByteBuffer.allocate(link.getMaximumDatagramLength());
    }

    /**
     * @return the longest datagram the link carries, in bytes: the carrying link's less the mark
     */
    @Override
    public int getMaximumDatagramLength() {
        return this.maximumDatagramLength;
    }


    /**
     * Sends one datagram with the mark in front.
     *
     * @param datagram the datagram, read from its position to its limit
     * @param target   the receiver's address
     * @throws IOException if the datagram is longer than the maximum or cannot be sent
     */
    @Override
    public void send(@NotNull ByteBuffer datagram, @NotNull A target) throws IOException {
        if (datagram.remaining() > this.maximumDatagramLength) {
            throw Exceptions.newIOException("A datagram of the local network has at most {0} bytes, not {1}.",
                                            this.maximumDatagramLength, datagram.remaining());
        }

        ByteBuffer marked = this.sendBuffer.clear().putInt(MARK).put(datagram).flip();

        this.link.send(marked, target);
    }

    /**
     * Receives the next waiting datagram that has the mark into the buffer, without the mark and from the buffer's position; a datagram
     * longer than the remaining space is cut. Drops the datagrams without the mark. Returns at once when none is waiting.
     *
     * @param buffer the buffer that receives the datagram
     * @return the sender's address, or {@code null} if no datagram is waiting
     * @throws IOException if the link is closed
     */
    @Override
    public @Nullable A receive(@NotNull ByteBuffer buffer) throws IOException {
        while (true) {
            ByteBuffer received = this.receiveBuffer.clear();
            A sender = this.link.receive(received);

            if (sender == null) {
                return null;
            }

            received.flip();

            if (received.remaining() < MARK_LENGTH || received.getInt() != MARK) {
                continue;
            }

            buffer.put(received.array(), received.position(), Math.min(received.remaining(), buffer.remaining()));

            return sender;
        }
    }


    /**
     * Closes the carrying link.
     *
     * @throws IOException if it cannot be closed
     */
    @Override
    public void close() throws IOException {
        this.link.close();
    }
}
