package org.fogofwarlabs.sc4j.net.udp;

import org.fogofwarlabs.sc4j.net.DatagramLink;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Sends and receives the datagrams of one local address without blocking: the engine network's link to the operating system
 * ({@link UdpDatagramEndpoint}), an in-memory endpoint of a test network, or a wrapper of either, addressed by socket address. Datagrams may
 * be lost, duplicated or reordered; the protocols above handle it. A {@link LanNetwork} shares one endpoint between the protocols of a local
 * network game.
 */
public interface DatagramEndpoint extends DatagramLink<NetworkAddress> {
    /**
     * @return the local address the endpoint receives at
     * @throws IOException if the endpoint is closed
     */
    @NotNull NetworkAddress getLocalAddress() throws IOException;
}
