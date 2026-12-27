package org.fogofwarlabs.sc4j.beaconlink.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.beaconlink.api.*;
import org.fogofwarlabs.sc4j.beaconlink.channel.ChannelSignal;
import org.fogofwarlabs.sc4j.beaconlink.peer.PeerSocket;
import org.fogofwarlabs.sc4j.beaconlink.peer.bootstrap.KnownNodes;
import org.fogofwarlabs.sc4j.beaconlink.peer.configuration.PeerConfiguration;
import org.fogofwarlabs.sc4j.beaconlink.protocol.file.ConfiguredNode;
import org.fogofwarlabs.sc4j.beaconlink.protocol.identity.IdentityKeyPair;
import org.fogofwarlabs.sc4j.beaconlink.protocol.identity.PlayerStamp;
import org.fogofwarlabs.sc4j.beaconlink.protocol.message.MessageEncoder;
import org.fogofwarlabs.sc4j.beaconlink.protocol.message.ResultMessage;
import org.fogofwarlabs.sc4j.beaconlink.protocol.message.ResultStatus;
import org.fogofwarlabs.sc4j.beaconlink.test.client.ClientScenario;
import org.fogofwarlabs.sc4j.beaconlink.test.nat.LoopbackNat;
import org.fogofwarlabs.sc4j.beaconlink.test.nat.NatEndpoint;
import org.fogofwarlabs.sc4j.beaconlink.test.nat.NatType;
import org.fogofwarlabs.sc4j.net.discovery.FoundRoom;
import org.fogofwarlabs.sc4j.net.discovery.RoomDescription;
import org.fogofwarlabs.sc4j.net.nat.firewall.FirewallState;
import org.fogofwarlabs.sc4j.net.nat.firewall.InboundFirewall;
import org.fogofwarlabs.sc4j.net.nat.mapping.MappingProtocol;
import org.fogofwarlabs.sc4j.net.nat.test.GatewayScenario;
import org.fogofwarlabs.sc4j.net.udp.DatagramEndpoint;
import org.fogofwarlabs.sc4j.net.udp.UdpDatagramEndpoint;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.StandardProtocolFamily;
import java.nio.ByteBuffer;
import java.nio.channels.DatagramChannel;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Tests the Beacon.Link client against real nodes on 127.0.0.1, directly and behind every emulated NAT type: registration with the observed
 * address and its refresh, the connections of one account up to the node's limit, room publication, update and withdrawal, searches by mod
 * identity, several nodes with one that dies, two federated nodes, the failure reasons, the rejection of datagrams that answer no waiting
 * request, the port mapping offered once a node observed its address, and the firewall check of the process's executable.
 */
final class BeaconLinkClientTest {
    private static final @NotNull ParticipantIdentity IDENTITY = ClientScenario.createParticipant("1.0.0");
    private static final @NotNull ParticipantIdentity OTHER_IDENTITY = ClientScenario.createParticipant("1.0.1");
    private static final @NotNull RoomDescription SETTINGS = new RoomDescription("Evening game", "Rowan#1a2b3c", "Crossing", 1, 4, false, false,
                                                                                 new byte[0]);

    private static final long REGISTRATION_REFRESH_MILLIS = 61_000L;
    private static final long NODE_DEATH_MILLIS = 70_000L;
    private static final long TIMEOUT_MILLIS = 10_000L;
    private static final long FEDERATION_MILLIS = 60_000L;
    private static final long GOSSIP_MILLIS = 1_000L;
    /**
     * Longer than the time after which a client tries a node that refused it again.
     */
    private static final long REFUSED_RETRY_MILLIS = 40_000L;

    /**
     * The signals of the flood: a quarter more than the client remembers nonces of node replies in a replay window.
     */
    private static final int FLOOD_SIGNALS = NodeRequests.REPLY_REPLAY_CAPACITY * 5 / 4;
    /**
     * The flood signals the host must drop: a thirty-second more than it remembers nonces of node replies.
     */
    private static final int FLOODED_MINIMUM = NodeRequests.REPLY_REPLAY_CAPACITY * 33 / 32;
    private static final int FLOOD_BATCH = 25;
    private static final int FLOOD_LIMIT = 65_536;
    private static final byte @NotNull [] FLOOD_PAYLOAD = {1, 2, 3};

