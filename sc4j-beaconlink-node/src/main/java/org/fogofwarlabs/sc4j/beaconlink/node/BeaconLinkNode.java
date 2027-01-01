package org.fogofwarlabs.sc4j.beaconlink.node;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.beaconlink.peer.MeshPeer;
import org.fogofwarlabs.sc4j.beaconlink.peer.PeerSocket;
import org.fogofwarlabs.sc4j.beaconlink.peer.bootstrap.KnownNodes;
import org.fogofwarlabs.sc4j.beaconlink.peer.bootstrap.PeerBootstrap;
import org.fogofwarlabs.sc4j.beaconlink.protocol.ProtocolClock;
import org.fogofwarlabs.sc4j.beaconlink.protocol.identity.IdentityKey;
import org.fogofwarlabs.sc4j.beaconlink.protocol.message.NodeEndpoint;
import org.fogofwarlabs.sc4j.net.nat.mapping.PortMapper;
import org.fogofwarlabs.sc4j.net.nat.mapping.PortMappingConfiguration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Closeable;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.concurrent.CountDownLatch;

/**
 * Runs a Beacon.Link node on a socket of its own, in a work scope of its own opened in a parent scope: the socket's {@link MeshPeer} joins
 * the network through the known nodes ({@link PeerBootstrap#run}) in a durable task of the scope's blocking lane until the node is closed or
 * the scope closes; the scope's close never interrupts the task and waits for its end. The learned peers are merged into the peers file of
 * the known nodes every five minutes and when the node stops, and the socket is closed then.
 * <p>
 * With a port mapping configuration the node asks the routers to map its port ({@link PortMapper}) and hands the mapper the address the peers
 * observe after every poll; the mapping whose external address equals it is kept. The node's state is published as a
 * {@link BeaconLinkNodeStatus} after every poll.
 * <p>
 * The headless node program and the launcher run this node; they choose the socket, the key and the known nodes.
 */
public final class BeaconLinkNode implements Closeable {
    private static final @NotNull Logger LOGGER = Logger.of(BeaconLinkNode.class);
    private static final @NotNull String WORK_SCOPE_NAME = "beaconlink-node";
    private static final @NotNull String TASK_LABEL = "beaconlink-node";

    /**
     * Starts a node on an opened socket. The node owns the socket from the call on; a start that fails closes it.
     *
     * @param socket      the opened socket of the node's peer
     * @param knownNodes  the configured nodes and the learned peers the node joins through
     * @param clock       the protocol clock
     * @param portMapping how the node's port is mapped, or {@code null} to map nothing
     * @param parent      the scope the node's work scope opens in
     * @return the started node
     * @throws IOException           if the socket's local address cannot be read
     * @throws IllegalStateException if the parent scope is closed
     */
    public static @NotNull BeaconLinkNode start(@NotNull PeerSocket socket, @NotNull KnownNodes knownNodes, @NotNull ProtocolClock clock,
                                                @Nullable PortMappingConfiguration portMapping, @NotNull WorkScope parent) throws IOException {
        return start(socket, knownNodes, clock, portMapping, parent, () -> {
        });
    }

    /**
     * Starts a node on an opened socket with an action after every poll. The node owns the socket from the call on; a start that fails closes it.
     *
     * @param socket      the opened socket of the node's peer
     * @param knownNodes  the configured nodes and the learned peers the node joins through
     * @param clock       the protocol clock
     * @param portMapping how the node's port is mapped, or {@code null} to map nothing
     * @param parent      the scope the node's work scope opens in
     * @param afterPoll   called in the node's task after every poll, after the status is published
     * @return the started node
     * @throws IOException           if the socket's local address cannot be read
     * @throws IllegalStateException if the parent scope is closed
     */
    public static @NotNull BeaconLinkNode start(@NotNull PeerSocket socket, @NotNull KnownNodes knownNodes, @NotNull ProtocolClock clock,
                                                @Nullable PortMappingConfiguration portMapping, @NotNull WorkScope parent,
                                                @NotNull Runnable afterPoll) throws IOException {
        WorkScope work;

        try {
            work = parent.openChild(WORK_SCOPE_NAME);
        } catch (IllegalStateException exception) {
            socket.close();

            throw exception;
        }

        PortMapper mapper = null;

        try {
            BeaconLinkNode node = new BeaconLinkNode(socket, knownNodes, clock, work);

            if (portMapping != null) {
                mapper = PortMapper.start(node.localAddress.getPort(), portMapping, work);

                node.portMapper = mapper;
                node.status     = node.createStatus();
            }

            work.getBlocking().executeDurable(TASK_LABEL, () -> node.run(afterPoll));

            return node;
        } catch (IOException | RuntimeException exception) {
            PortMapper started = mapper;

            IgnoreException.execute(
                    socket::close,
                    () -> {
                        if (started != null) {
                            started.close();
                        }
                    },
                    work::close
            );

            throw exception;
        }
    }


