package org.fogofwarlabs.sc4j.net.udp;

import org.fogofwarlabs.sc4j.net.DatagramLink;
import org.fogofwarlabs.sc4j.net.DatagramPorts;
import org.fogofwarlabs.sc4j.net.GameNetwork;
import org.fogofwarlabs.sc4j.net.InMemoryDatagramNetwork;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;

/**
 * Tests that a {@link LanNetwork} reports the datagram length of its ports before any port is opened, and that every port carries it.
 */
final class LanNetworkTest {
    @Test
    void get_maximum_datagram_length_should_be_known_before_any_port_is_opened() throws IOException {
        try (LanNetwork network = new LanNetwork(new InMemoryDatagramNetwork().open())) {
            int length = network.getMaximumDatagramLength();

            Assertions.assertEquals(UdpDatagramEndpoint.DEFAULT_MAXIMUM_DATAGRAM_LENGTH - DatagramPorts.PORT_LENGTH, length);

            DatagramLink<InetSocketAddress> game = network.openPort(GameNetwork.GAME_PORT);
            DatagramLink<InetSocketAddress> mod = network.openPort(GameNetwork.FIRST_MOD_PORT);

            Assertions.assertEquals(length, game.getMaximumDatagramLength());
            Assertions.assertEquals(length, mod.getMaximumDatagramLength());
        }
    }
}
