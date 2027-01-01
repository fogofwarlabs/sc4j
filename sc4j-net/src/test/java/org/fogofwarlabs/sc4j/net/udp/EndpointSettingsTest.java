package org.fogofwarlabs.sc4j.net.udp;

import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the defaults of {@link EndpointSettings} and the ranges its builder checks.
 */
final class EndpointSettingsTest {
    private static final @NotNull NetworkAddress ADDRESS = NetworkAddress.ofLoopback(NetworkAddress.ANY_PORT);

    @Test
    void build_should_use_the_defaults_of_a_socket_of_its_own() {
        EndpointSettings settings = new EndpointSettings.Builder(ADDRESS).build();

        Assertions.assertEquals(ADDRESS, settings.getAddress());
        Assertions.assertEquals(UdpDatagramEndpoint.DEFAULT_MAXIMUM_DATAGRAM_LENGTH, settings.getMaximumDatagramLength());
        Assertions.assertFalse(settings.isPortShared());
        Assertions.assertEquals(EndpointSettings.DEFAULT_MULTICAST_HOPS, settings.getMulticastHops());
        Assertions.assertTrue(settings.isMulticastLoopback());
    }

    @Test
    void build_should_take_the_set_options() {
        EndpointSettings settings = new EndpointSettings.Builder(ADDRESS)
                .setMaximumDatagramLength(UdpDatagramEndpoint.LARGEST_DATAGRAM_LENGTH)
                .setPortShared(true)
                .setMulticastHops(EndpointSettings.MAXIMUM_MULTICAST_HOPS)
                .setMulticastLoopback(false)
                .build();

        Assertions.assertEquals(UdpDatagramEndpoint.LARGEST_DATAGRAM_LENGTH, settings.getMaximumDatagramLength());
        Assertions.assertTrue(settings.isPortShared());
        Assertions.assertEquals(EndpointSettings.MAXIMUM_MULTICAST_HOPS, settings.getMulticastHops());
        Assertions.assertFalse(settings.isMulticastLoopback());
    }

    @Test
    void the_builder_should_refuse_values_out_of_range() {
        EndpointSettings.Builder builder = new EndpointSettings.Builder(ADDRESS);

        Assertions.assertThrows(IllegalArgumentException.class, () -> builder.setMaximumDatagramLength(0));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> builder.setMaximumDatagramLength(UdpDatagramEndpoint.LARGEST_DATAGRAM_LENGTH + 1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> builder.setMulticastHops(-1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> builder.setMulticastHops(EndpointSettings.MAXIMUM_MULTICAST_HOPS + 1));
    }
}
