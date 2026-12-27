package org.fogofwarlabs.sc4j.beaconlink.client;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.work.WorkLane;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkConnectivity;
import org.fogofwarlabs.sc4j.beaconlink.channel.ChannelSignal;
import org.fogofwarlabs.sc4j.net.nat.firewall.FirewallState;
import org.fogofwarlabs.sc4j.net.nat.firewall.InboundFirewall;
import org.fogofwarlabs.sc4j.net.nat.mapping.PortMapper;
import org.fogofwarlabs.sc4j.net.nat.mapping.PortMapping;
import org.fogofwarlabs.sc4j.net.nat.mapping.PortMappingConfiguration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.*;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Holds how other participants reach a client's session: the port mapping of its socket on the router, the address candidates its channels
 * offer, what it knows of its network's direct connections and what the firewall does with connections other machines start to the process's
 * executable.
 * <p>
 * When the configuration names a port mapping, the socket's port is mapped in the background ({@link PortMapper}); a socket on the loopback
 * address only through gateways the mapping configuration names. The connectivity is settled from the port mapping and the public addresses
 * the registered nodes observed ({@link ConnectivityCheck}). When the configuration names a firewall, it is checked as a task of the
 * session's blocking lane and logged; the owner may ask the user to allow the connections ({@link #requestFirewallAllow()}). The firewall
 * state may be read from any thread; everything else runs on the session's thread.
 */
final class ClientReachability {
    private static final @NotNull Logger LOGGER = Logger.of(ClientReachability.class);
    private static final @NotNull String FIREWALL_LABEL = "firewall-check";

