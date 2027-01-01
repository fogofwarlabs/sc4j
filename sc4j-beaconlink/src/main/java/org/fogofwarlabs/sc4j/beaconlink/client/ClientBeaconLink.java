package org.fogofwarlabs.sc4j.beaconlink.client;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.beaconlink.api.*;
import org.fogofwarlabs.sc4j.beaconlink.peer.account.Account;
import org.fogofwarlabs.sc4j.beaconlink.peer.bootstrap.KnownNodes;
import org.fogofwarlabs.sc4j.beaconlink.peer.bootstrap.LearnedPeer;
import org.fogofwarlabs.sc4j.beaconlink.peer.configuration.PeerConfiguration;
import org.fogofwarlabs.sc4j.beaconlink.protocol.ProtocolClock;
import org.fogofwarlabs.sc4j.beaconlink.protocol.file.ConfiguredNode;
import org.fogofwarlabs.sc4j.beaconlink.protocol.identity.IdentityKeyPair;
import org.fogofwarlabs.sc4j.beaconlink.protocol.identity.PlayerStamp;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.fogofwarlabs.sc4j.net.nat.firewall.InboundFirewall;
import org.fogofwarlabs.sc4j.net.nat.mapping.PortMappingConfiguration;
import org.fogofwarlabs.sc4j.net.udp.EndpointSettings;
import org.fogofwarlabs.sc4j.net.udp.UdpDatagramEndpoint;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Closeable;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;

/**
 * Opens the Beacon.Link sessions of one run from its setup ({@link ClientSetup}). The runtime creates it with the run's participant identity
 * and what the run's command line names (the account, or none for a guest account; the configured nodes; the shared peers file) and gives it to the mod.
 * Creating it reads and opens nothing; each {@link #open} reads the account's key and opens one UDP socket. A session whose every node is on
 * the loopback address binds its socket to the loopback address. {@link #close()} closes the sessions the mod left open.
 * <p>
 * A session runs the runtime's embedded peer on its socket ({@link BeaconLinkClient#attachPeer}): a leaf with a key made for the run in
 * memory. While one open session runs it, a further session opens without a peer; one peer key is never at two addresses. The launcher's
 * sessions run no embedded peer ({@link #createWithoutPeer}): its node already takes part in the network for this machine.
 * <p>
 * Every session is a connection of its own of the account: it registers with a random connection number, the nodes hold it beside the
 * account's other connections, and its participant ({@link BeaconLinkSession#getParticipant()}) differs from theirs.
 */
public final class ClientBeaconLink implements BeaconLink, Closeable {
    private static final @NotNull InetAddress LOOPBACK = InetAddress.ofLiteral("127.0.0.1");

    /**
     * Creates a {@link ClientBeaconLink} instance with the default timings, a leaf embedded peer with the default limits, the system clock and
     * a socket on any local address and port. With port mapping, each session's socket is mapped on the router with the default mapping
     * settings ({@link PortMappingConfiguration#createDefault()}). Each session checks the operating system's firewall for the process's
     * executable ({@link InboundFirewall#createDefault}).
     *
     * @param setup       the run's account, configured nodes and shared peers file
     * @param identity    the run's participant identity
     * @param portMapping whether the sessions' sockets are mapped on the router
     * @param work        the work scope of the sessions' port mappings and firewall checks
     * @return the created {@link ClientBeaconLink} instance
     */
    public static @NotNull ClientBeaconLink create(@NotNull ClientSetup setup, @NotNull ParticipantIdentity identity, boolean portMapping,
                                                   @NotNull WorkScope work) {
        PortMappingConfiguration mapping = portMapping ? PortMappingConfiguration.createDefault() : null;
        ClientConfiguration configuration = new ClientConfiguration.Builder().setPortMapping(mapping)
                                                                             .setFirewall(InboundFirewall.createDefault(work.getBlocking()))
                                                                             .build();

        return new ClientBeaconLink(setup, identity, configuration, new InetSocketAddress(0), ProtocolClock.SYSTEM, work);
    }

    /**
     * Creates a {@link ClientBeaconLink} instance whose sessions run no embedded peer, with the default timings, the system clock and a
     * socket on any local address and port: the launcher's, whose node already takes part in the network for this machine. Each session
     * checks the operating system's firewall for the process's executable ({@link InboundFirewall#createDefault}).
     *
     * @param setup    the account, configured nodes and shared peers file
     * @param identity the participant identity the sessions show
     * @param work     the work scope of the sessions' port mappings and firewall checks
     * @return the created {@link ClientBeaconLink} instance
     */
    public static @NotNull ClientBeaconLink createWithoutPeer(@NotNull ClientSetup setup, @NotNull ParticipantIdentity identity,
                                                              @NotNull WorkScope work) {
        ClientConfiguration configuration = new ClientConfiguration.Builder().setFirewall(InboundFirewall.createDefault(work.getBlocking())).build();

        return new ClientBeaconLink(setup, identity, configuration, null, new InetSocketAddress(0), ProtocolClock.SYSTEM, work);
    }


    private final @NotNull ClientSetup setup;
    private final @NotNull ParticipantIdentity identity;

    private final @NotNull ClientConfiguration configuration;
    private final @Nullable PeerConfiguration peerConfiguration;

    private final @NotNull InetSocketAddress bindAddress;
    private final @NotNull ProtocolClock clock;
    private final @NotNull WorkScope work;

    private final @NotNull List<@NotNull BeaconLinkClient> sessions;
    private @Nullable IdentityKeyPair peerKeyPair;

