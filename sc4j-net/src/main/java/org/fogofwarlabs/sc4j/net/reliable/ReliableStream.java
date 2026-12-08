package org.fogofwarlabs.sc4j.net.reliable;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.net.DatagramLink;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.TreeMap;

/**
 * Carries a stream of bytes to one remote end over a {@link DatagramLink}, reliably and in order: the written bytes are cut into numbered
 * segments that fit one datagram of the link; the receiver acknowledges the segments it holds without gap, and the sender keeps at most
 * {@value #WINDOW_SEGMENTS} segments unacknowledged and sends each one again after the retransmission timeout of its
 * {@link RoundTripEstimator} (from {@value #MINIMUM_RESEND_MILLIS} to {@value #MAXIMUM_RESEND_MILLIS} ms, growing while nothing is
 * acknowledged). A stream that sent nothing for {@value #KEEP_ALIVE_MILLIS} ms sends an acknowledgement, so both ends hear each other; a
 * stream that heard nothing of the remote end for its timeout ({@value #TIMEOUT_MILLIS} ms unless created with another) fails, a stream
 * without timeout ({@link #NO_TIMEOUT}) keeps sending until it is closed. Closing a stream tells the remote end. Messages over the stream are
 * framed by {@link MessageFraming}.
 * <p>
 * The stream does not receive from the link itself: its owner hands it the remote end's datagrams ({@link #handleDatagram}), usually through
 * a {@link ReliablePort}, and calls {@link #flush()} regularly.
 * <p>
 * Wire format, big-endian: the segment type (one byte) and the segment number (four bytes), then for a data segment ({@value #DATA}) its stream
 * bytes; an acknowledgement ({@value #ACKNOWLEDGEMENT}) carries the number of segments its sender holds without gap, a close ({@value #CLOSE})
 * the number of data segments its sender sent. A malformed datagram is ignored.
 * <p>
 * The stream is not thread-safe and never blocks.
 *
 * @param <A> the type of the addresses
 */
public final class ReliableStream<A> {
    /**
     * The most data segments sent and not acknowledged.
     */
    public static final int WINDOW_SEGMENTS = 64;
    /**
     * The time without a sent datagram after which a stream sends an acknowledgement.
     */
    public static final long KEEP_ALIVE_MILLIS = 1000L;
    /**
     * The time without a datagram of the remote end after which a stream fails, unless it was created with another timeout.
     */
    public static final long TIMEOUT_MILLIS = 10_000L;
    /**
     * The timeout of a stream that never fails; its owner decides when the remote end is gone.
     */
    public static final long NO_TIMEOUT = Long.MAX_VALUE;
    /**
     * The retransmission timeout before the first round trip was measured.
     */
    public static final long INITIAL_RESEND_MILLIS = 250L;
    /**
     * The least retransmission timeout.
     */
    public static final long MINIMUM_RESEND_MILLIS = 100L;
    /**
     * The largest retransmission timeout.
     */
    public static final long MAXIMUM_RESEND_MILLIS = 4000L;
    /**
     * The bytes of a segment's header: its type and its number.
     */
    public static final int HEADER_LENGTH = 1 + Integer.BYTES;
    /**
     * The type of a data segment.
     */
    public static final int DATA = 1;
    /**
     * The type of an acknowledgement.
     */
    public static final int ACKNOWLEDGEMENT = 2;
    /**
     * The type of a close.
     */
    public static final int CLOSE = 3;

    /**
     * Holds one sent data segment with the time it was last sent.
     */
    private static final class Segment {
        private final byte @NotNull [] datagram;

        private long sentMillis;
        private boolean resent;

        private Segment(byte @NotNull [] datagram, long sentMillis) {
            this.datagram = datagram;

            this.sentMillis = sentMillis;
            this.resent     = false;
        }
    }

    private final @NotNull DatagramLink<A> link;
    private final @NotNull A remote;
    private final @NotNull NetworkClock clock;
    private final long timeoutMillis;