    /**
     * Adds the IPv4 addresses of the machine's interfaces that are up, without the loopback ones, at a port; a failed interface listing adds
     * none.
     *
     * @param candidates the candidates to add to, at most {@value ChannelSignal#MAXIMUM_CANDIDATES}
     * @param port       the port of the added addresses
     */
    private static void addInterfaceCandidates(@NotNull Set<@NotNull InetSocketAddress> candidates, int port) {
        try {
            for (NetworkInterface networkInterface : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!networkInterface.isUp() || networkInterface.isLoopback()) {
                    continue;
                }

                for (InetAddress address : Collections.list(networkInterface.getInetAddresses())) {
                    if (address instanceof Inet4Address && !address.isLoopbackAddress() && candidates.size() < ChannelSignal.MAXIMUM_CANDIDATES) {
                        candidates.add(new InetSocketAddress(address, port));
                    }
                }
            }
        } catch (SocketException exception) {
            LOGGER.debug("BEACON.LINK: the interface addresses are not available: {0}", exception.getMessage());
        }
    }


    private final @NotNull BeaconLinkClient client;

    private final @NotNull ConnectivityCheck connectivityCheck;
    private final @Nullable PortMapper portMapper;

    private final @NotNull WorkLane firewallLane;
    private final @Nullable InboundFirewall firewall;
    private final @Nullable Path firewallProgram;
    private final @NotNull AtomicReference<@NotNull FirewallState> firewallState;

    /**
     * Creates a {@link ClientReachability} instance: starts the port mapping of the socket's port when the configuration names one. The
     * firewall check starts with {@link #startFirewallCheck()}.
     *
     * @param client the client whose session others reach
     */
    ClientReachability(@NotNull BeaconLinkClient client) {
        ClientConfiguration configuration = client.getConfiguration();
        InetSocketAddress local = client.getLocalAddress();
        PortMappingConfiguration mapping = configuration.getPortMapping();
        InboundFirewall checkedFirewall = configuration.getFirewall();
        Path program = checkedFirewall == null ? null : InboundFirewall.findCurrentProgram();

        this.client = client;

        this.connectivityCheck = new ConnectivityCheck();
        this.portMapper        = mapping != null && local != null && (!local.getAddress().isLoopbackAddress() || mapping.getGateways() != null)
                                 ? PortMapper.start(local.getPort(), mapping, client.getWork())
                                 : null;

        this.firewallLane    = client.getWork().getBlocking();
        this.firewall        = checkedFirewall;
        this.firewallProgram = program;
        this.firewallState   = new AtomicReference<>(checkedFirewall == null ? FirewallState.NOT_NEEDED
                                                                             : program == null ? FirewallState.UNKNOWN : FirewallState.CHECKING);
    }

    /**
     * Starts the firewall check, as a task of the session's blocking lane, when the configuration names a firewall and the process's executable
     * is known. The session calls it once, after it read the state that its listeners start from.
     */
    void startFirewallCheck() {
        InboundFirewall checkedFirewall = this.firewall;
        Path program = this.firewallProgram;

        if (checkedFirewall != null && program != null) {
            this.firewallLane.execute(FIREWALL_LABEL, () -> this.checkFirewall(checkedFirewall, program));
        }
    }

    /**
     * Returns what the session knows of its network's direct connections; {@link #update()} updates it. Once settled, it keeps its last
     * settled value while too few nodes are registered to settle it again.
     *
     * @return the network's direct connectivity
     */
    @NotNull LinkConnectivity getConnectivity() {
        return this.connectivityCheck.getConnectivity();
    }

    /**
     * Returns what the firewall does with connections that other machines start to this process's executable: {@link FirewallState#CHECKING}
     * while the rules are read or an allow request runs. May be called from any thread.
     *
     * @return the firewall state of the process's executable
     */
    @NotNull FirewallState getFirewallState() {
        return this.firewallState.get();
    }

    /**
     * @return the external address of the session's port mapping kept for the observed address, or {@code null} while none is kept
     */
    @Nullable InetSocketAddress getMappedAddress() {
        PortMapping mapping = this.portMapper == null ? null : this.portMapper.getMapping();

        return mapping == null ? null : mapping.getExternalAddress();
    }

    /**
     * Lists the session's address candidates for a channel: the external address of the session's port mapping, the addresses its registered
     * nodes observed, then its local address, or for an endpoint bound to every interface the IPv4 addresses of the machine's interfaces that
     * are up (not the loopback ones) at its port.
     *
     * @return the candidates, at most {@value ChannelSignal#MAXIMUM_CANDIDATES}
     */
    @NotNull List<@NotNull InetSocketAddress> getCandidates() {
        Set<InetSocketAddress> candidates = new LinkedHashSet<>();
        InetSocketAddress mapped = this.getMappedAddress();

        if (mapped != null) {
            candidates.add(mapped);
        }

        candidates.addAll(this.client.getNodeSessions().getObservedAddresses());

        InetSocketAddress local = this.client.getLocalAddress();

        if (local != null && !local.getAddress().isAnyLocalAddress()) {
            candidates.add(local);
        } else if (local != null) {
            addInterfaceCandidates(candidates, local.getPort());
        }

        return candidates.stream().limit(ChannelSignal.MAXIMUM_CANDIDATES).toList();
    }


    /**
     * Hands the port mapper the first public address a registered node observed, and hands the connectivity check the state of the port
     * mapper and the observed addresses.
     */
    void update() {
        List<InetSocketAddress> observedAddresses = this.client.getNodeSessions().getObservedAddresses();

        if (this.portMapper != null) {
            for (InetSocketAddress observed : observedAddresses) {
                if (PortMapper.isPublicAddress(observed.getAddress())) {
                    this.portMapper.checkObservedAddress(observed.getAddress());

                    break;
                }
            }
        }

        this.connectivityCheck.update(this.portMapper == null ? null : this.portMapper.getState(), observedAddresses);
    }

    /**
     * Asks the user, as a task of the session's blocking lane, to allow connections that other machines start to this process's executable
     * ({@link InboundFirewall#requestAllow}), then checks the firewall again. Does nothing unless the firewall has no rule for the executable or
     * blocks it. May be called from any thread.
     */
    void requestFirewallAllow() {
        InboundFirewall checkedFirewall = this.firewall;
        Path program = this.firewallProgram;
        FirewallState current = this.firewallState.get();

        if (checkedFirewall == null || program == null || current != FirewallState.NO_RULE && current != FirewallState.BLOCKED ||
            !this.firewallState.compareAndSet(current, FirewallState.CHECKING)) {
            return;
        }

        LOGGER.info("BEACON.LINK: firewall allow requested for {0}", program);
        this.firewallLane.execute(FIREWALL_LABEL, () -> {
            checkedFirewall.requestAllow(List.of(program));
            this.checkFirewall(checkedFirewall, program);
        });
    }

    /**
     * Checks what the firewall does with connections that other machines start to the executable, and logs it.
     *
     * @param checkedFirewall the firewall
     * @param program         the executable
     */
    private void checkFirewall(@NotNull InboundFirewall checkedFirewall, @NotNull Path program) {
        FirewallState state = checkedFirewall.check(program);

        switch (state) {
            case ALLOWED -> LOGGER.info("BEACON.LINK: firewall allows {0}", program);
            case NO_RULE -> LOGGER.info("BEACON.LINK: firewall has no inbound rule for {0}", program);
            case BLOCKED -> LOGGER.info("BEACON.LINK: firewall blocks {0}", program);
            case UNKNOWN -> LOGGER.info("BEACON.LINK: firewall rules for {0} not read", program);
            default -> LOGGER.debug("BEACON.LINK: firewall needs no check for {0}", program);
        }

        this.firewallState.set(state);
    }

    /**
     * Releases the port mapping, waiting a few seconds at most.
     */
    void close() {
        if (this.portMapper != null) {
            this.portMapper.close();
        }
    }
}