    /**
     * Creates a {@link ClientBeaconLink} instance whose embedded peers are leaves with the default limits and timings.
     *
     * @param setup         the run's account, configured nodes and shared peers file
     * @param identity      the run's participant identity
     * @param configuration the timings of the sessions
     * @param bindAddress   the local address of each session's socket
     * @param clock         the protocol clock
     * @param work          the work scope of the sessions' port mappings and firewall checks
     */
    public ClientBeaconLink(@NotNull ClientSetup setup, @NotNull ParticipantIdentity identity,
                            @NotNull ClientConfiguration configuration,
                            @NotNull InetSocketAddress bindAddress, @NotNull ProtocolClock clock, @NotNull WorkScope work) {
        this(setup, identity, configuration, new PeerConfiguration.Builder().setLeafOnly(true).build(), bindAddress, clock, work);
    }

    /**
     * Creates a {@link ClientBeaconLink} instance.
     *
     * @param setup             the run's account, configured nodes and shared peers file
     * @param identity          the run's participant identity
     * @param configuration     the timings of the sessions
     * @param peerConfiguration the limits and timings of the embedded peer, or {@code null} for sessions without an embedded peer
     * @param bindAddress       the local address of each session's socket
     * @param clock             the protocol clock
     * @param work              the work scope of the sessions' port mappings and firewall checks
     */
    public ClientBeaconLink(@NotNull ClientSetup setup, @NotNull ParticipantIdentity identity,
                            @NotNull ClientConfiguration configuration, @Nullable PeerConfiguration peerConfiguration,
                            @NotNull InetSocketAddress bindAddress, @NotNull ProtocolClock clock, @NotNull WorkScope work) {
        this.setup    = setup;
        this.identity = identity;

        this.configuration     = configuration;
        this.peerConfiguration = peerConfiguration;

        this.bindAddress = bindAddress;
        this.clock       = clock;
        this.work        = work;

        this.sessions    = new ArrayList<>();
        this.peerKeyPair = null;
    }

    /**
     * @return the run's account, whose name the mod shows as the player's name and the sessions show, or {@code null} for a run without an account
     */
    @Override
    public @Nullable LinkAccount findAccount() {
        Account account = this.setup.findAccount();

        return account == null ? null : new LinkAccount(account.getId(), account.getName(), LinkPlayer.of(account.getKey().getBytes()));
    }

    /**
     * Opens a session: reads the account's player key and stamp (a guest account's are made at the first session), opens one UDP socket, runs the
     * runtime's embedded peer on it (none without a peer configuration), maps its port on the router when the configuration names a port
     * mapping and the socket is not on the loopback address, and starts registering at the run's configured nodes and the best learned peers of the
     * shared peers file with a connection number of its own; it records what it learns into that file (a damaged peers file is read as empty
     * with a warning). The session shows the account's name, or {@value BeaconLink#GUEST_NAME} for a guest account. The session belongs to the
     * caller, who polls and closes it; the sessions still open are closed with this object.
     *
     * @return the opened session
     * @throws IOException              if the key cannot be read or the socket cannot be opened
     * @throws IllegalArgumentException if the participant identity does not fit a room fingerprint
     */
    @Override
    public @NotNull BeaconLinkClient open() throws IOException {
        SecureRandom random = new SecureRandom();
        KnownNodes knownNodes = this.setup.openKnownNodes();
        IdentityKeyPair keyPair = this.setup.readKey(random);
        PlayerStamp stamp = this.setup.readStamp(keyPair, this.configuration.getStampDifficulty());
        NetworkAddress address = NetworkAddress.of(this.findBindAddress(knownNodes));
        UdpDatagramEndpoint endpoint = UdpDatagramEndpoint.open(new EndpointSettings.Builder(address).build());
        BeaconLinkClient session;

        try {
            session = new BeaconLinkClient(this.configuration, this.clock, random,
                                           keyPair, stamp, random.nextLong(),
                                           this.identity,
                                           knownNodes, this.setup,
                                           endpoint, this.work);
        } catch (RuntimeException exception) {
            IgnoreException.execute(
                    endpoint::close
            );

            throw exception;
        }

        this.sessions.removeIf(BeaconLinkClient::isClosed);

        PeerConfiguration peer = this.peerConfiguration;

        if (peer != null && this.sessions.stream().allMatch(open -> open.findPeer() == null)) {
            IdentityKeyPair peerKey = this.peerKeyPair;

            if (peerKey == null) {
                peerKey          = IdentityKeyPair.generate(random);
                this.peerKeyPair = peerKey;
            }

            session.attachPeer(peer, peerKey);
        }

        this.sessions.add(session);

        return session;
    }

    /**
     * Chooses the local address of a session's socket: the loopback address when every configured node and every learned peer is on it, otherwise the
     * configured address.
     *
     * @param knownNodes the configured nodes and learned peers of the session
     * @return the local address of the socket
     */
    private @NotNull InetSocketAddress findBindAddress(@NotNull KnownNodes knownNodes) {
        List<ConfiguredNode> configuredNodes = knownNodes.getConfiguredNodes();
        boolean loopback = !configuredNodes.isEmpty();

        for (ConfiguredNode node : configuredNodes) {
            InetSocketAddress address = node.resolve();

            loopback &= address != null && address.getAddress().isLoopbackAddress();
        }

        for (LearnedPeer peer : knownNodes.getPeers()) {
            loopback &= peer.getAddress().getAddress().isLoopbackAddress();
        }

        return loopback ? new InetSocketAddress(LOOPBACK, this.bindAddress.getPort()) : this.bindAddress;
    }

    /**
     * Closes the sessions the mod left open, in the order they were opened; the use of the account belongs to the caller.
     */
    @OpenToMods("Ends only the sessions of this run.")
    @Override
    public void close() {
        for (BeaconLinkClient session : this.sessions) {
            session.close();
        }

        this.sessions.clear();
    }
}
