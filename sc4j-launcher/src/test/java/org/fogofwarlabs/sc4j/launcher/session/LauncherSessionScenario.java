package org.fogofwarlabs.sc4j.launcher.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.base.work.WorkService;
import org.fogofwarlabs.sc4j.base.work.WorkSettings;
import org.fogofwarlabs.sc4j.beaconlink.api.ParticipantIdentity;
import org.fogofwarlabs.sc4j.beaconlink.client.BeaconLinkClient;
import org.fogofwarlabs.sc4j.beaconlink.client.ClientBeaconLink;
import org.fogofwarlabs.sc4j.beaconlink.client.ClientConfiguration;
import org.fogofwarlabs.sc4j.beaconlink.client.ClientSetup;
import org.fogofwarlabs.sc4j.beaconlink.peer.account.Account;
import org.fogofwarlabs.sc4j.beaconlink.peer.account.AccountStore;
import org.fogofwarlabs.sc4j.beaconlink.peer.bootstrap.PeerStore;
import org.fogofwarlabs.sc4j.beaconlink.protocol.ProtocolClock;
import org.fogofwarlabs.sc4j.beaconlink.protocol.file.ConfiguredNode;
import org.fogofwarlabs.sc4j.beaconlink.protocol.file.NodeListFile;
import org.fogofwarlabs.sc4j.beaconlink.protocol.identity.IdentityKeyPair;
import org.fogofwarlabs.sc4j.beaconlink.protocol.identity.PlayerStamp;
import org.fogofwarlabs.sc4j.beaconlink.protocol.message.NodeEndpoint;
import org.fogofwarlabs.sc4j.beaconlink.test.client.ClientScenario;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.launcher.node.LauncherNode;
import org.fogofwarlabs.sc4j.launcher.node.NodeRole;
import org.fogofwarlabs.sc4j.launcher.node.NodeSettings;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.StandardProtocolFamily;
import java.nio.channels.DatagramChannel;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * Runs a Beacon.Link node on 127.0.0.1 with the system clock, and creates the accounts, launcher sessions and games that use it.
 * <p>
 * Each account lives in the Beacon.Link folder of its own install. A launcher session runs without an embedded peer and publishes its views
 * through the given publisher. A game is a connection of its own that the test thread polls while it waits.
 */
public final class LauncherSessionScenario implements AutoCloseable {
    private static final @NotNull InetAddress LOOPBACK = InetAddress.ofLiteral("127.0.0.1");
    private static final long WAIT_MILLIS = 60_000L;
    private static final long CHECK_MILLIS = 10L;
    private static final @NotNull String LAUNCHER_VERSION = "1.0.0";
    private static final @NotNull String SESSION_SCOPE_NAME = "launcher-session";

    /**
     * Waits until a condition holds.
     *
     * @param condition   the condition
     * @param description what is awaited, for the failure message
     * @throws IOException          if a game's socket fails
     * @throws InterruptedException if the wait is interrupted
     */
    public static void await(@NotNull BooleanSupplier condition, @NotNull String description) throws IOException, InterruptedException {
        await(List.of(), condition, description);
    }

    /**
     * Waits until a condition holds, polling the games of the test thread meanwhile.
     *
     * @param games       the games to poll
     * @param condition   the condition
     * @param description what is awaited, for the failure message
     * @throws IOException          if a game's socket fails
     * @throws InterruptedException if the wait is interrupted
     */
    public static void await(@NotNull List<@NotNull BeaconLinkClient> games, @NotNull BooleanSupplier condition, @NotNull String description) throws IOException, InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(WAIT_MILLIS);

