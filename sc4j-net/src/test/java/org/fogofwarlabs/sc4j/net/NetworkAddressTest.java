package org.fogofwarlabs.sc4j.net;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.List;

/**
 * Tests that a {@link NetworkAddress} is an IP address with a port by value, takes no host name except in the lookup, and prints the address and the
 * port, an IPv6 address in brackets.
 */
final class NetworkAddressTest {
    private static final int PORT = 6112;
    private static final byte @NotNull [] IP = {10, 1, 2, 3};

    @Test
    void addresses_should_be_equal_by_their_ip_and_port() {
        NetworkAddress address = NetworkAddress.parse("10.1.2.3", PORT);

        Assertions.assertEquals(NetworkAddress.of(IP, PORT), address);
        Assertions.assertEquals(NetworkAddress.of(IP, PORT).hashCode(), address.hashCode());
        Assertions.assertNotEquals(NetworkAddress.of(IP, PORT + 1), address);
        Assertions.assertNotEquals(NetworkAddress.ofLoopback(PORT), address);
        Assertions.assertEquals(address, NetworkAddress.of(address.toSocketAddress()));
        Assertions.assertArrayEquals(IP, address.getIp());
        Assertions.assertEquals(PORT, address.getPort());
    }

    @Test
    void with_port_should_keep_the_ip() {
        NetworkAddress address = NetworkAddress.of(IP, PORT);

        Assertions.assertEquals(NetworkAddress.of(IP, NetworkAddress.ANY_PORT), address.withPort(NetworkAddress.ANY_PORT));
        Assertions.assertEquals(PORT, address.getPort());
    }

    @Test
    void parse_should_refuse_a_host_name() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> NetworkAddress.parse("localhost", PORT));
        Assertions.assertThrows(IllegalArgumentException.class, () -> NetworkAddress.of(InetSocketAddress.createUnresolved("localhost", PORT)));
    }

    @Test
    void an_ip_of_another_length_and_a_port_out_of_range_should_be_refused() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> NetworkAddress.of(new byte[]{10, 1, 2}, PORT));
        Assertions.assertThrows(IllegalArgumentException.class, () -> NetworkAddress.ofLoopback(-1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> NetworkAddress.ofLoopback(NetworkAddress.MAXIMUM_PORT + 1));
        Assertions.assertEquals(NetworkAddress.MAXIMUM_PORT, NetworkAddress.ofLoopback(NetworkAddress.MAXIMUM_PORT).getPort());
    }

    @Test
    void the_loopback_and_every_interface_addresses_should_be_ipv4_addresses() {
        NetworkAddress loopback = NetworkAddress.ofLoopback(PORT);
        NetworkAddress everyInterface = NetworkAddress.ofEveryInterface(PORT);

        Assertions.assertEquals(NetworkAddress.parse("127.0.0.1", PORT), loopback);
        Assertions.assertTrue(loopback.isLoopback());
        Assertions.assertFalse(loopback.isEveryInterface());
        Assertions.assertEquals(NetworkAddress.parse("0.0.0.0", PORT), everyInterface);
        Assertions.assertTrue(everyInterface.isEveryInterface());
        Assertions.assertFalse(everyInterface.isLoopback());
    }

    @Test
    void to_string_should_print_the_ip_and_the_port() {
        Assertions.assertEquals("10.1.2.3:6112", NetworkAddress.of(IP, PORT).toString());
        Assertions.assertEquals("[0:0:0:0:0:0:0:1]:6112", NetworkAddress.parse("::1", PORT).toString());
    }

    @Test
    void look_up_should_find_the_addresses_of_a_host_at_the_port() throws IOException {
        List<NetworkAddress> addresses = NetworkAddress.lookUp("localhost", PORT);

        Assertions.assertFalse(addresses.isEmpty());
        Assertions.assertTrue(addresses.stream().allMatch(address -> address.isLoopback() && address.getPort() == PORT));
        Assertions.assertEquals(List.of(NetworkAddress.of(IP, PORT)), NetworkAddress.lookUp("10.1.2.3", PORT), "an address needs no lookup");
        Assertions.assertThrows(IOException.class, () -> NetworkAddress.lookUp("no-such-host.invalid", PORT));
    }
}
