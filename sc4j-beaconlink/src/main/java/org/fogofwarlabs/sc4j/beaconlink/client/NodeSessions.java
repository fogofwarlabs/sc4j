package org.fogofwarlabs.sc4j.beaconlink.client;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkFailure;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkNodeState;
import org.fogofwarlabs.sc4j.beaconlink.peer.MeshPeer;
import org.fogofwarlabs.sc4j.beaconlink.peer.bootstrap.KnownNodes;
import org.fogofwarlabs.sc4j.beaconlink.protocol.file.ConfiguredNode;
import org.fogofwarlabs.sc4j.beaconlink.protocol.identity.IdentityKey;
import org.fogofwarlabs.sc4j.beaconlink.protocol.message.HomeNodeListUtils;
import org.fogofwarlabs.sc4j.beaconlink.protocol.message.NodeEndpoint;
import org.fogofwarlabs.sc4j.beaconlink.protocol.room.RoomKey;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;

/**
 * Holds the {@link NodeSession}s of a client's session and the peers it learns. The session contacts the listed nodes, then at most
 * {@value #MAXIMUM_LEARNED_PEERS} of the best learned peers of the shared peers file ({@link KnownNodes}). It records into that file the nodes that
 * register it (their key answered at their address), the full peers its embedded peer proves, and the peers its listed nodes report in their PEERS
 * answers (a few per answer, only of the same kind of address as the reporting node: public, or local network and loopback; kept as never answered
 * until they answer), and merges them into the file every five minutes and at the close. Listed nodes always come first and are never replaced by
 * learned ones. While the session knows fewer than {@value #FEW_LEARNED_PEERS} learned peers, its listed nodes are asked for full peers again
 * ({@link NodeSession}).
 * <p>
 * The session's home nodes are its first registered nodes, at most {@value HomeNodeListUtils#MAXIMUM_COUNT}.
 */
final class NodeSessions {
    private static final @NotNull Logger LOGGER = Logger.of(NodeSessions.class);

    /**
     * The most nodes of one session: the listed nodes first, then the learned ones.
     */
    private static final int MAXIMUM_NODES = 32;
    /**
     * The most learned peers a session contacts.
     */
    private static final int MAXIMUM_LEARNED_PEERS = 16;
    /**
     * The most peers learned from one PEERS answer.
     */
    private static final int MAXIMUM_LEARNED_PER_ANSWER = 4;
    /**
     * The number of learned peers below which the session asks its listed nodes for full peers again.
     */
    private static final int FEW_LEARNED_PEERS = 8;

    private static boolean isLocalAddress(@NotNull InetAddress address) {
        return address.isLoopbackAddress() || address.isSiteLocalAddress() || address.isLinkLocalAddress() || address.isAnyLocalAddress();
    }


    private final @NotNull BeaconLinkClient client;
    private final @NotNull KnownNodes knownNodes;

    private final @NotNull List<@NotNull NodeSession> nodes;

    /**
     * Creates a {@link NodeSessions} instance with the configured nodes of the known nodes and the best learned peers ({@link KnownNodes#selectPeers},
     * each counting one failed start until it registers the session). Host names of the list are resolved here; a node listed twice at one
     * address is contacted once.
     *
     * @param client     the client whose session contacts the nodes
     * @param knownNodes the run's configured nodes and the shared learned peers, which the session records what it finds into
     * @param nowMillis  the protocol clock time
     */
    NodeSessions(@NotNull BeaconLinkClient client, @NotNull KnownNodes knownNodes, long nowMillis) {
        this.client     = client;
        this.knownNodes = knownNodes;

        this.nodes = new ArrayList<>();

        List<ConfiguredNode> configuredNodes = knownNodes.getConfiguredNodes();
        int learnedLimit = Math.clamp(MAXIMUM_NODES - configuredNodes.size(), 0, MAXIMUM_LEARNED_PEERS);

        for (ConfiguredNode node : configuredNodes) {
            this.add(node, false, nowMillis);
        }

        for (NodeEndpoint learned : knownNodes.selectPeers(learnedLimit, List.of(client.getKey()))) {
            this.add(ConfiguredNode.of(learned), true, nowMillis);
        }
    }

    private void add(@NotNull ConfiguredNode node, boolean learned, long nowMillis) {
        InetSocketAddress address = node.resolve();

        if (this.nodes.size() < MAXIMUM_NODES && (address == null || this.find(address) == null)) {
            this.nodes.add(new NodeSession(this.client, node, address, learned, nowMillis));
        }
    }

