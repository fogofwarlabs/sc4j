package org.fogofwarlabs.sc4j.beaconlink.client;

import org.fogofwarlabs.sc4j.beaconlink.api.LinkParticipant;
import org.fogofwarlabs.sc4j.beaconlink.channel.ChannelFrame;
import org.fogofwarlabs.sc4j.beaconlink.channel.ChannelFrameType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Holds the relay side of one {@link PeerChannel}. Without a direct path, the channel asks every participant it has a direct open channel
 * to whether that participant has a direct open channel to the other side, and takes the one with the lowest sum of the two measured delays
 * once the answers had {@value PeerChannel#RELAY_SEARCH_MILLIS} ms. As a relay itself, the channel passes datagrams of its participant on
 * to another participant only while the pair's budget holds one ({@link RelayBudget}).
 */
final class RelaySearch {
    private static final long NO_RELAY_DELAY = Long.MAX_VALUE;


    private final @NotNull Map<@NotNull LinkParticipant, @NotNull RelayBudget> budgets;

    private @Nullable PeerChannel best;
    private long bestDelayMillis;
    private long endMillis;

    /**
     * Creates a {@link RelaySearch} instance that searches nothing yet.
     *
     * @param nowMillis the protocol clock time
     */
    RelaySearch(long nowMillis) {
        this.budgets = new HashMap<>();

        this.best            = null;
        this.bestDelayMillis = NO_RELAY_DELAY;
        this.endMillis       = nowMillis;
    }

    /**
     * @return the channel to the relay with the lowest delay to the other side, or {@code null} if no relay answered
     */
    @Nullable PeerChannel findBest() {
        return this.best;
    }

    /**
     * @return the sum of the delays to the best relay and from it to the other side, in milliseconds
     */
    long getBestDelayMillis() {
        return this.bestDelayMillis;
    }

    /**
     * Checks whether the relays had their time to answer.
     *
     * @param nowMillis the protocol clock time
     * @return {@code true} if the search time is over, {@code false} otherwise
     */
    boolean isOver(long nowMillis) {
        return nowMillis >= this.endMillis;
    }


    /**
     * Takes one datagram from the relay budget of the pair from the channel's participant to another participant. The budgets live as long
     * as the channel; there is one per participant the session has a channel to.
     *
     * @param target    the participant the datagram goes to
     * @param nowMillis the protocol clock time
     * @return {@code true} if the datagram may be passed on, {@code false} otherwise (it is dropped)
     */
    boolean takeBudget(@NotNull LinkParticipant target, long nowMillis) {
        return this.budgets.computeIfAbsent(target, key -> new RelayBudget(nowMillis)).take(nowMillis);
    }

    /**
     * Forgets the best relay.
     */
    void clear() {
        this.best            = null;
        this.bestDelayMillis = NO_RELAY_DELAY;
    }

    /**
     * Asks every candidate whether it has a direct open channel to the other side.
     *
     * @param candidates the channels that can relay
     * @param peer       the other side
     * @param nowMillis  the protocol clock time
     */
    void start(@NotNull List<@NotNull PeerChannel> candidates, @NotNull LinkParticipant peer, long nowMillis) {
        byte[] body = peer.getBytes();

        for (PeerChannel candidate : candidates) {
            candidate.sendOnPath(new ChannelFrame(ChannelFrameType.RELAY_QUERY, body));
        }

        this.endMillis = nowMillis + PeerChannel.RELAY_SEARCH_MILLIS;
    }

    /**
     * Records a relay that answered: it becomes the best relay if its total delay is the lowest so far.
     *
     * @param candidate        the channel to the relay
     * @param totalDelayMillis the delay to the relay and from it to the other side, in milliseconds
     */
    void offer(@NotNull PeerChannel candidate, long totalDelayMillis) {
        if (totalDelayMillis < this.bestDelayMillis) {
            this.best            = candidate;
            this.bestDelayMillis = totalDelayMillis;
        }
    }

    /**
     * Forgets a relay whose channel closed.
     *
     * @param closed the closed channel
     */
    void forget(@NotNull PeerChannel closed) {
        if (this.best == closed) {
            this.clear();
        }
    }
}