    private static final @NotNull InetAddress MAPPED_ADDRESS = InetAddress.ofLiteral("203.0.113.7");
    private static final int MAPPING_LEASE_SECONDS = 3_600;
    /**
     * The public port a node observes in the mapping tests: another port than the mapped one, as behind a NAT.
     */
    private static final int OBSERVED_PORT = 40_000;
    /**
     * More nodes than a channel signal carries candidates: behind a symmetric NAT each node observes another address.
     */
    private static final int MANY_NODES = ChannelSignal.MAXIMUM_CANDIDATES + 1;

    /**
     * Answers each check with the next given state, the last one repeated, and records the checked and requested programs.
     */
    private static final class RecordingFirewall implements InboundFirewall {
        private final @NotNull List<@NotNull FirewallState> states;
        private final @NotNull List<@NotNull Path> checked;
        private final @NotNull List<@NotNull List<@NotNull Path>> requests;

        private RecordingFirewall(@NotNull FirewallState @NotNull ... states) {
            this.states   = new ArrayList<>(List.of(states));
            this.checked  = new ArrayList<>();
            this.requests = new ArrayList<>();
        }

        private synchronized @NotNull List<@NotNull Path> getChecked() {
            return List.copyOf(this.checked);
        }

        private synchronized @NotNull List<@NotNull List<@NotNull Path>> getRequests() {
            return List.copyOf(this.requests);
        }

        @Override
        public synchronized @NotNull FirewallState check(@NotNull Path program) {
            this.checked.add(program);

            return this.states.size() > 1 ? this.states.removeFirst() : this.states.getFirst();
        }

        @Override
        public synchronized boolean requestAllow(@NotNull List<@NotNull Path> programs) {
            this.requests.add(programs);

            return true;
        }
    }

    /**
     * Creates a client configuration that maps the session's port at a gateway.
     */
    private static @NotNull ClientConfiguration.Builder createMappedConfiguration(@NotNull GatewayScenario gateway) {
        return new ClientConfiguration.Builder().setPortMapping(gateway.createConfiguration().build());
    }

    private static boolean isRegistered(@NotNull BeaconLinkClient client) {
        return client.getObservedAddress() != null;
    }

    private static @NotNull InetSocketAddress requireObservedAddress(@NotNull BeaconLinkClient client) {
        InetSocketAddress address = client.getObservedAddress();

        Assertions.assertNotNull(address, "the client is registered");

        return address;
    }

    private static @NotNull LinkNodeState getState(@NotNull BeaconLinkClient client, int index) {
        return client.getNodes().get(index).getState();
    }


    private final @NotNull ClientScenario scenario;

    BeaconLinkClientTest() {
        this.scenario = new ClientScenario();
    }

    @AfterEach
    void closeScenario() {
        this.scenario.close();
    }

    private @NotNull List<@NotNull FoundRoom<LinkParticipant>> search(@NotNull BeaconLinkClient client) throws IOException {
        LinkRoomSearch search = client.searchRooms();

        this.scenario.await(search::isComplete, "the search completes");

        Assertions.assertNull(search.getFailure());

        return search.getRooms();
    }

    /**
     * Opens a client with a configuration of its own, at the scenario's stamp difficulty, that the scenario polls; the caller closes it.
     */
    private @NotNull BeaconLinkClient openConfiguredClient(@NotNull ClientConfiguration.Builder builder,
                                                           @NotNull List<@NotNull ConfiguredNode> listed,
                                                           @NotNull DatagramEndpoint endpoint) {
        int difficulty = this.scenario.getConfiguration().getStampDifficulty();
        ClientConfiguration configuration = builder.setStampDifficulty(difficulty).build();
        IdentityKeyPair keyPair = IdentityKeyPair.generate(new SecureRandom());
        PlayerStamp stamp = PlayerStamp.solve(keyPair.getPublicKey(), "mapped player", difficulty);
        BeaconLinkClient client = new BeaconLinkClient(configuration, this.scenario.getClock(), new SplittableRandom(), keyPair, stamp, 1L, IDENTITY,
                                                       KnownNodes.open(listed, null), null, endpoint, this.scenario.getWork());

        this.scenario.addPollAction(() -> {
            if (!client.isClosed()) {
                client.poll();
            }
        });

        return client;
    }