    private final @NotNull ArrayDeque<@NotNull ByteBuffer> writes;
    private final @NotNull ArrayDeque<@NotNull Segment> unacknowledged;

    private final @NotNull RoundTripEstimator roundTrip;

    private final @NotNull ByteBuffer controlBuffer;

    private int nextSegment;
    private long lastSentMillis;

    private final @NotNull TreeMap<@NotNull Integer, byte @NotNull []> early;
    private final @NotNull ArrayDeque<@NotNull ByteBuffer> arrived;

    private int expectedSegment;
    private int available;
    private long heardMillis;

    private boolean closeAfterWrites;
    private boolean closedByPeer;
    private boolean failed;
    private boolean closed;

    /**
     * Creates a {@link ReliableStream} instance to a remote end, open at once, that fails after {@value #TIMEOUT_MILLIS} ms without a datagram
     * of the remote end.
     *
     * @param link   the link, which the stream does not own
     * @param remote the remote end's address
     * @param clock  the clock of the resends and timeouts
     * @throws IllegalArgumentException if a datagram of the link cannot hold a header and a byte
     */
    public ReliableStream(@NotNull DatagramLink<A> link, @NotNull A remote, @NotNull NetworkClock clock) {
        this(link, remote, clock, TIMEOUT_MILLIS);
    }

    /**
     * Creates a {@link ReliableStream} instance to a remote end, open at once.
     *
     * @param link          the link, which the stream does not own
     * @param remote        the remote end's address
     * @param clock         the clock of the resends and timeouts
     * @param timeoutMillis the time without a datagram of the remote end after which the stream fails, {@link #NO_TIMEOUT} for never
     * @throws IllegalArgumentException if a datagram of the link cannot hold a header and a byte, or the timeout is not positive
     */
    public ReliableStream(@NotNull DatagramLink<A> link, @NotNull A remote, @NotNull NetworkClock clock, long timeoutMillis) {
        if (link.getMaximumDatagramLength() <= HEADER_LENGTH) {
            throw Exceptions.newIllegalArgumentException("A datagram of {0} bytes holds no stream segment.", link.getMaximumDatagramLength());
        }

        if (timeoutMillis <= 0) {
            throw Exceptions.newIllegalArgumentException("The timeout {0} ms is not positive.", timeoutMillis);
        }

        long now = clock.getMillis();

        this.link          = link;
        this.remote        = remote;
        this.clock         = clock;
        this.timeoutMillis = timeoutMillis;

        this.writes         = new ArrayDeque<>();
        this.unacknowledged = new ArrayDeque<>();

        this.roundTrip = new RoundTripEstimator(INITIAL_RESEND_MILLIS, MINIMUM_RESEND_MILLIS, MAXIMUM_RESEND_MILLIS);

        this.controlBuffer = ByteBuffer.allocate(HEADER_LENGTH);

        this.nextSegment    = 0;
        this.lastSentMillis = now;

        this.early   = new TreeMap<>();
        this.arrived = new ArrayDeque<>();

        this.expectedSegment = 0;
        this.available       = 0;
        this.heardMillis     = now;

        this.closeAfterWrites = false;
        this.closedByPeer     = false;
        this.failed           = false;
        this.closed           = false;
    }

    /**
     * @return the remote end's address
     */
    public @NotNull A getRemote() {
        return this.remote;
    }

    /**
     * @return the round trip to the remote end as the stream measures it
     */
    public @NotNull RoundTripEstimator getRoundTrip() {
        return this.roundTrip;
    }

    /**
     * @return the bytes that arrived in order and were not read yet
     */
    public int getAvailable() {
        return this.available;
    }

    /**
     * @return {@code true} if every written byte was acknowledged, {@code false} otherwise
     */
    public boolean isFlushed() {
        return this.writes.isEmpty() && this.unacknowledged.isEmpty();
    }

    /**
     * @return {@code true} if the stream was closed by either end or failed, {@code false} otherwise
     */
    public boolean isClosed() {
        return this.closed || this.closedByPeer || this.failed;
    }

