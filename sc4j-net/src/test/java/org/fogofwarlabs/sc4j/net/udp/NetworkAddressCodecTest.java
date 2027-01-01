package org.fogofwarlabs.sc4j.net.udp;

import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.*;

/**
 * Tests the wire form of a {@link NetworkAddress}: the length of the IP address, its bytes and the port.
 */
final class NetworkAddressCodecTest {
    private static byte @NotNull [] write(@NotNull NetworkAddress address) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        NetworkAddressCodec.INSTANCE.write(address, new DataOutputStream(bytes));

        return bytes.toByteArray();
    }

    private static @NotNull NetworkAddress read(byte @NotNull [] bytes) throws IOException {
        return NetworkAddressCodec.INSTANCE.read(new DataInputStream(new ByteArrayInputStream(bytes)));
    }

    @Test
    void an_address_should_be_written_with_its_length_and_port_and_read_again() throws IOException {
        NetworkAddress address = NetworkAddress.parse("10.1.2.3", 0x17E0);
        NetworkAddress longAddress = NetworkAddress.parse("fe80::1", NetworkAddress.MAXIMUM_PORT);

        Assertions.assertArrayEquals(new byte[]{4, 10, 1, 2, 3, 0x17, (byte) 0xE0}, write(address));
        Assertions.assertEquals(address, read(write(address)));
        Assertions.assertEquals(longAddress, read(write(longAddress)));
    }

    @Test
    void read_should_refuse_an_ip_of_another_length() {
        Assertions.assertThrows(IOException.class, () -> read(new byte[]{5, 10, 1, 2, 3, 4, 0, 7}));
        Assertions.assertThrows(IOException.class, () -> read(new byte[]{4, 10, 1}));
    }
}