    @Test
    void candidates_start_with_the_mapped_address_and_the_close_releases_it() throws IOException {
        InetSocketAddress observed = new InetSocketAddress(MAPPED_ADDRESS, OBSERVED_PORT);

        try (GatewayScenario gateway = GatewayScenario.open(MAPPED_ADDRESS);
             ObservingNodeScenario node = new ObservingNodeScenario(this.scenario, observed)) {
            UdpDatagramEndpoint endpoint = UdpDatagramEndpoint.open(new InetSocketAddress(ClientScenario.LOOPBACK, 0));
            BeaconLinkClient client = this.openConfiguredClient(createMappedConfiguration(gateway), List.of(node.getListed()), endpoint);
            int port = endpoint.getLocalAddress().getPort();

            this.scenario.await(() -> isRegistered(client) && client.getReachability().getMappedAddress() != null,
                                "the client registers and maps its port");

            Assertions.assertEquals(List.of(new InetSocketAddress(MAPPED_ADDRESS, port), observed, endpoint.getLocalAddress()),
                                    client.getReachability().getCandidates());

            client.close();

            Assertions.assertNull(client.getReachability().getMappedAddress());
            Assertions.assertEquals(List.of(MAPPING_LEASE_SECONDS, 0), gateway.getRequestedLifetimes(MappingProtocol.PCP),
                                    "the close releases the mapping");
        }
    }

    @Test
    void a_mapping_is_not_offered_while_no_node_observed_a_public_address() throws IOException {
        PeerSocket node = this.scenario.openNode(ClientScenario.createNodeConfiguration());

        try (GatewayScenario gateway = GatewayScenario.open(MAPPED_ADDRESS)) {
            UdpDatagramEndpoint endpoint = UdpDatagramEndpoint.open(new InetSocketAddress(ClientScenario.LOOPBACK, 0));
            BeaconLinkClient client = this.openConfiguredClient(createMappedConfiguration(gateway), List.of(ClientScenario.listed(node)), endpoint);

            this.scenario.await(() -> isRegistered(client) && !gateway.getRequestedLifetimes(MappingProtocol.PCP).isEmpty(),
                                "the client registers and the router maps its port");

            Assertions.assertNull(client.getReachability().getMappedAddress(), "the loopback address the node observed chooses no mapping");
            Assertions.assertEquals(List.of(endpoint.getLocalAddress()), client.getReachability().getCandidates());

            client.close();

            Assertions.assertEquals(List.of(MAPPING_LEASE_SECONDS, 0), gateway.getRequestedLifetimes(MappingProtocol.PCP),
                                    "the close releases the mapping");
        }
    }

    @Test
    void mapped_address_stays_first_within_the_candidate_limit() throws IOException {
        List<ConfiguredNode> listed = new ArrayList<>();

        try (GatewayScenario gateway = GatewayScenario.open(MAPPED_ADDRESS);
             ObservingNodeScenario observing = new ObservingNodeScenario(this.scenario, new InetSocketAddress(MAPPED_ADDRESS, OBSERVED_PORT))) {
            listed.add(observing.getListed());

            for (int index = 0; index < MANY_NODES; index++) {
                listed.add(ClientScenario.listed(this.scenario.openNode(ClientScenario.createNodeConfiguration())));
            }

            NatEndpoint endpoint = this.scenario.openNat(NatType.SYMMETRIC).openEndpoint();
            BeaconLinkClient client = this.openConfiguredClient(createMappedConfiguration(gateway), listed, endpoint);
            int port = endpoint.getLocalAddress().getPort();

            try {
                this.scenario.await(() -> client.getReachability().getMappedAddress() != null &&
                                          client.getNodes().stream().allMatch(linked -> linked.getState() == LinkNodeState.REGISTERED),
                                    "the client registers at every node and maps its port");

                List<InetSocketAddress> candidates = client.getReachability().getCandidates();

                Assertions.assertEquals(ChannelSignal.MAXIMUM_CANDIDATES, candidates.size());
                Assertions.assertEquals(new InetSocketAddress(MAPPED_ADDRESS, port), candidates.getFirst());
            } finally {
                client.close();
            }
        }
    }