    private final @NotNull PeerSocket socket;
    private final @NotNull InetSocketAddress localAddress;

    private final @NotNull PeerBootstrap bootstrap;
    private final @NotNull ProtocolClock clock;
    private final @NotNull WorkScope work;
    private final @NotNull CountDownLatch stopped;

    private volatile @Nullable PortMapper portMapper;

    private volatile @NotNull List<@NotNull NodeEndpoint> liveNodes;
    private volatile @NotNull BeaconLinkNodeStatus status;

    private boolean closed;

    /**
     * Creates a {@link BeaconLinkNode} instance that is not running yet.
     *
     * @param socket     the opened socket of the node's peer
     * @param knownNodes the configured nodes and the learned peers the node joins through
     * @param clock      the protocol clock
     * @param work       the node's work scope, which the node closes
     * @throws IOException if the socket's local address cannot be read
     */
    private BeaconLinkNode(@NotNull PeerSocket socket, @NotNull KnownNodes knownNodes, @NotNull ProtocolClock clock,
                           @NotNull WorkScope work) throws IOException {
        this.socket       = socket;
        this.localAddress = socket.getLocalAddress();

        this.bootstrap = new PeerBootstrap(socket.getPeer(), knownNodes, PeerBootstrap.DEFAULT_CONNECT_TIMEOUT_MILLIS);
        this.clock     = clock;
        this.work      = work;
        this.stopped   = new CountDownLatch(1);

        this.portMapper = null;

        this.liveNodes = List.of();
        this.status    = this.createStatus();

        this.closed = false;
    }

    /**
     * @return the address the node listens on
     */
    public @NotNull InetSocketAddress getLocalAddress() {
        return this.localAddress;
    }

    /**
     * @return the node's peer key
     */
    public @NotNull IdentityKey getKey() {
        return this.socket.getPeer().getKey();
    }

    /**
     * Returns the nodes proved at their address as of the last poll. May be called from any thread.
     *
     * @return the full peers of the routing table, then the leaves
     */
    public @NotNull List<@NotNull NodeEndpoint> getLiveNodes() {
        return this.liveNodes;
    }

    /**
     * Returns the node's state as of its last poll. May be called from any thread.
     *
     * @return the node's state
     */
    public @NotNull BeaconLinkNodeStatus getStatus() {
        return this.status;
    }


    /**
     * Waits until the node's task has ended: after {@link #close()} or the close of the parent scope.
     *
     * @throws InterruptedException if the wait is interrupted
     */
    public void join() throws InterruptedException {
        this.stopped.await();
    }

    private void run(@NotNull Runnable afterPoll) {
        MeshPeer peer = this.socket.getPeer();

        try {
            this.bootstrap.run(this.socket, this.clock, () -> {
                PortMapper mapper = this.portMapper;
                InetSocketAddress observed = peer.findObservedAddress();

                if (this.work.isClosed()) {
                    this.socket.stop();
                }

                if (mapper != null && observed != null) {
                    mapper.checkObservedAddress(observed.getAddress());
                }

                this.liveNodes = List.copyOf(peer.getLivePeers());
                this.status    = this.createStatus();

                afterPoll.run();
            });
        } catch (IOException exception) {
            LOGGER.exception(LogLevel.WARNING, exception, "BEACON.LINK: the node stopped.");
        } finally {
            this.socket.close();
            this.stopped.countDown();
        }
    }

    private @NotNull BeaconLinkNodeStatus createStatus() {
        MeshPeer peer = this.socket.getPeer();
        PortMapper mapper = this.portMapper;

        return new BeaconLinkNodeStatus(this.localAddress, peer.findObservedAddress(), peer.getReachability(), this.bootstrap.getState(),
                                        this.liveNodes.size(), this.bootstrap.getKnownNodes().getPeerCount(),
                                        mapper == null ? null : mapper.getState(), mapper == null ? null : mapper.findMapping());
    }


    /**
     * Stops the node: stops its task and waits for it (the learned peers are merged into the peers file and the socket is closed as it ends),
     * releases the port mapping and closes the node's work scope. Closing a closed node does nothing.
     */
    @Override
    public synchronized void close() {
        if (this.closed) {
            return;
        }

        PortMapper mapper = this.portMapper;

        this.closed = true;
        this.socket.stop();

        try {
            this.join();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }

        if (mapper != null) {
            mapper.close();
        }

        this.work.close();
    }
}
