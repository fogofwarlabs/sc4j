package org.fogofwarlabs.sc4j.net;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests that the interfaces of this machine are listed with their IPv4 addresses, the loopback interface among them.
 */
final class LocalInterfaceTest {
    @Test
    void find_all_should_list_the_interfaces_with_an_ipv4_address() throws IOException {
        boolean hasLoopback = false;

        for (LocalInterface localInterface : LocalInterface.findAll()) {
            Assertions.assertFalse(localInterface.getAddresses().isEmpty(), localInterface::getName);

            for (NetworkAddress address : localInterface.getAddresses()) {
                Assertions.assertEquals(NetworkAddress.IPV4_LENGTH, address.getIp().length);
                Assertions.assertEquals(NetworkAddress.ANY_PORT, address.getPort());
            }

            for (NetworkAddress address : localInterface.getBroadcastAddresses()) {
                Assertions.assertEquals(NetworkAddress.IPV4_LENGTH, address.getIp().length);
            }

            if (localInterface.isLoopback()) {
                hasLoopback = true;

                Assertions.assertTrue(localInterface.getAddresses().stream().allMatch(NetworkAddress::isLoopback));
            }
        }

        Assertions.assertTrue(hasLoopback);
    }
}