    /**
     * @return the run's configured nodes and the shared learned peers the session contacts and records into
     */
    @NotNull KnownNodes getKnownNodes() {
        return this.knownNodes;
    }

    /**
     * @return the session's nodes, in list order
     */
    @NotNull List<@NotNull NodeSession> getAll() {
        return this.nodes;
    }

    /**
     * @return the session's home nodes: its first registered nodes whose key is known, in list order, at most {@value HomeNodeListUtils#MAXIMUM_COUNT}
     */
    @NotNull List<@NotNull NodeSession> getHomeNodes() {
        List<NodeSession> homeNodes = new ArrayList<>(HomeNodeListUtils.MAXIMUM_COUNT);

        for (NodeSession node : this.nodes) {
            if (homeNodes.size() < HomeNodeListUtils.MAXIMUM_COUNT && node.isRegistered() && node.findEndpoint() != null) {
                homeNodes.add(node);
            }
        }

        return homeNodes;
    }

    /**
     * @return the keys and addresses of the session's home nodes, for the records that name them
     */
    @NotNull List<@NotNull NodeEndpoint> getHomeEndpoints() {
        List<NodeEndpoint> endpoints = new ArrayList<>(HomeNodeListUtils.MAXIMUM_COUNT);

        for (NodeSession node : this.getHomeNodes()) {
            NodeEndpoint endpoint = node.findEndpoint();

            if (endpoint != null) {
                endpoints.add(endpoint);
            }
        }

        return endpoints;
    }

    /**
     * @return the address the first registered node observed for the session, or {@code null} while no node is registered
     */
    @Nullable InetSocketAddress findObservedAddress() {
        for (NodeSession node : this.nodes) {
            if (node.isRegistered()) {
                return node.findObservedAddress();
            }
        }

        return null;
    }

    /**
     * @return the addresses the registered nodes observed for the session, in list order
     */
    @NotNull List<@NotNull InetSocketAddress> getObservedAddresses() {
        List<InetSocketAddress> observedAddresses = new ArrayList<>(this.nodes.size());

        for (NodeSession node : this.nodes) {
            InetSocketAddress observed = node.findObservedAddress();

            if (node.isRegistered() && observed != null) {
                observedAddresses.add(observed);
            }
        }

        return observedAddresses;
    }

    /**
     * Returns why no node registers the session: {@link LinkFailure#NO_NODES_CONFIGURED} when the session has no node,
     * {@link LinkFailure#TOO_MANY_CONNECTIONS} when one of them refused it because it holds the most connections of the account,
     * {@link LinkFailure#ALL_NODES_REFUSED} when every node refused it, otherwise {@link LinkFailure#NO_NODE_ANSWERED}.
     *
     * @return the failure, or {@code null} while a node is registered or still being contacted for the first time
     */
    @Nullable LinkFailure findFailure() {
        if (this.nodes.isEmpty()) {
            return LinkFailure.NO_NODES_CONFIGURED;
        }

        boolean refused = true;
        boolean tooManyConnections = false;

        for (NodeSession node : this.nodes) {
            if (node.isRegistered() || !node.isSettled()) {
                return null;
            }

            refused &= node.isRefused();
            tooManyConnections |= node.getState() == LinkNodeState.TOO_MANY_CONNECTIONS;
        }

        if (tooManyConnections) {
            return LinkFailure.TOO_MANY_CONNECTIONS;
        }

        return refused ? LinkFailure.ALL_NODES_REFUSED : LinkFailure.NO_NODE_ANSWERED;
    }

    /**
     * Finds the node at an address.
     *
     * @param address the address
     * @return the node, or {@code null} if the session has no node at the address
     */
    @Nullable NodeSession find(@NotNull InetSocketAddress address) {
        for (NodeSession node : this.nodes) {
            if (address.equals(node.findSocketAddress())) {
                return node;
            }
        }

        return null;
    }

    /**
     * Checks whether the listed nodes are asked for full peers again.
     *
     * @return {@code true} if the session keeps learned peers and knows fewer than {@value #FEW_LEARNED_PEERS} of them, {@code false} otherwise
     */
    boolean needsMore() {
        return this.knownNodes.findPeersFile() != null && this.knownNodes.getPeerCount() < FEW_LEARNED_PEERS;
    }


