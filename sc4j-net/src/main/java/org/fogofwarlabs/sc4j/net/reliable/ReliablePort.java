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
 * Holds the {@link ReliableStream}s of one link, one open stream per remote end: it hands every datagram of the link to the stream it belongs to
 * by the stream ids it carries ({@link ReliableStream#isOwnDatagram}). A port that accepts streams opens a stream for the first data segment of a
 * new stream of a remote end ({@link #accept()}); the new stream replaces an open stream of the same remote end, which then counts as closed by
 * the remote end. A stream that closed leaves the port at its next poll, so the remote end can connect again. The port keeps the last closed
 * stream of every remote end: a later datagram of that stream never opens a stream, and it is answered with a close unless the remote end closed
 * the stream. A datagram that belongs to no stream of the port and is addressed to a stream id is answered with a close in that id's name, so a
 * remote end that missed a close learns it; the rest is dropped.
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
    private final @NotNull ByteBuffer answerBuffer;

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
        this.answerBuffer  = ByteBuffer.allocate(ReliableStream.HEADER_LENGTH);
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
     * Hands every waiting datagram to the stream it belongs to, opening a stream for a new stream of a remote end if the port accepts streams,
     * answers the datagrams of closed or unknown streams with a close, then flushes every stream and moves the closed ones out of the open
     * streams.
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

            if (stream != null && stream.isOwnDatagram(datagram)) {
                stream.handleDatagram(datagram);
            } else if (closed != null && closed.isOwnDatagram(datagram)) {
                closed.answerClosed(datagram);
            } else if (this.accepting && ReliableStream.isOpening(datagram)) {
                ReliableStream<A> opened = new ReliableStream<>(this.link, sender, this.clock, this.timeoutMillis);

                this.add(opened);
                this.accepted.addLast(opened);
                opened.handleDatagram(datagram);
            } else {
                ReliableStream.answerUnknown(this.link, sender, datagram, this.answerBuffer);
            }
        }

        for (int index = this.streamList.size() - 1; index >= 0; index--) {
            ReliableStream<A> stream = this.streamList.get(index);

            stream.flush();

            if (stream.isClosed()) {
                this.streams.remove(stream.getRemote(), stream);
                this.streamList.remove(index);
                this.closedStreams.put(stream.getRemote(), stream);
            }
        }
    }

    /**
     * Adds an open stream; an open stream of the same remote end it replaces counts as closed by the remote end and becomes its last closed
     * stream.
     */
    private void add(@NotNull ReliableStream<A> stream) {
        ReliableStream<A> replaced = this.streams.put(stream.getRemote(), stream);

        if (replaced != null) {
            replaced.closeReplaced();
            this.streamList.remove(replaced);
            this.closedStreams.put(replaced.getRemote(), replaced);
        }

        this.streamList.add(stream);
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
