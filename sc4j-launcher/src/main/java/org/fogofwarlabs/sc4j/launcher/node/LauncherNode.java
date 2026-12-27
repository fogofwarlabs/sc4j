package org.fogofwarlabs.sc4j.launcher.node;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.beaconlink.node.BeaconLinkNode;
import org.fogofwarlabs.sc4j.beaconlink.peer.PeerSocket;
import org.fogofwarlabs.sc4j.beaconlink.peer.bootstrap.KnownNodes;
import org.fogofwarlabs.sc4j.beaconlink.peer.configuration.PeerConfiguration;
import org.fogofwarlabs.sc4j.beaconlink.protocol.ProtocolClock;
import org.fogofwarlabs.sc4j.beaconlink.protocol.file.ConfiguredNode;
import org.fogofwarlabs.sc4j.beaconlink.protocol.identity.IdentityKey;
import org.fogofwarlabs.sc4j.beaconlink.protocol.identity.IdentityKeyFileUtils;
import org.fogofwarlabs.sc4j.beaconlink.protocol.identity.IdentityKeyPair;
import org.fogofwarlabs.sc4j.beaconlink.protocol.message.NodeEndpoint;
import org.fogofwarlabs.sc4j.install.BeaconLinkFiles;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.net.nat.mapping.PortMapper;
import org.fogofwarlabs.sc4j.net.nat.mapping.PortMappingConfiguration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Closeable;
import java.io.IOException;
import java.net.BindException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.security.SecureRandom;
import java.util.List;

/**
 * Hosts the Beacon.Link node of a computer in its launcher: a {@link BeaconLinkNode} with the install's peer key
 * ({@link BeaconLinkFiles#getPeerKeyFile()}) on its own socket, run in the given work scope while the launcher is open.
 * <p>
 * One launcher of an install runs the node: starting takes the lock file of the install's Beacon.Link folder
 * ({@link BeaconLinkFiles#getNodeLockFile()}). A further launcher of the install finds it locked and runs no node ({@link LauncherNodeRunner}
 * tries again later).
 * <p>
 * The role ({@link NodeSettings}) decides how the node takes part. In the {@link NodeRole#AUTOMATIC} role it listens on its port on every
 * IPv4 interface (on a free port, logged, if another program holds that port) and becomes a full peer once its reachability self-test
 * passes; until then, or if the test fails, it is a leaf. With port mapping on ({@link NodeSettings#isPortMapping()}), the automatic role
 * asks the routers to map the node's port ({@link PortMapper}); the mapping whose external address equals the address observed by the
 * self-test is kept, and the others are released. In the {@link NodeRole#OFF} role it is leaf-only on a free port and maps nothing.
 * <p>
 * Either way it joins through the user's node list once saved, otherwise through the shipped seed list ({@link KnownNodes#readConfiguredNodes}), and
 * through the learned peers of the install's shared peers file, which it merges into the file every five minutes and when it stops. Host
 * names are resolved in the node's task. The node's state is read as a {@link LauncherNodeStatus}.
 */
public final class LauncherNode implements Closeable {
    private static final @NotNull Logger LOGGER = Logger.of(LauncherNode.class);

    private static final @NotNull InetAddress EVERY_IPV4_INTERFACE = InetAddress.ofLiteral("0.0.0.0");
    private static final int ANY_PORT = 0;

    /**
     * Starts the node of an install with its settings, the default limits and timings and the system clock, unless another launcher of the
     * install runs it.
     *
     * @param install  the install
     * @param settings the node's settings
     * @param work     the work scope of the node's task and port mapping
     * @return the started node, or {@code null} if another launcher of the install holds the node
     * @throws IOException           if the lock file or the key cannot be read or written, or the socket cannot be opened
     * @throws IllegalStateException if the work scope is closed
     */
    public static @Nullable LauncherNode start(@NotNull InstallLayout install, @NotNull NodeSettings settings, @NotNull WorkScope work) throws IOException {
        return start(install, settings, EVERY_IPV4_INTERFACE, new PeerConfiguration.Builder(), ProtocolClock.SYSTEM,
                     PortMappingConfiguration.createDefault(), work);
    }

