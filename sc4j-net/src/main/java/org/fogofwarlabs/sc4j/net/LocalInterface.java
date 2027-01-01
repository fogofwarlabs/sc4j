package org.fogofwarlabs.sc4j.net;

import org.fogofwarlabs.sc4j.base.permission.ClosedToMods;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.net.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Describes a network interface of this machine at the time it was listed: its name, its IPv4 addresses and what it carries.
 */
public final class LocalInterface {
    /**
     * Lists the interfaces that are up and have an IPv4 address.
     *
     * @return the interfaces in the order of the system
     * @throws IOException if the system cannot list them
     */
    @ClosedToMods("Use NetworkAccess.getInterfaces.")
    public static @NotNull List<@NotNull LocalInterface> findAll() throws IOException {
        List<LocalInterface> found = new ArrayList<>();

        for (NetworkInterface candidate : Collections.list(NetworkInterface.getNetworkInterfaces())) {
            if (!candidate.isUp()) {
                continue;
            }

            LocalInterface created = new LocalInterface(candidate);

            if (!created.addresses.isEmpty()) {
                found.add(created);
            }
        }

        return List.copyOf(found);
    }


    private final @NotNull NetworkInterface networkInterface;
    private final @NotNull String name;

    private final @NotNull List<@NotNull NetworkAddress> addresses;
    private final @NotNull List<@NotNull NetworkAddress> broadcastAddresses;

    private final boolean loopback;
    private final boolean multicast;

    private LocalInterface(@NotNull NetworkInterface networkInterface) throws SocketException {
        List<NetworkAddress> own = new ArrayList<>();
        List<NetworkAddress> broadcasts = new ArrayList<>();

        for (InetAddress address : Collections.list(networkInterface.getInetAddresses())) {
            if (address instanceof Inet4Address) {
                own.add(NetworkAddress.of(address.getAddress(), NetworkAddress.ANY_PORT));
            }
        }

        for (InterfaceAddress address : networkInterface.getInterfaceAddresses()) {
            if (address.getBroadcast() instanceof Inet4Address broadcast) {
                broadcasts.add(NetworkAddress.of(broadcast.getAddress(), NetworkAddress.ANY_PORT));
            }
        }

        this.networkInterface = networkInterface;
        this.name             = networkInterface.getName();

        this.addresses          = List.copyOf(own);
        this.broadcastAddresses = List.copyOf(broadcasts);

        this.loopback  = networkInterface.isLoopback();
        this.multicast = networkInterface.supportsMulticast();
    }

    /**
     * @return the interface of the JDK, for the sockets of the engine
     */
    public @NotNull NetworkInterface toNetworkInterface() {
        return this.networkInterface;
    }

    /**
     * @return the short name the system gives the interface
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the IPv4 addresses of this machine on the interface, at least one, each at the port {@value NetworkAddress#ANY_PORT}
     */
    public @NotNull List<@NotNull NetworkAddress> getAddresses() {
        return this.addresses;
    }

    /**
     * @return the IPv4 broadcast addresses of the interface's networks, each at the port {@value NetworkAddress#ANY_PORT}; empty if it has none
     */
    public @NotNull List<@NotNull NetworkAddress> getBroadcastAddresses() {
        return this.broadcastAddresses;
    }

    /**
     * @return {@code true} if the interface reaches only this machine, {@code false} otherwise
     */
    public boolean isLoopback() {
        return this.loopback;
    }

    /**
     * @return {@code true} if the interface carries multicast datagrams, {@code false} otherwise
     */
    public boolean isMulticast() {
        return this.multicast;
    }


    /**
     * @return the name of the interface
     */
    @Override
    public @NotNull String toString() {
        return this.name;
    }
}
