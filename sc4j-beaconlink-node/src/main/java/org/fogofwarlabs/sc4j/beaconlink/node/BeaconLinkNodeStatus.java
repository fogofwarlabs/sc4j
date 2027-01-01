package org.fogofwarlabs.sc4j.beaconlink.node;

import org.fogofwarlabs.sc4j.beaconlink.peer.bootstrap.BootstrapState;
import org.fogofwarlabs.sc4j.beaconlink.peer.reachability.Reachability;
import org.fogofwarlabs.sc4j.net.nat.mapping.PortMapping;
import org.fogofwarlabs.sc4j.net.nat.mapping.PortMappingState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.InetSocketAddress;

/**
 * Holds a snapshot of a {@link BeaconLinkNode}: its local address, its observed address, the result of its reachability self-test, its network
 * join state, its node counts and the state of the mapping of its port. Instances are immutable.
 */
public final class BeaconLinkNodeStatus {
    private final @NotNull InetSocketAddress localAddress;
    private final @Nullable InetSocketAddress observedAddress;

    private final @NotNull Reachability reachability;
    private final @NotNull BootstrapState bootstrapState;

    private final int liveNodeCount;
    private final int learnedPeerCount;

    private final @Nullable PortMappingState portMappingState;
    private final @Nullable PortMapping portMapping;

    /**
     * Creates a {@link BeaconLinkNodeStatus} instance.
     *
     * @param localAddress     the address the node listens on
     * @param observedAddress  the node's address as another peer observed it, or {@code null} if not known yet
     * @param reachability     the result of the reachability self-test so far
     * @param bootstrapState   the node's network join state
     * @param liveNodeCount    the number of live nodes
     * @param learnedPeerCount the number of learned peers kept for later starts
     * @param portMappingState the state of the mapping of the node's port, or {@code null} if the node maps nothing
     * @param portMapping      the mapping kept for the observed address, or {@code null} while none is kept
     */
    public BeaconLinkNodeStatus(@NotNull InetSocketAddress localAddress, @Nullable InetSocketAddress observedAddress,
                                @NotNull Reachability reachability, @NotNull BootstrapState bootstrapState,
                                int liveNodeCount, int learnedPeerCount,
                                @Nullable PortMappingState portMappingState, @Nullable PortMapping portMapping) {
        this.localAddress    = localAddress;
        this.observedAddress = observedAddress;

        this.reachability   = reachability;
        this.bootstrapState = bootstrapState;

        this.liveNodeCount    = liveNodeCount;
        this.learnedPeerCount = learnedPeerCount;

        this.portMappingState = portMappingState;
        this.portMapping      = portMapping;
    }

    /**
     * @return the address the node listens on
     */
    public @NotNull InetSocketAddress getLocalAddress() {
        return this.localAddress;
    }

    /**
     * @return the node's address as another peer observed it, or {@code null} if not known yet
     */
    public @Nullable InetSocketAddress findObservedAddress() {
        return this.observedAddress;
    }

    /**
     * @return the result of the reachability self-test so far, whose {@link Reachability#isFullPeer()} tells whether the node is a full peer
     */
    public @NotNull Reachability getReachability() {
        return this.reachability;
    }

    /**
     * @return the node's network join state
     */
    public @NotNull BootstrapState getBootstrapState() {
        return this.bootstrapState;
    }

    /**
     * @return the number of live nodes
     */
    public int getLiveNodeCount() {
        return this.liveNodeCount;
    }

    /**
     * @return the number of learned peers kept for later starts
     */
    public int getLearnedPeerCount() {
        return this.learnedPeerCount;
    }

    /**
     * @return the state of the mapping of the node's port, or {@code null} if the node maps nothing
     */
    public @Nullable PortMappingState findPortMappingState() {
        return this.portMappingState;
    }

    /**
     * @return the mapping of the node's port kept for the observed address, or {@code null} while none is kept
     */
    public @Nullable PortMapping findPortMapping() {
        return this.portMapping;
    }
}