        while (!condition.getAsBoolean()) {
            if (System.nanoTime() >= deadline) {
                throw Exceptions.newAssertionError("Not reached in {0} ms: {1}", WAIT_MILLIS, description);
            }

            for (BeaconLinkClient game : games) {
                if (!game.isClosed()) {
                    game.poll();
                }
            }

            Thread.sleep(CHECK_MILLIS);
        }
    }

    /**
     * Creates an account in the Beacon.Link folder of an install, with a stamp the scenario's nodes accept.
     *
     * @param directory the install folder
     * @param name      the account name
     * @return the created account
     * @throws IOException if the account cannot be written
     */
    public static @NotNull Account createAccount(@NotNull Path directory, @NotNull String name) throws IOException {
        IdentityKeyPair keyPair = IdentityKeyPair.generate(new SecureRandom());
        int difficulty = ClientScenario.STAMP_DIFFICULTY;

        return AccountStore.of(InstallLayout.of(directory).getBeaconLinkFiles().getDirectory())
                           .create(keyPair, PlayerStamp.solve(keyPair.getPublicKey(), name, difficulty), difficulty, 0L);
    }

    private static @NotNull ClientConfiguration createClientConfiguration() {
        return new ClientConfiguration.Builder().setStampDifficulty(ClientScenario.STAMP_DIFFICULTY).build();
    }


    private final @NotNull WorkService work;
    private final @NotNull LauncherNode node;
    private final @NotNull List<@NotNull ConfiguredNode> seeds;

    /**
     * Creates a {@link LauncherSessionScenario} instance with a work service of its own and starts its node in the install of a folder.
     *
     * @param directory the folder of the node's install
     * @throws IOException if the node cannot start
     */
    public LauncherSessionScenario(@NotNull Path directory) throws IOException {
        int port;

        try (DatagramChannel channel = DatagramChannel.open(StandardProtocolFamily.INET)) {
            channel.bind(new InetSocketAddress(LOOPBACK, 0));
            port = ((InetSocketAddress) channel.getLocalAddress()).getPort();
        }

        WorkService service = WorkService.create(WorkSettings.createDefault());
        LauncherNode started;

        try {
            started = LauncherNode.start(InstallLayout.of(directory), new NodeSettings(NodeRole.AUTOMATIC, port), LOOPBACK,
                                         ClientScenario.createNodeBuilder(), ProtocolClock.SYSTEM, null, service.getRoot());

            Assertions.assertNotNull(started, "the node's install has no other launcher");
        } catch (IOException | RuntimeException | AssertionError exception) {
            IgnoreException.execute(
                    service::close
            );

            throw exception;
        }

        this.work  = service;
        this.node  = started;
        this.seeds = List.of(ConfiguredNode.of(new NodeEndpoint(started.getKey(), started.getLocalAddress())));
    }

    /**
     * Writes the scenario's node as the user's node list of an install.
     *
     * @param install the install
     * @throws IOException if the node list cannot be written
     */
    public void writeNodeList(@NotNull InstallLayout install) throws IOException {
        new NodeListFile(install.getBeaconLinkFiles().getNodesFile()).write(this.seeds);
    }

    /**
     * Starts a launcher session of an account on the scenario's node and the peers file of the account's install, in a work scope of its own.
     *
     * @param account   the account
     * @param publisher runs the session's publication of its views
     * @return the started session
     */
    public @NotNull LauncherSession startSession(@NotNull Account account, @NotNull Executor publisher) {
        WorkScope sessionWork = this.work.getRoot().openChild(SESSION_SCOPE_NAME);

        return LauncherSession.start(account, this.createSessionLink(account, sessionWork), RuntimeFirewall.UNCHECKED, publisher, ProtocolClock.SYSTEM,
                                     sessionWork);
    }

    /**
     * Creates the Beacon.Link of a launcher session of an account on the scenario's node and the peers file of the account's install, whose
     * sessions run no embedded peer.
     *
     * @param account the account
     * @param work    the work scope of the session
     * @return the created {@link ClientBeaconLink} instance
     */
    public @NotNull ClientBeaconLink createSessionLink(@NotNull Account account, @NotNull WorkScope work) {
        return new ClientBeaconLink(this.createSetup(account), LauncherSession.createIdentity(LAUNCHER_VERSION), createClientConfiguration(), null,
                                    new InetSocketAddress(LOOPBACK, 0), ProtocolClock.SYSTEM, work);
    }

    /**
     * Creates a {@link ClientBeaconLink} instance for a game of an account, with connections of its own and a leaf embedded peer.
     *
     * @param account  the account
     * @param identity the game's participant identity
     * @return the created {@link ClientBeaconLink} instance
     */
    public @NotNull ClientBeaconLink createGame(@NotNull Account account, @NotNull ParticipantIdentity identity) {
        return new ClientBeaconLink(this.createSetup(account), identity, createClientConfiguration(),
                                    ClientScenario.createNodeBuilder().setLeafOnly(true).build(), new InetSocketAddress(LOOPBACK, 0),
                                    ProtocolClock.SYSTEM, this.work.getRoot());
    }

    private @NotNull ClientSetup createSetup(@NotNull Account account) {
        // An account's folder lies in the accounts folder of its install's Beacon.Link folder, beside the shared peers file.
        Path beaconLinkDirectory = account.getDirectory().getParent().getParent();

        return ClientSetup.of(account, this.seeds, beaconLinkDirectory.resolve(PeerStore.FILE_NAME));
    }

    /**
     * Stops the node, then closes the work service.
     */
    @Override
    public void close() {
        this.node.close();
        this.work.close();
    }
}