    /**
     * @return {@code true} if the remote end closed the stream, {@code false} otherwise
     */
    public boolean isClosedByPeer() {
        return this.closedByPeer;
    }

    /**
     * @return the time without a datagram of the remote end after which the stream fails, {@link #NO_TIMEOUT} for never
     */
    public long getTimeoutMillis() {
        return this.timeoutMillis;
    }

    /**
     * @return {@code true} if the stream heard nothing of the remote end for its timeout, {@code false} otherwise
     */
    public boolean isFailed() {
        return this.failed;
    }


    /**
     * Queues bytes; they go out at the next {@link #flush()}. A closed stream ignores them.
     *
     * @param bytes the bytes, which the stream keeps until they are sent
     */
    public void write(byte @NotNull [] bytes) {
        if (!this.isClosed() && bytes.length > 0) {
            this.writes.addLast(ByteBuffer.wrap(bytes));
        }
    }

    /**
     * Reads the bytes that arrived in order into a buffer, as many as fit.
     *
     * @param target the buffer, filled from its position
     * @return the number of bytes read
     */
    public int read(@NotNull ByteBuffer target) {
        int read = 0;

        while (target.hasRemaining() && !this.arrived.isEmpty()) {
            ByteBuffer chunk = this.arrived.getFirst();
            int length = Math.min(chunk.remaining(), target.remaining());

            target.put(chunk.array(), chunk.position(), length);
            chunk.position(chunk.position() + length);
            read += length;

            if (!chunk.hasRemaining()) {
                this.arrived.removeFirst();
            }
        }

        this.available -= read;

        return read;
    }

    /**
     * Sends what is due: the unacknowledged segments whose timeout expired, new segments within the window, an acknowledgement after
     * {@value #KEEP_ALIVE_MILLIS} ms without a sent datagram. A stream that heard nothing for its timeout fails; a stream marked to close closes
     * once every written byte was acknowledged.
     *
     * @throws IOException if the link cannot send
     */
    public void flush() throws IOException {
        if (this.isClosed()) {
            return;
        }

        long now = this.clock.getMillis();

        if (now - this.heardMillis >= this.timeoutMillis) {
            this.failed = true;
            this.clear();

            return;
        }

        boolean resent = false;

        for (Segment segment : this.unacknowledged) {
            if (now - segment.sentMillis >= this.roundTrip.getTimeoutMillis()) {
                segment.sentMillis = now;
                segment.resent     = true;
                resent             = true;
                this.send(ByteBuffer.wrap(segment.datagram), now);
            }
        }

        if (resent) {
            this.roundTrip.backOff();
        }

        int capacity = this.link.getMaximumDatagramLength();

        while (this.unacknowledged.size() < WINDOW_SEGMENTS && !this.writes.isEmpty()) {
            ByteBuffer datagram = ByteBuffer.allocate(capacity);

            datagram.put((byte) DATA).putInt(this.nextSegment);

            while (datagram.hasRemaining() && !this.writes.isEmpty()) {
                ByteBuffer next = this.writes.getFirst();
                int length = Math.min(datagram.remaining(), next.remaining());

                datagram.put(next.array(), next.position(), length);
                next.position(next.position() + length);

                if (!next.hasRemaining()) {
                    this.writes.removeFirst();
                }
            }

            byte[] bytes = new byte[datagram.position()];

            datagram.flip().get(bytes);
            this.unacknowledged.addLast(new Segment(bytes, now));
            this.nextSegment++;
            this.send(ByteBuffer.wrap(bytes), now);
        }

        if (this.closeAfterWrites && this.isFlushed()) {
            this.close();
        } else if (now - this.lastSentMillis >= KEEP_ALIVE_MILLIS) {
            this.sendControl(ACKNOWLEDGEMENT, this.expectedSegment, now);
        }
    }

    /**
     * Closes the stream once every written byte was acknowledged.
     *
     * @throws IOException if the link cannot send
     */
    public void closeAfterWrites() throws IOException {
        this.closeAfterWrites = true;
        this.flush();
    }

