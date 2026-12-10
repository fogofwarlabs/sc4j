package org.fogofwarlabs.sc4j.net.reliable;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.net.DatagramLink;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.TreeMap;
import java.util.concurrent.ThreadLocalRandom;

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
 * Every stream end draws a random stream id other than {@value #NO_STREAM_ID} when it is created, and every datagram carries the id of the
 * sending end and the id of the receiving end as far as the sender heard it. A stream takes only the datagrams addressed to its id, or to no id
 * yet, from the remote end's id it heard first; the datagrams of an earlier stream between the same two addresses never reach it.
 * <p>
 * Wire format, big-endian: the segment type (one byte), the sender's stream id and the receiver's stream id (four bytes each, the receiver's
 * {@value #NO_STREAM_ID} while the sender heard nothing of it) and the segment number (four bytes), then for a data segment ({@value #DATA})
 * its stream bytes; an acknowledgement ({@value #ACKNOWLEDGEMENT}) carries the number of segments its sender holds without gap, a close
 * ({@value #CLOSE}) the number of data segments its sender sent. A malformed datagram is ignored.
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
     * The bytes of a segment's header: its type, the sender's and the receiver's stream ids and its number.
     */
    public static final int HEADER_LENGTH = 1 + 3 * Integer.BYTES;
    /**
     * The stream id a datagram carries for a receiver its sender heard nothing of; no stream end has it.
     */
    public static final int NO_STREAM_ID = 0;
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

    private static final int SOURCE_OFFSET = 1;
    private static final int DESTINATION_OFFSET = SOURCE_OFFSET + Integer.BYTES;
    private static final int NUMBER_OFFSET = DESTINATION_OFFSET + Integer.BYTES;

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

    /**
     * Tests whether a datagram opens a stream: the first data segment of a sender that heard nothing of the receiver.
     *
     * @param datagram the datagram, from its position to its limit, which is not read
     * @return {@code true} if the datagram opens a stream, {@code false} otherwise
     */
    static boolean isOpening(@NotNull ByteBuffer datagram) {
        return isSegment(datagram) && readType(datagram) == DATA && readDestinationStreamId(datagram) == NO_STREAM_ID && readNumber(datagram) == 0;
    }

    /**
     * Answers a datagram that belongs to no stream of the receiver with a close in the name of the stream id it is addressed to, so the remote
     * end of a stream that is gone learns it; a close, a datagram addressed to no id and a malformed datagram get no answer.
     *
     * @param <A>      the type of the addresses
     * @param link     the link to answer on
     * @param sender   the datagram's sender
     * @param datagram the datagram, from its position to its limit, which is not read
     * @param buffer   a buffer of at least {@value #HEADER_LENGTH} bytes for the close
     * @throws IOException if the link cannot send the close
     */
    static <A> void answerUnknown(@NotNull DatagramLink<A> link, @NotNull A sender, @NotNull ByteBuffer datagram,
                                  @NotNull ByteBuffer buffer) throws IOException {
        if (isSegment(datagram) && readType(datagram) != CLOSE && readDestinationStreamId(datagram) != NO_STREAM_ID) {
            buffer.clear().put((byte) CLOSE).putInt(readDestinationStreamId(datagram)).putInt(readSourceStreamId(datagram)).putInt(0);
            link.send(buffer.flip(), sender);
        }
    }

    /**
     * Tests whether a datagram holds a whole header from a sender with a stream id.
     */
    private static boolean isSegment(@NotNull ByteBuffer datagram) {
        return datagram.remaining() >= HEADER_LENGTH && readSourceStreamId(datagram) != NO_STREAM_ID;
    }

    private static int readType(@NotNull ByteBuffer datagram) {
        return Byte.toUnsignedInt(datagram.get(datagram.position()));
    }

    private static int readSourceStreamId(@NotNull ByteBuffer datagram) {
        return datagram.getInt(datagram.position() + SOURCE_OFFSET);
    }

    private static int readDestinationStreamId(@NotNull ByteBuffer datagram) {
        return datagram.getInt(datagram.position() + DESTINATION_OFFSET);
    }

    private static int readNumber(@NotNull ByteBuffer datagram) {
        return datagram.getInt(datagram.position() + NUMBER_OFFSET);
    }

    private static int createStreamId() {
        int streamId = ThreadLocalRandom.current().nextInt();

        while (streamId == NO_STREAM_ID) {
            streamId = ThreadLocalRandom.current().nextInt();
        }

        return streamId;
    }


    private final @NotNull DatagramLink<A> link;
    private final @NotNull A remote;
    private final @NotNull NetworkClock clock;
    private final long timeoutMillis;

    private final int streamId;
    private int remoteStreamId;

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

        this.streamId       = createStreamId();
        this.remoteStreamId = NO_STREAM_ID;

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
     * @return {@code true} if the remote end closed the stream or opened another one in its place, {@code false} otherwise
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
                ByteBuffer datagram = ByteBuffer.wrap(segment.datagram).putInt(DESTINATION_OFFSET, this.remoteStreamId);

                segment.sentMillis = now;
                segment.resent     = true;
                resent             = true;
                this.send(datagram, now);
            }
        }

        if (resent) {
            this.roundTrip.backOff();
        }

        int capacity = this.link.getMaximumDatagramLength();

        while (this.unacknowledged.size() < WINDOW_SEGMENTS && !this.writes.isEmpty()) {
            ByteBuffer datagram = ByteBuffer.allocate(capacity);

            datagram.put((byte) DATA).putInt(this.streamId).putInt(this.remoteStreamId).putInt(this.nextSegment);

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
     * Takes one datagram of the remote end: stores a data segment in order and acknowledges it, takes an acknowledgement or a close. The first
     * datagram taken sets the remote end's stream id; a datagram of another stream ({@link #isOwnDatagram}) is ignored.
     *
     * @param datagram the datagram, from its position to its limit
     * @throws IOException if the link cannot send the acknowledgement
     */
    public void handleDatagram(@NotNull ByteBuffer datagram) throws IOException {
        if (this.isClosed() || !this.isOwnDatagram(datagram)) {
            return;
        }

        long now = this.clock.getMillis();
        int type = readType(datagram);
        int number = readNumber(datagram);

        this.remoteStreamId = readSourceStreamId(datagram);
        this.heardMillis    = now;
        datagram.position(datagram.position() + HEADER_LENGTH);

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
     * Tests whether a datagram belongs to the stream: it is addressed to this end's stream id or to no id, and comes from the remote end's
     * stream id once the stream heard it. A closed stream that never heard the remote end takes only datagrams addressed to its id, so a new
     * stream of the remote end does not belong to it.
     *
     * @param datagram the datagram, from its position to its limit, which is not read
     * @return {@code true} if the datagram belongs to the stream, {@code false} otherwise
     */
    public boolean isOwnDatagram(@NotNull ByteBuffer datagram) {
        if (!isSegment(datagram)) {
            return false;
        }

        int destination = readDestinationStreamId(datagram);

        if (destination != NO_STREAM_ID && destination != this.streamId) {
            return false;
        }

        if (this.remoteStreamId != NO_STREAM_ID) {
            return readSourceStreamId(datagram) == this.remoteStreamId;
        }

        return destination == this.streamId || !this.isClosed();
    }

    /**
     * Answers a datagram of the stream after this end closed it or it failed: anything but a close gets a close, so a remote end that missed
     * the close learns it. A stream the remote end closed answers nothing.
     *
     * @param datagram the datagram, from its position to its limit, which is not read
     * @throws IOException if the link cannot send the close
     */
    void answerClosed(@NotNull ByteBuffer datagram) throws IOException {
        if (!this.closedByPeer && readType(datagram) != CLOSE) {
            this.sendControl(CLOSE, readSourceStreamId(datagram), this.nextSegment, this.clock.getMillis());
        }
    }

    /**
     * Ends the stream because the remote end opened another stream in its place: an open stream counts as closed by the remote end, a closed
     * one stays as it is.
     */
    void closeReplaced() {
        if (!this.isClosed()) {
            this.closedByPeer = true;
            this.clear();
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
        this.sendControl(type, this.remoteStreamId, number, now);
    }

    private void sendControl(int type, int destinationStreamId, int number, long now) throws IOException {
        this.send(this.controlBuffer.clear().put((byte) type).putInt(this.streamId).putInt(destinationStreamId).putInt(number).flip(), now);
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
