package org.fogofwarlabs.sc4j.launcher.node;

import org.fogofwarlabs.sc4j.beaconlink.node.BeaconLinkNode;
import org.fogofwarlabs.sc4j.beaconlink.node.BeaconLinkNodeStatus;
import org.jetbrains.annotations.NotNull;

/**
 * Holds a snapshot of the launcher's node: the settings it runs with and the state of its {@link BeaconLinkNode}. Instances are immutable.
 */
public final class LauncherNodeStatus {
    private final @NotNull NodeSettings settings;
    private final @NotNull BeaconLinkNodeStatus node;

    /**
     * Creates a {@link LauncherNodeStatus} instance.
     *
     * @param settings the settings the node runs with
     * @param node     the state of the node
     */
    public LauncherNodeStatus(@NotNull NodeSettings settings, @NotNull BeaconLinkNodeStatus node) {
        this.settings = settings;
        this.node     = node;
    }

    /**
     * @return the settings the node runs with
     */
    public @NotNull NodeSettings getSettings() {
        return this.settings;
    }

    /**
     * @return the state of the node: its addresses, reachability, join state, node counts and port mapping
     */
    public @NotNull BeaconLinkNodeStatus getNode() {
        return this.node;
    }
}