    /**
     * Starts the node of an install, unless another launcher of the install runs it.
     *
     * @param install       the install
     * @param settings      the node's settings
     * @param host          the address the socket listens on: every IPv4 interface for the user, the loopback address in tests
     * @param configuration the node's limits and timings; the role sets its leaf-only flag
     * @param clock         the protocol clock
     * @param portMapping   how the node's port is mapped in the automatic role with port mapping on, or {@code null} to map nothing
     * @param work          the work scope of the node's task and port mapping
     * @return the started node, or {@code null} if another launcher of the install holds the node
     * @throws IOException           if the lock file or the key cannot be read or written, or the socket cannot be opened
     * @throws IllegalStateException if the work scope is closed
     */
    public static @Nullable LauncherNode start(@NotNull InstallLayout install, @NotNull NodeSettings settings, @NotNull InetAddress host,
                                               @NotNull PeerConfiguration.Builder configuration, @NotNull ProtocolClock clock,
                                               @Nullable PortMappingConfiguration portMapping, @NotNull WorkScope work) throws IOException {
        BeaconLinkFiles files = install.getBeaconLinkFiles();

        Files.createDirectories(files.getDirectory());

        FileChannel lockChannel = FileChannel.open(files.getNodeLockFile(), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        FileLock lock;

        try {
            lock = lockChannel.tryLock();
        } catch (OverlappingFileLockException exception) {
            // Another launcher in this process holds the node.
            lock = null;
        } catch (IOException | RuntimeException exception) {
            IgnoreException.execute(
                    lockChannel::close
            );

            throw exception;
        }

        if (lock == null) {
            lockChannel.close();
            LOGGER.info("BEACON.LINK: another launcher of {0} runs the node.", install.getRoot());

            return null;
        }

        FileLock heldLock = lock;
        SecureRandom random = new SecureRandom();
        PeerConfiguration peerConfiguration = configuration.setLeafOnly(settings.getRole() == NodeRole.OFF).build();
        boolean mapped = portMapping != null && settings.getRole() == NodeRole.AUTOMATIC && settings.isPortMapping();
        BeaconLinkNode node;

        try {
            IdentityKeyPair keyPair = IdentityKeyFileUtils.readOrCreate(files.getPeerKeyFile(), random);
            KnownNodes knownNodes = KnownNodes.open(readConfiguredNodes(files), files.getPeersFile());
            PeerSocket socket = openSocket(settings, host, peerConfiguration, keyPair, clock, random);

            node = BeaconLinkNode.start(socket, knownNodes, clock, mapped ? portMapping : null, work);
        } catch (IOException | RuntimeException exception) {
            IgnoreException.execute(
                    heldLock::release,
                    lockChannel::close
            );

            throw exception;
        }

        LOGGER.info("BEACON.LINK: launcher node {0} at {1}, role {2}", node.getKey(), node.getLocalAddress(), settings.getRole().getName());

        return new LauncherNode(settings, node, lockChannel, heldLock);
    }

    /**
     * Opens the node's socket: on the settings' port in the automatic role, or on a free port if that port is taken or the role is off.
     *
     * @param settings      the node's settings
     * @param host          the address the socket listens on
     * @param configuration the node's limits and timings
     * @param keyPair       the node's key pair
     * @param clock         the protocol clock
     * @param random        the random source
     * @return the opened socket
     * @throws IOException if the socket cannot be opened
     */
    private static @NotNull PeerSocket openSocket(@NotNull NodeSettings settings, @NotNull InetAddress host, @NotNull PeerConfiguration configuration,
                                                  @NotNull IdentityKeyPair keyPair, @NotNull ProtocolClock clock, @NotNull SecureRandom random) throws IOException {
        if (settings.getRole() == NodeRole.AUTOMATIC) {
            try {
                return PeerSocket.open(configuration, keyPair, new InetSocketAddress(host, settings.getPort()), clock, random);
            } catch (BindException exception) {
                LOGGER.warning("BEACON.LINK: the node port {0} is taken ({1}); the node listens on a free port.", settings.getPort(),
                               exception.getMessage());
            }
        }

        return PeerSocket.open(configuration, keyPair, new InetSocketAddress(host, ANY_PORT), clock, random);
    }

    private static @NotNull List<@NotNull ConfiguredNode> readConfiguredNodes(@NotNull BeaconLinkFiles files) {
        try {
            return KnownNodes.readConfiguredNodes(files.getNodesFile(), files.getSeedsFile());
        } catch (IOException exception) {
            LOGGER.warning("BEACON.LINK: the launcher node joins without configured nodes: {0}", exception.getMessage());

            return List.of();
        }
    }


    private final @NotNull NodeSettings settings;
    private final @NotNull BeaconLinkNode node;

    private final @NotNull FileChannel lockChannel;
    private final @NotNull FileLock lock;

    private boolean closed;

    private LauncherNode(@NotNull NodeSettings settings, @NotNull BeaconLinkNode node, @NotNull FileChannel lockChannel, @NotNull FileLock lock) {
        this.settings = settings;
        this.node     = node;

        this.lockChannel = lockChannel;
        this.lock        = lock;

        this.closed = false;
    }

    /**
     * @return the address the node listens on
     */
    public @NotNull InetSocketAddress getLocalAddress() {
        return this.node.getLocalAddress();
    }

    /**
     * @return the node's peer key
     */
    public @NotNull IdentityKey getKey() {
        return this.node.getKey();
    }

    /**
     * Returns the nodes proved at their address as of the last poll. May be called from any thread.
     *
     * @return the full peers of the routing table, then the leaves
     */
    public @NotNull List<@NotNull NodeEndpoint> getLiveNodes() {
        return this.node.getLiveNodes();
    }

    /**
     * Returns the node's state as of its last poll with the settings it runs with. May be called from any thread.
     *
     * @return the node's state
     */
    public @NotNull LauncherNodeStatus getStatus() {
        return new LauncherNodeStatus(this.settings, this.node.getStatus());
    }


    /**
     * Stops the node (the learned peers are merged into the peers file as it ends), releases the port mapping, and releases the lock file.
     * Closing a closed node does nothing.
     */
    @Override
    public synchronized void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;
        this.node.close();

        IgnoreException.execute(
                this.lock::release,
                this.lockChannel::close
        );
    }
}