    @Test
    void session_checks_the_firewall_for_its_executable_requests_the_allow_and_tells_the_listeners() throws IOException {
        Path program = InboundFirewall.findCurrentProgram();
        RecordingFirewall firewall = new RecordingFirewall(FirewallState.BLOCKED, FirewallState.ALLOWED);
        UdpDatagramEndpoint endpoint = UdpDatagramEndpoint.open(new InetSocketAddress(ClientScenario.LOOPBACK, 0));
        BeaconLinkClient client = this.openConfiguredClient(new ClientConfiguration.Builder().setFirewall(firewall), List.of(), endpoint);
        List<FirewallState> heard = new ArrayList<>();

        Assertions.assertNotNull(program);

        client.addListener(new LinkSessionListener() {
            @Override
            public void onFirewallStateChanged(@NotNull FirewallState previous, @NotNull FirewallState current) {
                heard.add(current);
            }
        });
        this.scenario.await(() -> heard.contains(FirewallState.BLOCKED), "the listener hears the end of the firewall check");
        client.requestFirewallAllow();
        this.scenario.await(() -> heard.contains(FirewallState.ALLOWED), "the listener hears the end of the allow request");
        client.requestFirewallAllow();

        Assertions.assertEquals(FirewallState.ALLOWED, client.getFirewallState());
        Assertions.assertEquals(FirewallState.ALLOWED, heard.getLast());
        Assertions.assertEquals(List.of(program, program), firewall.getChecked());
        Assertions.assertEquals(List.of(List.of(program)), firewall.getRequests(), "an allowed executable is not requested again");
        Assertions.assertEquals(FirewallState.NOT_NEEDED, this.scenario.openClient(IDENTITY, List.of()).getFirewallState(),
                                "a session without a firewall checks nothing");

        client.close();
    }

    @Test
    void session_registers_and_learns_the_observed_address() throws IOException {
        PeerSocket node = this.scenario.openNode(ClientScenario.createNodeConfiguration());
        UdpDatagramEndpoint endpoint = UdpDatagramEndpoint.open(new InetSocketAddress(ClientScenario.LOOPBACK, 0));
        BeaconLinkClient client = this.scenario.openClient(IDENTITY, List.of(ClientScenario.listed(node)), endpoint);

        this.scenario.await(() -> isRegistered(client), "the client registers");

        LinkNode linked = client.getNodes().getFirst();

        Assertions.assertEquals(LinkNodeState.REGISTERED, linked.getState());
        Assertions.assertEquals("127.0.0.1:" + node.getLocalAddress().getPort(), linked.getAddress());
        Assertions.assertEquals(endpoint.getLocalAddress(), client.getObservedAddress());
        Assertions.assertNull(client.getFailure());
        Assertions.assertArrayEquals(client.getKey().getBytes(), client.getParticipant().getPlayer().getKey());
    }

    @Test
    void connection_beyond_the_limit_of_an_account_is_refused_while_the_others_stay_registered() throws IOException {
        PeerConfiguration relaxed = ClientScenario.createNodeBuilder().setKeyBurst(FLOOD_LIMIT).setKeyRate(FLOOD_LIMIT).build();
        PeerSocket node = this.scenario.openNode(relaxed);
        List<ConfiguredNode> listed = List.of(ClientScenario.listed(node));
        BeaconLinkClient first = this.scenario.openClient(IDENTITY, listed);
        List<BeaconLinkClient> connections = new ArrayList<>(List.of(first));

        while (connections.size() < relaxed.getMaximumConnectionsPerKey()) {
            connections.add(this.scenario.openConnection(first, IDENTITY, listed));
        }

        this.scenario.await(() -> connections.stream().allMatch(BeaconLinkClientTest::isRegistered), "every connection of the account registers");

        BeaconLinkClient beyond = this.scenario.openConnection(first, IDENTITY, listed);

        this.scenario.await(() -> beyond.getFailure() == LinkFailure.TOO_MANY_CONNECTIONS, "the connection beyond the limit is refused");

        Assertions.assertEquals(LinkNodeState.TOO_MANY_CONNECTIONS, getState(beyond, 0));
        Assertions.assertTrue(connections.stream().allMatch(BeaconLinkClientTest::isRegistered), "the other connections stay registered");

        connections.getFirst().close();
        this.scenario.advanceUntil(() -> isRegistered(beyond), REFUSED_RETRY_MILLIS, "the refused connection registers after another one ended");
    }