    /**
     * Adds the home nodes of a room's host as nodes of the session, unless the session is registered at one of them already; they are
     * neither learned nor remembered.
     *
     * @param hostNodes the home nodes of the room's host
     * @param room      the room, for the log
     */
    void addHostNodes(@NotNull List<@NotNull NodeEndpoint> hostNodes, @NotNull RoomKey room) {
        long nowMillis = this.client.getEpochMillis();

        for (NodeEndpoint hostNode : hostNodes) {
            NodeSession known = this.find(hostNode.getAddress());

            if (known != null && known.isRegistered()) {
                return;
            }
        }

        for (NodeEndpoint hostNode : hostNodes) {
            if (this.find(hostNode.getAddress()) == null && !hostNode.getKey().equals(this.client.getKey()) && this.nodes.size() < MAXIMUM_NODES) {
                this.nodes.add(new NodeSession(this.client, ConfiguredNode.of(hostNode), hostNode.getAddress(), true, nowMillis));
                LOGGER.info("BEACON.LINK: registers at the host's node {0} to join {1}", hostNode, room);
            }
        }
    }

    /**
     * Learns the peers that one of the session's listed nodes reported into the shared learned peers, up to {@value #MAXIMUM_LEARNED_PER_ANSWER} of one
     * PEERS answer, as never answered; they are contacted from the next session on. The peers a learned peer reports, nodes the session contacts
     * already, and peers at another kind of address than the reporting node's (public, or local network and loopback), are not taken.
     *
     * @param reporter  the node that reported them
     * @param endpoints the reported peers with their keys
     */
    void learn(@NotNull NodeSession reporter, @NotNull List<@NotNull NodeEndpoint> endpoints) {
        InetSocketAddress reporterAddress = reporter.findSocketAddress();

        if (reporter.isLearned() || reporterAddress == null) {
            return;
        }

        boolean localReporter = isLocalAddress(reporterAddress.getAddress());
        MeshPeer peer = this.client.findPeer();
        long nowMillis = this.client.getEpochMillis();
        int taken = 0;

        for (NodeEndpoint endpoint : endpoints) {
            IdentityKey key = endpoint.getKey();

            if (taken >= MAXIMUM_LEARNED_PER_ANSWER) {
                break;
            }

            if (key.equals(this.client.getKey()) || peer != null && key.equals(peer.getKey()) || this.find(endpoint.getAddress()) != null ||
                isLocalAddress(endpoint.getAddress().getAddress()) != localReporter) {
                continue;
            }

            if (this.knownNodes.learn(endpoint, nowMillis)) {
                taken++;
            }
        }
    }

    /**
     * Called when a node registered the session: the node, its key answered at its address, is recorded into the shared learned peers.
     *
     * @param node the node
     */
    void onRegistered(@NotNull NodeSession node) {
        NodeEndpoint endpoint = node.findEndpoint();

        if (endpoint != null) {
            this.knownNodes.recordSuccess(endpoint, this.client.getEpochMillis());
        }
    }

    /**
     * Carries out the due work of every node: registrations and their refresh, FIND_PEERS requests.
     *
     * @param nowMillis the protocol clock time
     */
    void maintain(long nowMillis) {
        for (NodeSession node : this.nodes) {
            node.maintain(nowMillis);
        }
    }

    /**
     * Merges the learned peers into the shared peers file when the merge is due ({@link #flush}).
     *
     * @param nowMillis the protocol clock time
     */
    void flushWhenDue(long nowMillis) {
        if (this.knownNodes.isFlushDue(nowMillis)) {
            this.flush(nowMillis);
        }
    }

    /**
     * Records the full peers the embedded peer proved and merges the learned peers into the shared peers file.
     *
     * @param nowMillis the protocol clock time
     */
    void flush(long nowMillis) {
        MeshPeer peer = this.client.findPeer();

        if (peer != null) {
            this.knownNodes.recordSuccess(peer.getFullPeerEndpoints(), nowMillis);
        }

        this.knownNodes.flush(nowMillis);
    }

    /**
     * Marks every node as having refused the session because another connection of the account signed it out; no node is contacted again.
     */
    void markSignedOut() {
        for (NodeSession node : this.nodes) {
            node.markSignedOut();
        }
    }

    /**
     * Removes the registrations at every node without waiting for answers.
     */
    void unregister() {
        for (NodeSession node : this.nodes) {
            node.unregister();
        }
    }
}
