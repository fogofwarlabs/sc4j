package org.fogofwarlabs.sc4j.engine.net.transport;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.lockstep.InMemoryLockstepNetwork;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.session.SessionKind;
import org.fogofwarlabs.sc4j.net.InMemoryDatagramNetwork;
import org.fogofwarlabs.sc4j.net.LinkConditions;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.fogofwarlabs.sc4j.net.PeerReachability;
import org.fogofwarlabs.sc4j.net.udp.DatagramEndpoint;
import org.jetbrains.annotations.NotNull;

import java.io.Closeable;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;

/**
 * Connects the participants of a lockstep session inside one process over a simulated network: every participant has a
 * {@link DatagramLockstepTransport} over its endpoint of an {@link InMemoryDatagramNetwork} whose links have their own one-way latency, jitter
 * and loss ({@link LinkConditions}), for headless tests of a game in delay and rollback mode under the conditions of a real network. Lost and
 * late datagrams go through the transport's acknowledgements, resends and redundant inputs as on any other network; the
 * {@link InMemoryLockstepNetwork} is the perfect network without them.
 * <p>
 * The network has its own clock in milliseconds, which only {@link #advance} moves; each link draws its jitter and loss from its own random
 * source of the seed: a run whose participants step in the same order between the same advances is the same every time. A transport delivers
 * the turns of a tick-stamped session with {@link RedundantDelivery}, those of a turn-based one with {@link ResendDelivery}.
 * <p>
 * The network is not thread-safe: the participants run on one thread, or the caller synchronizes them.
 */
public final class SimulatedLockstepNetwork implements Closeable {
    /**
     * The session id of the transports' datagrams.
     */
    private static final int SESSION_ID = 1;

    private final @NotNull List<@NotNull LockstepPeer> peers;

    private final @NotNull InMemoryDatagramNetwork network;
    private final @NotNull List<@NotNull DatagramEndpoint> endpoints;
    private final @NotNull List<@NotNull DatagramLockstepTransport<InetSocketAddress>> transports;
    private final boolean @NotNull [] disconnected;

    private long millis;

    /**
     * Creates a {@link SimulatedLockstepNetwork} instance with one transport per participant over perfect links, at time {@code 0}.
     *
     * @param peers    the participants in execution order, copied
     * @param kind     the kind of the session the transports carry
     * @param timeouts the timing of the transports
     * @param seed     the seed of the links' jitter and loss choices
     * @throws IllegalArgumentException if the list is empty or names a participant twice
     */
    public SimulatedLockstepNetwork(@NotNull List<@NotNull LockstepPeer> peers, @NotNull SessionKind kind, @NotNull TransportTimeouts timeouts,
                                    long seed) {
        if (peers.isEmpty()) {
            throw Exceptions.newIllegalArgumentException("A simulated lockstep network needs a participant.");
        }

        int count = peers.size();
        List<PeerRoute<InetSocketAddress>> routes = new ArrayList<>(count);

        this.peers = List.copyOf(peers);

        this.network      = new InMemoryDatagramNetwork(this::getMillis, seed);
        this.endpoints    = new ArrayList<>(count);
        this.transports   = new ArrayList<>(count);
        this.disconnected = new boolean[count];

        this.millis = 0L;

        for (LockstepPeer peer : this.peers) {
            DatagramEndpoint endpoint = this.network.open();

            this.endpoints.add(endpoint);
            routes.add(new PeerRoute<>(peer, this.getAddress(endpoint)));
        }

        for (int index = 0; index < count; index++) {
            TurnDelivery delivery = kind == SessionKind.TICK_STAMPED ? new RedundantDelivery() : new ResendDelivery();

            this.transports.add(new DatagramLockstepTransport<>(this.endpoints.get(index), PeerReachability.direct(), this::getMillis, timeouts,
                                                                delivery, SESSION_ID, routes, this.peers.get(index)));
        }
    }

    /**
     * @return the participants in execution order
     */
    public @NotNull List<@NotNull LockstepPeer> getPeers() {
        return this.peers;
    }