    @Test
    void hosted_room_is_found_by_the_same_mod_identity_only() throws IOException {
        PeerSocket node = this.scenario.openNode(ClientScenario.createNodeConfiguration());
        List<ConfiguredNode> listed = List.of(ClientScenario.listed(node));
        BeaconLinkClient host = this.scenario.openClient(IDENTITY, listed);
        BeaconLinkClient player = this.scenario.openClient(IDENTITY, listed);
        BeaconLinkClient stranger = this.scenario.openClient(OTHER_IDENTITY, listed);
        HostedRoom room = host.publishRoom(SETTINGS);

        Assertions.assertEquals(HostedRoomState.PUBLISHING, room.getState());

        this.scenario.await(() -> room.getState() == HostedRoomState.PUBLISHED && isRegistered(player) && isRegistered(stranger),
                            "the room is published");

        List<FoundRoom<LinkParticipant>> found = this.search(player);

        Assertions.assertEquals(1, found.size());
        Assertions.assertEquals(host.getParticipant(), found.getFirst().getHost());
        Assertions.assertEquals(SETTINGS.toString(), found.getFirst().getDescription().toString());
        Assertions.assertEquals("Rowan#1a2b3c", found.getFirst().getDescription().getHostName(), "the advertisement carries the host name");
        Assertions.assertEquals(List.of(), this.search(stranger));

        room.update(new RoomDescription(SETTINGS.getRoomName(), SETTINGS.getMapName(), 2, SETTINGS.getCapacity()));
        this.scenario.await(() -> this.countPlayers(player) == 2, "the update is listed");

        room.withdraw();

        Assertions.assertEquals(HostedRoomState.WITHDRAWN, room.getState());

        this.scenario.await(() -> this.countRooms(player) == 0, "the withdrawal is listed");
    }

    @ParameterizedTest
    @EnumSource(NatType.class)
    void session_behind_a_nat_registers_at_the_public_address_and_publishes(@NotNull NatType type) throws IOException {
        PeerSocket node = this.scenario.openNode(ClientScenario.createNodeConfiguration());
        List<ConfiguredNode> listed = List.of(ClientScenario.listed(node));
        LoopbackNat nat = this.scenario.openNat(type);
        NatEndpoint endpoint = nat.openEndpoint();
        BeaconLinkClient host = this.scenario.openClient(IDENTITY, listed, endpoint);
        BeaconLinkClient player = this.scenario.openClient(IDENTITY, listed);
        HostedRoom room = host.publishRoom(SETTINGS);

        this.scenario.await(() -> room.getState() == HostedRoomState.PUBLISHED && isRegistered(player), "the room behind the NAT is published");

        Assertions.assertEquals(nat.getPublicAddresses(), List.of(requireObservedAddress(host)));
        Assertions.assertNotEquals(endpoint.getLocalAddress(), host.getObservedAddress());
        Assertions.assertEquals(1, this.search(player).size());

        this.scenario.advance(REGISTRATION_REFRESH_MILLIS);

        Assertions.assertEquals(LinkNodeState.REGISTERED, getState(host, 0));
        Assertions.assertEquals(HostedRoomState.PUBLISHED, room.getState());
        Assertions.assertEquals(1, this.search(player).size());
    }

    @Test
    void session_registers_again_when_its_nat_mapping_changes() throws IOException {
        PeerSocket node = this.scenario.openNode(ClientScenario.createNodeConfiguration());
        LoopbackNat nat = this.scenario.openNat(NatType.PORT_RESTRICTED);
        BeaconLinkClient client = this.scenario.openClient(IDENTITY, List.of(ClientScenario.listed(node)), nat.openEndpoint());

        this.scenario.await(() -> isRegistered(client), "the client registers");

        InetSocketAddress first = requireObservedAddress(client);

        this.scenario.advanceUntil(() -> isRegistered(client) && !first.equals(client.getObservedAddress()), REGISTRATION_REFRESH_MILLIS,
                                   "the client registers at its new public address");

        Assertions.assertEquals(nat.getPublicAddresses(), List.of(requireObservedAddress(client)));
    }

