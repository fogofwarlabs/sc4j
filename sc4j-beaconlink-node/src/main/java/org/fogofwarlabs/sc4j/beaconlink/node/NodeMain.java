package org.fogofwarlabs.sc4j.beaconlink.node;

import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.log.Logging;
import org.fogofwarlabs.sc4j.base.log.RollingLogFile;
import org.fogofwarlabs.sc4j.base.work.WorkService;
import org.fogofwarlabs.sc4j.base.work.WorkSettings;
import org.fogofwarlabs.sc4j.beaconlink.node.cli.NodeCommandLine;
import org.fogofwarlabs.sc4j.beaconlink.node.cli.NodeExitCode;
import org.fogofwarlabs.sc4j.beaconlink.node.state.NodeStateFolder;
import org.fogofwarlabs.sc4j.beaconlink.peer.MeshPeer;
import org.fogofwarlabs.sc4j.beaconlink.peer.PeerSocket;
import org.fogofwarlabs.sc4j.beaconlink.peer.bootstrap.KnownNodes;
import org.fogofwarlabs.sc4j.beaconlink.peer.configuration.PeerConfiguration;
import org.fogofwarlabs.sc4j.beaconlink.protocol.ProtocolClock;
import org.fogofwarlabs.sc4j.beaconlink.protocol.file.ConfiguredNode;
import org.fogofwarlabs.sc4j.beaconlink.protocol.identity.IdentityKeyPair;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.PrintStream;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.List;

/**
 * Starts the Beacon.Link headless node: {@code sc4j-beaconlink-node --state <dir> --bind <ip>:<port>
 * [--peer <host>:<port>]...} opens the state folder (peer key, learned peers, logs), binds the socket and runs the same node as the launcher's
 * ({@link BeaconLinkNode}: the default limits and timings, joining through the seeds and the learned peers, no port mapping) until the
 * process is stopped; the learned peers are merged into the state folder's peers file every five minutes and at the stop, the node's counts
 * are logged every hour and at the stop.
 */
public final class NodeMain {
    private static final @NotNull Logger LOGGER = Logger.of(NodeMain.class);

    private static final long STATISTICS_INTERVAL_MILLIS = 3_600_000L;

    /**
     * Logs the peer's counts of handled and dropped datagrams every hour. Runs on the peer's thread.
     */
    private static final class StatisticsLog implements Runnable {
        private final @NotNull MeshPeer peer;

        private long nextMillis;

        private StatisticsLog(@NotNull MeshPeer peer, long startMillis) {
            this.peer = peer;

            this.nextMillis = startMillis + STATISTICS_INTERVAL_MILLIS;
        }

        /**
         * Runs this operation.
         */
        @Override
        public void run() {
            long nowMillis = ProtocolClock.SYSTEM.getEpochMillis();

            if (nowMillis >= this.nextMillis) {
                this.nextMillis = nowMillis + STATISTICS_INTERVAL_MILLIS;

                LOGGER.info("Node counts: {0}", this.peer.getStatistics());
            }
        }
    }

    /**
     * Runs the node and exits with its exit code.
     *
     * @param arguments the command line; {@code --help} describes it
     */
    public static void main(@NotNull String @NotNull [] arguments) {
        System.exit(run(arguments, System.out, System.err).getStatus());
    }

    /**
     * Runs the node until the process is stopped, or prints the usage.
     *
     * @param arguments the command line
     * @param output    the stream of the usage text
     * @param error     the stream of command line errors
     * @return the exit code
     */
    public static @NotNull NodeExitCode run(@NotNull String @NotNull [] arguments, @NotNull PrintStream output, @NotNull PrintStream error) {
        NodeCommandLine commandLine;

        try {
            commandLine = NodeCommandLine.parse(arguments);
        } catch (IllegalArgumentException exception) {
            error.println(exception.getMessage());
            error.print(NodeCommandLine.USAGE);

            return NodeExitCode.CONFIGURATION_ERROR;
        }

        Path state = commandLine.findState();
        InetSocketAddress bind = commandLine.findBind();

        // Without --help the parser has checked that both are given.
        if (commandLine.isHelp() || state == null || bind == null) {
            output.print(NodeCommandLine.USAGE);

            return NodeExitCode.SUCCESS;
        }

        RollingLogFile logFile = null;

        try {
            NodeStateFolder folder = NodeStateFolder.open(state);

            logFile = RollingLogFile.open(folder.getLogDirectory());
            Logging.addSink(logFile);

            runNode(folder, bind, commandLine.getPeers());
        } catch (IOException exception) {
            LOGGER.exception(LogLevel.ERROR, exception, "The node failed.");

            return NodeExitCode.RUN_FAILURE;
        } finally {
            if (logFile != null) {
                Logging.removeSink(logFile);
                logFile.close();
            }
        }

        return NodeExitCode.SUCCESS;
    }

    /**
     * Runs the node on a work service that the JVM's shutdown closes, which stops the node, until the node has stopped.
     */
    private static void runNode(@NotNull NodeStateFolder folder, @NotNull InetSocketAddress bind, @NotNull List<@NotNull ConfiguredNode> peers) throws IOException {
        SecureRandom random = new SecureRandom();
        IdentityKeyPair keyPair = folder.readOrCreateKey(random);
        KnownNodes knownNodes = KnownNodes.open(peers, folder.getPeersFile());

        try (WorkService work = WorkService.create(WorkSettings.createDefault())) {
            PeerSocket socket = PeerSocket.open(PeerConfiguration.createDefault(), keyPair, bind, ProtocolClock.SYSTEM, random);
            BeaconLinkNode node = BeaconLinkNode.start(socket, knownNodes, ProtocolClock.SYSTEM, null, work.getRoot(),
                                                       new StatisticsLog(socket.getPeer(), ProtocolClock.SYSTEM.getEpochMillis()));

            work.closeOnShutdown();
            LOGGER.info("Node {0} listens at {1}.", keyPair.getPublicKey(), node.getLocalAddress());
            LOGGER.info("Peer key: {0}", HexFormat.of().formatHex(keyPair.getPublicKey().getBytes()));

            try {
                node.join();
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }

            node.close();
        }
    }


    private NodeMain() {
    }
}
