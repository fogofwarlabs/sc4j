package org.fogofwarlabs.sc4j.net.access;

import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.permission.PermissionDeniedException;
import org.fogofwarlabs.sc4j.base.permission.PermissionStore;
import org.fogofwarlabs.sc4j.net.LocalInterface;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.fogofwarlabs.sc4j.net.udp.EndpointSettings;
import org.fogofwarlabs.sc4j.net.udp.UdpDatagramEndpoint;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.net.InetAddress;
import java.util.List;

/**
 * Gives a mod sockets of its own, the network interfaces and the host name lookup, for a protocol the engine does not speak. Rooms on the
 * local network and on Beacon.Link do not need it.
 * <p>
 * Every method checks the network permission of the run ({@link Permission#ofNetwork()}) first: it asks the user while it is undecided and
 * throws {@link PermissionDeniedException} if it is refused, or undecided on a thread that must not wait. What was opened stays open whatever
 * is decided later.
 */
public final class NetworkAccess {
    private final @NotNull PermissionStore permissions;

    /**
     * Creates a {@link NetworkAccess} instance.
     *
     * @param permissions the permissions of the run
     */
    public NetworkAccess(@NotNull PermissionStore permissions) {
        this.permissions = permissions;
    }

    /**
     * Returns the network interfaces of this machine that are up and have an IPv4 address.
     *
     * @return the interfaces in the order of the system
     * @throws PermissionDeniedException if the mod may not use the network
     * @throws IOException               if the system cannot list them
     */
    @OpenToMods("Checks Permission.ofNetwork().")
    public @NotNull List<@NotNull LocalInterface> getInterfaces() throws IOException {
        this.checkNetwork();

        return LocalInterface.findAll();
    }

    /**
     * Returns the name of this machine on its network and waits for the system to look it up.
     *
     * @return the name of this machine
     * @throws PermissionDeniedException if the mod may not use the network
     * @throws IOException               if the system cannot resolve the name
     */
    @OpenToMods("Checks Permission.ofNetwork().")
    public @NotNull String getComputerName() throws IOException {
        this.checkNetwork();

        return InetAddress.getLocalHost().getHostName();
    }


    /**
     * Opens a UDP socket.
     *
     * @param settings the local address and the options of the socket
     * @return the endpoint, which the caller closes
     * @throws PermissionDeniedException if the mod may not use the network
     * @throws IOException               if the address cannot be bound
     * @throws IllegalArgumentException  if the address is no IPv4 address
     */
    @OpenToMods("Checks Permission.ofNetwork().")
    public @NotNull UdpDatagramEndpoint openEndpoint(@NotNull EndpointSettings settings) throws IOException {
        this.checkNetwork();

        return UdpDatagramEndpoint.open(settings);
    }

    /**
     * Looks up a host name and waits for the answer. The text of an IP address needs no lookup.
     *
     * @param host the host name or the text of an IP address
     * @param port the port of the returned addresses
     * @return the IPv4 addresses of the host at the port, at least one
     * @throws PermissionDeniedException if the mod may not use the network
     * @throws IOException               if the host is unknown or has no IPv4 address
     * @throws IllegalArgumentException  if the port is out of range
     */
    @OpenToMods("Checks Permission.ofNetwork().")
    public @NotNull List<@NotNull NetworkAddress> findAddresses(@NotNull String host, int port) throws IOException {
        this.checkNetwork();

        return NetworkAddress.lookUp(host, port);
    }

    private void checkNetwork() throws PermissionDeniedException {
        this.permissions.check(Permission.ofNetwork());
    }
}