    @Test
    void session_keeps_its_room_when_one_of_two_nodes_dies() throws IOException {
        PeerSocket dying = this.scenario.openNode(ClientScenario.createNodeConfiguration());
        PeerSocket staying = this.scenario.openNode(ClientScenario.createNodeConfiguration());
        BeaconLinkClient host = this.scenario.openClient(IDENTITY, List.of(ClientScenario.listed(dying), ClientScenario.listed(staying)));
        BeaconLinkClient player = this.scenario.openClient(IDENTITY, List.of(ClientScenario.listed(staying)));
        HostedRoom room = host.publishRoom(SETTINGS);

        this.scenario.await(() -> getState(host, 0) == LinkNodeState.REGISTERED && getState(host, 1) == LinkNodeState.REGISTERED &&
                                  isRegistered(player) && this.countRooms(player) == 1, "the room is published at both nodes");

        this.scenario.closeNode(dying);
        this.scenario.advanceUntil(() -> getState(host, 0) == LinkNodeState.NOT_ANSWERING, NODE_DEATH_MILLIS, "the dead node is noticed");

        Assertions.assertEquals(LinkNodeState.REGISTERED, getState(host, 1));
        Assertions.assertNull(host.getFailure());
        Assertions.assertEquals(HostedRoomState.PUBLISHED, room.getState());
        Assertions.assertEquals(1, this.search(player).size());
    }

    @Test
    void clients_of_two_federated_nodes_see_each_others_rooms() throws IOException {
        PeerConfiguration configuration = ClientScenario.createNodeBuilder().setGossipIntervalMillis(GOSSIP_MILLIS).build();
        PeerSocket first = this.scenario.openNode(configuration);
        PeerSocket second = this.scenario.openNode(configuration);

        second.getPeer().addSeed(first.getLocalAddress());

        BeaconLinkClient host = this.scenario.openClient(IDENTITY, List.of(ClientScenario.listed(first)));
        BeaconLinkClient player = this.scenario.openClient(IDENTITY, List.of(ClientScenario.listed(second)));
        HostedRoom room = host.publishRoom(SETTINGS);

        this.scenario.await(() -> room.getState() == HostedRoomState.PUBLISHED && isRegistered(player), "the room is published at the first node");
        this.scenario.advanceUntil(() -> this.countRooms(player) == 1, FEDERATION_MILLIS, "the room reaches the second node");

        Assertions.assertEquals(host.getParticipant(), this.search(player).getFirst().getHost());
    }

    @Test
    void session_reports_why_no_node_registered_it() throws IOException {
        BeaconLinkClient unlisted = this.scenario.openClient(IDENTITY, List.of());

        Assertions.assertEquals(LinkFailure.NO_NODES_CONFIGURED, unlisted.getFailure());
        Assertions.assertEquals(HostedRoomState.FAILED, unlisted.publishRoom(SETTINGS).getState());

        int closedPort;

        try (DatagramChannel channel = DatagramChannel.open(StandardProtocolFamily.INET)) {
            channel.bind(new InetSocketAddress(ClientScenario.LOOPBACK, 0));

            closedPort = ((InetSocketAddress) channel.getLocalAddress()).getPort();
        }

        BeaconLinkClient silent = this.scenario.openClient(IDENTITY, List.of(ConfiguredNode.parse("127.0.0.1:" + closedPort, null)));
        LinkRoomSearch search = silent.searchRooms();

        Assertions.assertNull(silent.getFailure());

        this.scenario.advanceUntil(() -> silent.getFailure() != null, TIMEOUT_MILLIS, "the silent node times out");

        Assertions.assertEquals(LinkFailure.NO_NODE_ANSWERED, silent.getFailure());
        Assertions.assertEquals(LinkNodeState.NOT_ANSWERING, getState(silent, 0));
        Assertions.assertTrue(search.isComplete());
        Assertions.assertEquals(LinkFailure.NO_NODE_ANSWERED, search.getFailure());

        PeerSocket full = this.scenario.openNode(ClientScenario.createNodeBuilder().setMaximumRegistrations(1).build());
        PeerSocket impostor = this.scenario.openNode(ClientScenario.createNodeConfiguration());
        BeaconLinkClient first = this.scenario.openClient(IDENTITY, List.of(ClientScenario.listed(full)));

        this.scenario.await(() -> isRegistered(first), "the first client takes the only registration");

        ConfiguredNode pinned = ConfiguredNode.parse("127.0.0.1:" + impostor.getLocalAddress().getPort(),
                                                     IdentityKeyPair.generate(new SecureRandom()).getPublicKey());
        BeaconLinkClient refused = this.scenario.openClient(IDENTITY, List.of(ClientScenario.listed(full), pinned));

        this.scenario.await(() -> refused.getFailure() != null, "both nodes refuse the second client");

        Assertions.assertEquals(LinkFailure.ALL_NODES_REFUSED, refused.getFailure());
        Assertions.assertEquals(LinkNodeState.REFUSED, getState(refused, 0));
        Assertions.assertEquals(LinkNodeState.WRONG_KEY, getState(refused, 1));
    }

