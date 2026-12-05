package org.fogofwarlabs.sc4j.net.udp;

import org.fogofwarlabs.sc4j.net.DatagramLink;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.net.InetSocketAddress;

/**
 * Sends and receives the datagrams of one local address without blocking: the engine network's link to the operating system
 * ({@link UdpDatagramEndpoint}), an in-memory endpoint of a test network, or a wrapper of either, addressed by socket address. Datagrams may
 * be lost, duplicated or reordered; the protocols above handle it. A {@link LanNetwork} shares one endpoint between the protocols of a local
 * network game.
 */
public interface DatagramEndpoint extends DatagramLink<InetSocketAddress> {
    /**
     * @return the local address the endpoint receives at
     * @throws IOException if the endpoint is closed
     */
    @NotNull InetSocketAddress getLocalAddress() throws IOException;
}