    /**
     * Returns the transport of one participant.
     *
     * @param peer the participant
     * @return the participant's transport
     * @throws IllegalArgumentException if the peer does not take part
     */
    public @NotNull DatagramLockstepTransport<InetSocketAddress> getTransport(@NotNull LockstepPeer peer) {
        return this.transports.get(this.requireIndex(peer));
    }

    /**
     * @return the network's clock, which the transports use
     */
    public @NotNull NetworkClock getClock() {
        return this::getMillis;
    }

    /**
     * @return the time of the network's clock in milliseconds
     */
    public long getMillis() {
        return this.millis;
    }

    /**
     * @return the datagrams the links lost so far
     */
    public int getLostCount() {
        return this.network.getLostCount();
    }

    /**
     * Returns the conditions of the link from one participant to another.
     *
     * @param source the sending participant
     * @param target the receiving participant
     * @return the conditions of that direction
     * @throws IllegalArgumentException if a peer does not take part
     */
    public @NotNull LinkConditions getConditions(@NotNull LockstepPeer source, @NotNull LockstepPeer target) {
        return this.network.getConditions(this.endpoints.get(this.requireIndex(source)), this.endpoints.get(this.requireIndex(target)));
    }

    /**
     * Sets the conditions of every link between two participants, both directions.
     *
     * @param conditions the latency, jitter and loss of every link
     */
    public void setConditions(@NotNull LinkConditions conditions) {
        for (LockstepPeer source : this.peers) {
            for (LockstepPeer target : this.peers) {
                if (source != target) {
                    this.setConditions(source, target, conditions);
                }
            }
        }
    }

    /**
     * Sets the conditions of the link from one participant to another, one direction only.
     *
     * @param source     the sending participant
     * @param target     the receiving participant
     * @param conditions the latency, jitter and loss of that direction
     * @throws IllegalArgumentException if a peer does not take part
     */
    public void setConditions(@NotNull LockstepPeer source, @NotNull LockstepPeer target, @NotNull LinkConditions conditions) {
        this.network.setConditions(this.endpoints.get(this.requireIndex(source)), this.endpoints.get(this.requireIndex(target)), conditions);
    }


    /**
     * Disconnects a participant, as if its machine vanished: every datagram it sends from now on and every datagram to it is lost, and
     * {@link #advance} no longer polls its transport.
     *
     * @param peer the participant
     * @throws IllegalArgumentException if the peer does not take part
     */
    public void disconnect(@NotNull LockstepPeer peer) {
        int index = this.requireIndex(peer);

        for (LockstepPeer other : this.peers) {
            if (other != peer) {
                this.setConditions(peer, other, LinkConditions.BROKEN);
                this.setConditions(other, peer, LinkConditions.BROKEN);
            }
        }

        this.disconnected[index] = true;
    }

    /**
     * Moves the network's clock forward, then polls the transport of every participant that is not disconnected, in execution order: each
     * takes the datagrams that arrived and sends again what is due.
     *
     * @param millis the milliseconds to move the clock, {@code 0} or more
     * @throws IllegalArgumentException if the time is negative
     * @throws UncheckedIOException     if a transport fails
     */
    public void advance(long millis) {
        if (millis < 0L) {
            throw Exceptions.newIllegalArgumentException("The clock of a simulated lockstep network cannot go back {0} ms.", -millis);
        }

        this.millis += millis;

        for (int index = 0; index < this.transports.size(); index++) {
            if (!this.disconnected[index]) {
                this.transports.get(index).poll();
            }
        }
    }

    private @NotNull InetSocketAddress getAddress(@NotNull DatagramEndpoint endpoint) {
        try {
            return endpoint.getLocalAddress();
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
    }

    private int requireIndex(@NotNull LockstepPeer peer) {
        int index = this.peers.indexOf(peer);

        if (index < 0) {
            throw Exceptions.newIllegalArgumentException("{0} does not take part in the simulated lockstep network.", peer);
        }

        return index;
    }


    /**
     * Closes the endpoints of every participant; the transports send and receive nothing afterwards.
     */
    @Override
    public void close() {
        for (DatagramEndpoint endpoint : this.endpoints) {
            IgnoreException.execute(
                    endpoint::close
            );
        }
    }
}