    /**
     * Takes one datagram of the remote end: stores a data segment in order and acknowledges it, takes an acknowledgement or a close.
     *
     * @param datagram the datagram, from its position to its limit
     * @throws IOException if the link cannot send the acknowledgement
     */
    public void handleDatagram(@NotNull ByteBuffer datagram) throws IOException {
        if (this.isClosed() || datagram.remaining() < HEADER_LENGTH) {
            return;
        }

        long now = this.clock.getMillis();
        int type = Byte.toUnsignedInt(datagram.get());
        int number = datagram.getInt();

        this.heardMillis = now;

        switch (type) {
            case DATA -> this.handleData(number, datagram, now);
            case ACKNOWLEDGEMENT -> this.handleAcknowledgement(number, now);
            case CLOSE -> {
                this.closedByPeer = true;
                this.clear();
            }
            default -> {
                // An unknown segment type is ignored like any malformed datagram.
            }
        }
    }

    /**
     * Answers a datagram of the remote end after this end closed the stream or the stream failed: anything but a close gets a close, so a
     * remote end that missed the close learns it.
     *
     * @param datagram the datagram, from its position to its limit
     * @throws IOException if the link cannot send the close
     */
    void answerClosed(@NotNull ByteBuffer datagram) throws IOException {
        if (datagram.remaining() >= HEADER_LENGTH && Byte.toUnsignedInt(datagram.get(datagram.position())) != CLOSE) {
            this.sendControl(CLOSE, this.nextSegment, this.clock.getMillis());
        }
    }

    private void handleData(int number, @NotNull ByteBuffer datagram, long now) throws IOException {
        if (number >= this.expectedSegment && number - this.expectedSegment < WINDOW_SEGMENTS && !this.early.containsKey(number)) {
            byte[] bytes = new byte[datagram.remaining()];

            datagram.get(bytes);
            this.early.put(number, bytes);
        }

        byte[] next = this.early.remove(this.expectedSegment);

        while (next != null) {
            this.arrived.addLast(ByteBuffer.wrap(next));
            this.available += next.length;
            this.expectedSegment++;
            next = this.early.remove(this.expectedSegment);
        }

        this.sendControl(ACKNOWLEDGEMENT, this.expectedSegment, now);
    }

    /**
     * Forgets the segments the remote end holds; the newest of them gives a round trip sample unless it was sent again.
     */
    private void handleAcknowledgement(int held, long now) {
        Segment newest = null;

        while (!this.unacknowledged.isEmpty() && this.nextSegment - this.unacknowledged.size() < held) {
            newest = this.unacknowledged.removeFirst();
        }

        if (newest != null) {
            if (!newest.resent) {
                this.roundTrip.addSample(now - newest.sentMillis);
            }

            this.roundTrip.resetBackOff();
        }
    }

    private void send(@NotNull ByteBuffer datagram, long now) throws IOException {
        this.link.send(datagram, this.remote);
        this.lastSentMillis = now;
    }

    private void sendControl(int type, int number, long now) throws IOException {
        this.send(this.controlBuffer.clear().put((byte) type).putInt(number).flip(), now);
    }

    private void clear() {
        this.writes.clear();
        this.unacknowledged.clear();
        this.early.clear();
    }

    /**
     * Closes the stream and tells the remote end, unless it closed the stream or the stream failed. The close goes out once; if it is lost, a
     * {@link ReliablePort} that does not accept streams answers the remote end's next datagram with another close. Otherwise a remote end that
     * missed the close fails after its timeout, and one without timeout keeps sending until its owner closes it.
     */
    public void close() {
        if (this.isClosed()) {
            return;
        }

        try {
            this.sendControl(CLOSE, this.nextSegment, this.clock.getMillis());
        } catch (IOException exception) {
            // The link is closed: the close is lost.
        }

        this.closed = true;
        this.clear();
        this.arrived.clear();
        this.available = 0;
    }
}
