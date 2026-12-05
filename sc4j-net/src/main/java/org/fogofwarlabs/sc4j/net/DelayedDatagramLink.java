package org.fogofwarlabs.sc4j.net;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.PriorityQueue;
import java.util.Random;

/**
 * Wraps a datagram link with injected latency, jitter and loss, for tests and for trying a network game under bad conditions: a sent datagram
 * is lost by a seeded random choice, otherwise held for the latency plus a random part of the jitter and then sent through the wrapped link,
 * so jitter also reorders datagrams. The held datagrams go out at the link's next send or receive once their time on the {@link NetworkClock}
 * came; datagrams of the same release time keep their order. It wraps any link: a UDP endpoint, a port of a {@link GameNetwork}.
 * <p>
 * The wrapper is not thread-safe, like the protocols that use it.
 *
 * @param <A> the type of the addresses
 */
public final class DelayedDatagramLink<A> implements DatagramLink<A> {
    private static final int PERCENT = 100;

    /**
     * Holds a datagram until its release time.
     */
    private static final class HeldDatagram<A> implements Comparable<HeldDatagram<A>> {
        private final byte @NotNull [] bytes;
        private final @NotNull A target;

        private final long releaseTime;
        private final long order;

        private HeldDatagram(byte @NotNull [] bytes, @NotNull A target, long releaseTime, long order) {
            this.bytes  = bytes;
            this.target = target;

            this.releaseTime = releaseTime;
            this.order       = order;
        }

        @Override
        public int compareTo(@NotNull HeldDatagram<A> other) {
            int byTime = Long.compare(this.releaseTime, other.releaseTime);

            return byTime != 0 ? byTime : Long.compare(this.order, other.order);
        }
    }

    private final @NotNull DatagramLink<A> link;
    private final @NotNull NetworkClock clock;
    private final @NotNull Random random;

    private final long latencyMillis;
    private final long jitterMillis;
    private final int lossPercent;

    private final @NotNull PriorityQueue<@NotNull HeldDatagram<A>> held;

    private long sentCount;
    private int lostCount;

    /**
     * Creates a {@link DelayedDatagramLink} instance.
     *
     * @param link          the wrapped link, which the wrapper closes
     * @param clock         the clock of the release times
     * @param seed          the seed of the jitter and loss choices
     * @param latencyMillis the time every datagram is held, {@code 0} or more
     * @param jitterMillis  the most time a datagram is held on top of the latency, {@code 0} or more
     * @param lossPercent   the share of datagrams lost, {@code 0} to {@code 100}
     * @throws IllegalArgumentException if a value is out of its range
     */
    public DelayedDatagramLink(@NotNull DatagramLink<A> link, @NotNull NetworkClock clock, long seed,
                               long latencyMillis, long jitterMillis, int lossPercent) {
        if (latencyMillis < 0L || jitterMillis < 0L || lossPercent < 0 || lossPercent > PERCENT) {
            throw Exceptions.newIllegalArgumentException("Invalid link: {0} ms latency, {1} ms jitter, {2}% loss.",
                                                         latencyMillis, jitterMillis, lossPercent);
        }

        this.link   = link;
        this.clock  = clock;
        this.random = new Random(seed);

        this.latencyMillis = latencyMillis;
        this.jitterMillis  = jitterMillis;
        this.lossPercent   = lossPercent;

        this.held = new PriorityQueue<>();

        this.sentCount = 0L;
        this.lostCount = 0;
    }

    /**
     * @return the longest datagram the link carries, in bytes: the wrapped link's
     */
    @Override
    public int getMaximumDatagramLength() {
        return this.link.getMaximumDatagramLength();
    }

    /**
     * @return the datagrams the link lost so far
     */
    public int getLostCount() {
        return this.lostCount;
    }


    /**
     * Sends one datagram through the link: it is lost, or held until its release time; then every held datagram whose time came goes out.
     *
     * @param datagram the datagram, read from its position to its limit
     * @param target   the receiver's address
     * @throws IOException if the link is closed or a datagram cannot be sent
     */
    @Override
    public void send(@NotNull ByteBuffer datagram, @NotNull A target) throws IOException {
        byte[] bytes = new byte[datagram.remaining()];
        long now = this.clock.getMillis();

        datagram.get(bytes);

        if (this.random.nextInt(PERCENT) < this.lossPercent) {
            this.lostCount++;
        } else {
            long jitter = this.jitterMillis > 0L ? this.random.nextLong(this.jitterMillis + 1L) : 0L;

            this.held.add(new HeldDatagram<>(bytes, target, now + this.latencyMillis + jitter, this.sentCount++));
        }

        this.release(now);
    }

    /**
     * Receives the next waiting datagram of the wrapped link, after every held datagram whose time came went out.
     *
     * @param buffer the buffer that receives the datagram
     * @return the sender's address, or {@code null} if no datagram is waiting
     * @throws IOException if the link is closed or a datagram cannot be sent
     */
    @Override
    public @Nullable A receive(@NotNull ByteBuffer buffer) throws IOException {
        this.release(this.clock.getMillis());

        return this.link.receive(buffer);
    }

    /**
     * Sends every held datagram whose release time came, in release order.
     *
     * @param now the time of the clock
     * @throws IOException if the link is closed or a datagram cannot be sent
     */
    private void release(long now) throws IOException {
        HeldDatagram<A> next = this.held.peek();

        while (next != null && next.releaseTime <= now) {
            this.held.poll();
            this.link.send(ByteBuffer.wrap(next.bytes), next.target);

            next = this.held.peek();
        }
    }

    /**
     * Closes the wrapped link; the held datagrams are lost.
     *
     * @throws IOException if the link cannot be closed
     */
    @Override
    public void close() throws IOException {
        this.held.clear();
        this.link.close();
    }
}