    @Test
    void datagrams_that_answer_no_waiting_request_are_dropped() throws IOException {
        PeerSocket node = this.scenario.openNode(ClientScenario.createNodeConfiguration());
        BeaconLinkClient client = this.scenario.openClient(IDENTITY, List.of(ClientScenario.listed(node)));

        this.scenario.await(() -> isRegistered(client), "the client registers");

        InetSocketAddress target = client.getObservedAddress();
        MessageEncoder forger = new MessageEncoder(IdentityKeyPair.generate(new SecureRandom()), this.scenario.getClock(),
                                                   new SplittableRandom(ClientScenario.RANDOM_SEED));
        int dropped = client.getDroppedCount();

        try (DatagramChannel channel = DatagramChannel.open(StandardProtocolFamily.INET)) {
            channel.bind(new InetSocketAddress(ClientScenario.LOOPBACK, 0));
            channel.send(ByteBuffer.wrap(new byte[]{'B', 'L', 'N', 'K', 1, 2, 3}), target);
            channel.send(ByteBuffer.wrap(forger.encodeReply(new ResultMessage(ResultStatus.ACCEPTED, 0L), 1L)), target);
        }

        this.scenario.await(() -> client.getDroppedCount() == dropped + 2, "both datagrams are dropped");

        Assertions.assertEquals(LinkNodeState.REGISTERED, getState(client, 0));
    }

    @Test
    void signals_of_another_participant_do_not_stop_the_node_replies() throws IOException {
        PeerConfiguration relaxed = ClientScenario.createNodeBuilder().setKeyBurst(FLOOD_LIMIT).setKeyRate(FLOOD_LIMIT)
                                                  .setAddressBurst(FLOOD_LIMIT).setAddressRate(FLOOD_LIMIT)
                                                  .setReplaySourceCapacity(FLOOD_LIMIT)
                                                  .build();
        PeerSocket node = this.scenario.openNode(relaxed);
        BeaconLinkClient host = this.scenario.openClient(IDENTITY, List.of(ClientScenario.listed(node)));

        this.scenario.await(() -> isRegistered(host), "the host registers");

        int dropped = host.getDroppedCount();

        try (RawClientScenario stranger = new RawClientScenario(this.scenario)) {
            stranger.register(node, BeaconLinkClient.createFingerprint(IDENTITY));

            // Validly signed signals for no channel of the host: the host drops them without spending what it remembers of node replies.
            for (int count = 0; count < FLOOD_SIGNALS; count++) {
                stranger.sendSignal(node, host.getParticipant(), FLOOD_PAYLOAD);

                if (count % FLOOD_BATCH == 0) {
                    this.scenario.pollAll();
                    this.scenario.pollAll();
                    stranger.drain();
                }
            }

            this.scenario.await(() -> host.getDroppedCount() >= dropped + FLOODED_MINIMUM, "the host drops the flood");
        }

        HostedRoom room = host.publishRoom(SETTINGS);

        this.scenario.await(() -> room.getState() == HostedRoomState.PUBLISHED, "the node's reply to the publication is taken");
    }

    private int countRooms(@NotNull BeaconLinkClient client) {
        return this.searchQuietly(client).size();
    }

    private int countPlayers(@NotNull BeaconLinkClient client) {
        List<FoundRoom<LinkParticipant>> rooms = this.searchQuietly(client);

        return rooms.isEmpty() ? 0 : rooms.getFirst().getDescription().getMemberCount();
    }

    /**
     * Runs a search inside a wait condition, polled by its own loop; an {@link IOException} is rethrown unchecked.
     */
    private @NotNull List<@NotNull FoundRoom<LinkParticipant>> searchQuietly(@NotNull BeaconLinkClient client) {
        try {
            return this.search(client);
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
    }
}
