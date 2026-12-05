package org.fogofwarlabs.sc4j.install;

import org.jetbrains.annotations.NotNull;

import java.nio.file.Path;

/**
 * Resolves the Beacon.Link files of an install ({@link InstallLayout#getBeaconLinkFiles()}), which the launcher and the runtimes it starts
 * share:
 * {@snippet lang = "text":
 * <install>/launcher/seeds.json      the seed list the install ships, in the node list format
 * <userdata>/beaconlink/             the Beacon.Link folder, with the accounts in accounts/
 * <userdata>/beaconlink/nodes.json   the user's node list, once the user saved it
 * <userdata>/beaconlink/peers.json   the peers learned by every session of the install
 * <userdata>/beaconlink/node.json    the settings of the launcher's node
 * <userdata>/beaconlink/peer.key     the key of the launcher's node
 * <userdata>/beaconlink/node.lock    the lock of the launcher that runs the node
 *}
 */
public final class BeaconLinkFiles {
    private static final @NotNull String SEEDS_FILE = "seeds.json";

    private static final @NotNull String FOLDER = "beaconlink";
    private static final @NotNull String NODES_FILE = "nodes.json";
    private static final @NotNull String PEERS_FILE = "peers.json";
    private static final @NotNull String NODE_SETTINGS_FILE = "node.json";
    private static final @NotNull String PEER_KEY_FILE = "peer.key";
    private static final @NotNull String NODE_LOCK_FILE = "node.lock";

    private final @NotNull Path seedsFile;
    private final @NotNull Path directory;

    /**
     * Creates a {@link BeaconLinkFiles} instance.
     *
     * @param launcherDirectory the absolute, normalized launcher distribution folder of the install
     * @param userData          the absolute, normalized user data folder of the install
     */
    BeaconLinkFiles(@NotNull Path launcherDirectory, @NotNull Path userData) {
        this.seedsFile = launcherDirectory.resolve(SEEDS_FILE);
        this.directory = userData.resolve(FOLDER);
    }

    /**
     * @return {@code <install>/launcher/seeds.json}, the seed list the install ships, in the node list format
     */
    public @NotNull Path getSeedsFile() {
        return this.seedsFile;
    }

    /**
     * @return {@code <userdata>/beaconlink}, the Beacon.Link folder of the install, which holds the accounts
     */
    public @NotNull Path getDirectory() {
        return this.directory;
    }

    /**
     * Returns the file of the user's node list, which the launcher writes once the user saves it. While it does not exist, the seed list
     * ({@link #getSeedsFile()}) stands in for it.
     *
     * @return {@code <userdata>/beaconlink/nodes.json}
     */
    public @NotNull Path getNodesFile() {
        return this.directory.resolve(NODES_FILE);
    }

    /**
     * @return {@code <userdata>/beaconlink/peers.json}, the peers that every session of the install learned
     */
    public @NotNull Path getPeersFile() {
        return this.directory.resolve(PEERS_FILE);
    }

    /**
     * @return {@code <userdata>/beaconlink/node.json}, the settings of the launcher's node
     */
    public @NotNull Path getNodeSettingsFile() {
        return this.directory.resolve(NODE_SETTINGS_FILE);
    }

    /**
     * @return {@code <userdata>/beaconlink/peer.key}, the key of the launcher's node
     */
    public @NotNull Path getPeerKeyFile() {
        return this.directory.resolve(PEER_KEY_FILE);
    }

    /**
     * @return {@code <userdata>/beaconlink/node.lock}, the lock that the launcher running the node holds
     */
    public @NotNull Path getNodeLockFile() {
        return this.directory.resolve(NODE_LOCK_FILE);
    }
}
