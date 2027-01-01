package org.fogofwarlabs.sc4j.beaconlink.node;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.base.work.WorkService;
import org.fogofwarlabs.sc4j.base.work.WorkSettings;
import org.fogofwarlabs.sc4j.beaconlink.peer.PeerSocket;
import org.fogofwarlabs.sc4j.beaconlink.peer.bootstrap.BootstrapState;
import org.fogofwarlabs.sc4j.beaconlink.peer.bootstrap.KnownNodes;
import org.fogofwarlabs.sc4j.beaconlink.peer.bootstrap.LearnedPeer;
import org.fogofwarlabs.sc4j.beaconlink.peer.bootstrap.PeerStore;
import org.fogofwarlabs.sc4j.beaconlink.peer.configuration.PeerConfiguration;
import org.fogofwarlabs.sc4j.beaconlink.protocol.file.ConfiguredNode;
import org.fogofwarlabs.sc4j.beaconlink.protocol.identity.IdentityKeyPair;
import org.fogofwarlabs.sc4j.beaconlink.protocol.message.NodeEndpoint;
import org.fogofwarlabs.sc4j.beaconlink.protocol.test.ManualProtocolClock;
import org.fogofwarlabs.sc4j.net.nat.mapping.MappingProtocol;
import org.fogofwarlabs.sc4j.net.nat.test.GatewayScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.StandardProtocolFamily;
import java.nio.channels.DatagramChannel;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * Tests the headless Beacon.Link node on 127.0.0.1 with a manual protocol clock: joining through a known node, the end of the node when its
 * parent scope closes, a start that fails and the release of the port mapping at the close.
 */
final class BeaconLinkNodeTest {
    private static final @NotNull InetAddress LOOPBACK = InetAddress.ofLiteral("127.0.0.1");
    private static final @NotNull InetAddress MAPPED_ADDRESS = InetAddress.ofLiteral("203.0.113.7");
    private static final @NotNull Duration STOP_TIMEOUT = Duration.ofSeconds(10);
    private static final long WAIT_MILLIS = 60_000L;
    private static final long CHECK_MILLIS = 10L;
    private static final long STEP_MILLIS = 100L;
    private static final long TEST_SECONDS = 120L;

    private static void await(@NotNull ManualProtocolClock clock, @NotNull BooleanSupplier condition, @NotNull String description) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(WAIT_MILLIS);

        while (!condition.getAsBoolean()) {
            if (System.nanoTime() >= deadline) {
                throw Exceptions.newAssertionError("Not reached in {0} ms: {1}", WAIT_MILLIS, description);
            }

            clock.advance(STEP_MILLIS);
            Thread.sleep(CHECK_MILLIS);
        }
    }

    private static boolean isBindable(@NotNull InetSocketAddress address) {
        try (DatagramChannel channel = DatagramChannel.open(StandardProtocolFamily.INET)) {
            channel.bind(address);

            return true;
        } catch (IOException exception) {
            return false;
        }
    }

    private final @NotNull WorkService service;
    private final @NotNull ManualProtocolClock clock;

    BeaconLinkNodeTest() {
        this.service = WorkService.create(new WorkSettings.Builder().setStopTimeout(STOP_TIMEOUT).build());
        this.clock   = new ManualProtocolClock();
    }

    @AfterEach
    void closeService() {
        this.service.close();
    }

    private @NotNull PeerSocket openSocket() throws IOException {
        SecureRandom random = new SecureRandom();

        return PeerSocket.open(PeerConfiguration.createDefault(), IdentityKeyPair.generate(random), new InetSocketAddress(LOOPBACK, 0), this.clock,
                               random);
    }

    @Test
    @Timeout(TEST_SECONDS)
    void closing_the_parent_scope_stops_the_node_merges_its_peers_and_closes_its_socket(@TempDir @NotNull Path directory) throws IOException,
                                                                                                                                 InterruptedException {
        Path peersFile = directory.resolve(PeerStore.FILE_NAME);

        try (BeaconLinkNode seed = BeaconLinkNode.start(this.openSocket(), KnownNodes.open(List.of(), null), this.clock, null, this.service.getRoot())) {
            NodeEndpoint seedEndpoint = new NodeEndpoint(seed.getKey(), seed.getLocalAddress());
            WorkScope parent = this.service.getRoot().openChild("launcher");
            BeaconLinkNode node = BeaconLinkNode.start(this.openSocket(), KnownNodes.open(List.of(ConfiguredNode.of(seedEndpoint)), peersFile),
                                                       this.clock, null, parent);
            InetSocketAddress address = node.getLocalAddress();

            await(this.clock, () -> node.getStatus().getBootstrapState() == BootstrapState.CONNECTED && node.getLiveNodes().contains(seedEndpoint),
                  "the node joins the seed");

            Assertions.assertFalse(isBindable(address), "the running node holds its socket");

            parent.close();
            node.join();

            List<NodeEndpoint> learned = PeerStore.open(peersFile).getPeers().stream().map(LearnedPeer::getEndpoint).toList();

            Assertions.assertEquals(List.of(seedEndpoint), learned, "the node merges the peers it learned into the peers file");
            Assertions.assertTrue(isBindable(address), "the stopped node closed its socket");
        }
    }

    @Test
    void a_start_that_fails_closes_the_socket() throws IOException {
        WorkScope parent = this.service.getRoot().openChild("closed");
        PeerSocket socket = this.openSocket();
        InetSocketAddress address = socket.getLocalAddress();

        parent.close();

        Assertions.assertThrows(IllegalStateException.class, () -> BeaconLinkNode.start(socket, KnownNodes.open(List.of(), null), this.clock, null, parent));
        Assertions.assertTrue(isBindable(address), "the failed start closed the socket");
    }

    @Test
    @Timeout(TEST_SECONDS)
    void close_releases_the_port_mapping(@TempDir @NotNull Path directory) throws IOException, InterruptedException {
        try (GatewayScenario gateway = GatewayScenario.open(MAPPED_ADDRESS)) {
            BeaconLinkNode node = BeaconLinkNode.start(this.openSocket(), KnownNodes.open(List.of(), directory.resolve(PeerStore.FILE_NAME)), this.clock,
                                                       gateway.createConfiguration().build(), this.service.getRoot());

            try {
                Assertions.assertTrue(gateway.awaitRequestedLifetimes(MappingProtocol.PCP, lifetimes -> !lifetimes.isEmpty(), GatewayScenario.WAIT_MILLIS),
                                      "the router maps the node's port: " + gateway.describeRequests());
                Assertions.assertNotNull(node.getStatus().findPortMappingState(), "the node runs a port mapper");
            } finally {
                node.close();
            }

            Assertions.assertTrue(gateway.awaitRequestedLifetimes(MappingProtocol.PCP, lifetimes -> lifetimes.size() > 1, GatewayScenario.WAIT_MILLIS),
                                  "the router receives the release: " + gateway.describeRequests());

            List<Integer> lifetimes = gateway.getRequestedLifetimes(MappingProtocol.PCP);

            Assertions.assertEquals(2, lifetimes.size(), gateway.describeRequests());
            Assertions.assertEquals(0, lifetimes.getLast(), "the close releases the mapping: " + gateway.describeRequests());
        }
    }
}
