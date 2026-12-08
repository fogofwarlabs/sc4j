package org.fogofwarlabs.sc4j.net.reliable;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.net.DatagramLink;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Closeable;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.*;

/**
 * Holds the {@link ReliableStream}s of one link, one per remote end: it hands every datagram of the link to the stream of its sender. A port
 * that accepts streams opens a stream for the first data segment of an unknown sender ({@link #accept()}); otherwise a datagram of a sender
 * without stream is dropped. A stream that closed leaves the port at its next poll, so the remote end can connect again. A port that does not
 * accept streams answers every later datagram of a remote end whose stream this end closed, or that failed, with a close until it connects to
 * that remote end again, so a remote end that missed the close learns it.
 * <p>
 * The port owns its link and is not thread-safe; its owner polls it ({@link #poll()}).
 *
 * @param <A> the type of the addresses
 */
public final class ReliablePort<A> implements Closeable {
    private final @NotNull DatagramLink<A> link;
    private final @NotNull NetworkClock clock;

    private final boolean accepting;
    private final long timeoutMillis;

    private final @NotNull Map<A, @NotNull ReliableStream<A>> streams;
    private final @NotNull List<@NotNull ReliableStream<A>> streamList;
    private final @NotNull ArrayDeque<@NotNull ReliableStream<A>> accepted;
    private final @NotNull Map<A, @NotNull ReliableStream<A>> closedStreams;

    private final @NotNull ByteBuffer receiveBuffer;

    /**
     * Creates a {@link ReliablePort} instance without streams, whose streams fail after {@value ReliableStream#TIMEOUT_MILLIS} ms without a
     * datagram of their remote end.
     *
     * @param link      the link, which the port owns and closes
     * @param clock     the clock of the streams' resends and timeouts
     * @param accepting {@code true} if a remote end may open a stream ({@link #accept()}), {@code false} if only {@link #connect} opens one
     */
    public ReliablePort(@NotNull DatagramLink<A> link, @NotNull NetworkClock clock, boolean accepting) {
        this(link, clock, accepting, ReliableStream.TIMEOUT_MILLIS);
    }

    /**
     * Creates a {@link ReliablePort} instance without streams.
     *
     * @param link          the link, which the port owns and closes
     * @param clock         the clock of the streams' resends and timeouts
     * @param accepting     {@code true} if a remote end may open a stream ({@link #accept()}), {@code false} if only {@link #connect} opens one
     * @param timeoutMillis the time without a datagram of the remote end after which a stream fails, {@link ReliableStream#NO_TIMEOUT} for never
     * @throws IllegalArgumentException if the timeout is not positive
     */
    public ReliablePort(@NotNull DatagramLink<A> link, @NotNull NetworkClock clock, boolean accepting, long timeoutMillis) {
        if (timeoutMillis <= 0) {
            throw Exceptions.newIllegalArgumentException("The timeout {0} ms is not positive.", timeoutMillis);
        }

        this.link  = link;
        this.clock = clock;

        this.accepting     = accepting;
        this.timeoutMillis = timeoutMillis;

        this.streams       = new HashMap<>();
        this.streamList    = new ArrayList<>();
        this.accepted      = new ArrayDeque<>();
        this.closedStreams = new HashMap<>();

        this.receiveBuffer = ByteBuffer.allocate(link.getMaximumDatagramLength());
    }


    /**
     * Opens a stream to a remote end.
     *
     * @param remote the remote end's address
     * @return the created {@link ReliableStream} instance
     * @throws IllegalStateException if the port has an open stream to the remote end
     */
    public @NotNull ReliableStream<A> connect(@NotNull A remote) {
        ReliableStream<A> existing = this.streams.get(remote);

        if (existing != null && !existing.isClosed()) {
            throw Exceptions.newIllegalStateException("A stream to {0} is open already.", remote);
        }

        ReliableStream<A> stream = new ReliableStream<>(this.link, remote, this.clock, this.timeoutMillis);

        this.add(stream);

        return stream;
    }

    /**
     * Takes the next stream a remote end opened.
     *
     * @return the stream, or {@code null} if no remote end opened one since the previous call
     */
    public @Nullable ReliableStream<A> accept() {
        return this.accepted.pollFirst();
    }

    /**
     * Hands every waiting datagram to the stream of its sender, opening a stream for an accepted sender, answers the remote end of a stream this
     * end closed or that failed with a close, then flushes every stream and forgets the closed ones.
     *
     * @throws IOException if the link fails
     */
    public void poll() throws IOException {
        while (true) {
            ByteBuffer datagram = this.receiveBuffer.clear();
            A sender = this.link.receive(datagram);

            if (sender == null) {
                break;
            }

            datagram.flip();

            ReliableStream<A> stream = this.streams.get(sender);
            ReliableStream<A> closed = this.closedStreams.get(sender);

            if (stream == null && this.accepting && this.isOpening(datagram)) {
                stream = new ReliableStream<>(this.link, sender, this.clock, this.timeoutMillis);

                this.add(stream);
                this.accepted.addLast(stream);
            }

            if (stream != null) {
                stream.handleDatagram(datagram);
            } else if (closed != null) {
                closed.answerClosed(datagram);
            }
        }

        for (int index = this.streamList.size() - 1; index >= 0; index--) {
            ReliableStream<A> stream = this.streamList.get(index);

            stream.flush();

            if (stream.isClosed()) {
                this.streams.remove(stream.getRemote(), stream);
                this.streamList.remove(index);

                if (!this.accepting && !stream.isClosedByPeer()) {
                    this.closedStreams.put(stream.getRemote(), stream);
                }
            }
        }
    }

    private void add(@NotNull ReliableStream<A> stream) {
        ReliableStream<A> replaced = this.streams.put(stream.getRemote(), stream);

        if (replaced != null) {
            this.streamList.remove(replaced);
        }

        this.streamList.add(stream);
        this.closedStreams.remove(stream.getRemote());
    }

    /**
     * Tests whether a datagram opens a stream: the first data segment.
     */
    private boolean isOpening(@NotNull ByteBuffer datagram) {
        return datagram.remaining() >= ReliableStream.HEADER_LENGTH &&
               Byte.toUnsignedInt(datagram.get(datagram.position())) == ReliableStream.DATA && datagram.getInt(datagram.position() + 1) == 0;
    }

    /**
     * Closes every stream (the remote ends are told) and the link. Calling it again does nothing more.
     *
     * @throws IOException if the link cannot be closed
     */
    @Override
    public void close() throws IOException {
        for (ReliableStream<A> stream : this.streamList) {
            stream.close();
        }

        this.streams.clear();
        this.streamList.clear();
        this.accepted.clear();
        this.closedStreams.clear();
        this.link.close();
    }
}
