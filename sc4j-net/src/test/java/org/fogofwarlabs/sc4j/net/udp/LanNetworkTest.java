package org.fogofwarlabs.sc4j.net.udp;

import org.fogofwarlabs.sc4j.net.*;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.Random;

/**
 * Tests that a {@link LanNetwork} reports the datagram length of its ports before any port is opened, that every port carries it, over a socket the
 * usual datagram length less the port number, and that a datagram of a port has the mark of the local network and the port number in front.
 */
final class LanNetworkTest {
    private static final @NotNull NetworkAddress LOOPBACK = NetworkAddress.ofLoopback(NetworkAddress.ANY_PORT);
    private static final @NotNull Duration WAIT = Duration.ofSeconds(10L);
    private static final int PAYLOAD_SEED = 1;

    /**
     * Receives the next datagram of a port and returns its bytes.
     */
    private static byte @NotNull [] awaitDatagram(@NotNull DatagramLink<NetworkAddress> port) throws IOException {
        ByteBuffer buffer = ByteBuffer.allocate(UdpDatagramEndpoint.LARGEST_DATAGRAM_LENGTH);
        long deadline = System.nanoTime() + WAIT.toNanos();

        while (System.nanoTime() < deadline) {
            if (port.receive(buffer) != null) {
                return Arrays.copyOf(buffer.array(), buffer.position());
            }

            Thread.onSpinWait();
        }

        return Assertions.fail("no datagram arrived in time");
    }

    @Test
    void get_maximum_datagram_length_should_be_known_before_any_port_is_opened() throws IOException {
        try (LanNetwork network = new LanNetwork(new InMemoryDatagramNetwork().open())) {
            int length = network.getMaximumDatagramLength();

            Assertions.assertEquals(UdpDatagramEndpoint.DEFAULT_MAXIMUM_DATAGRAM_LENGTH - DatagramPorts.PORT_LENGTH - MarkedDatagramLink.MARK_LENGTH,
                                    length);

            DatagramLink<NetworkAddress> game = network.openPort(GameNetwork.GAME_PORT);
            DatagramLink<NetworkAddress> mod = network.openPort(GameNetwork.FIRST_MOD_PORT);

            Assertions.assertEquals(length, game.getMaximumDatagramLength());
            Assertions.assertEquals(length, mod.getMaximumDatagramLength());
        }
    }

    @Test
    void a_port_over_a_socket_should_carry_a_datagram_of_the_usual_length_less_the_port_number() throws IOException {
        try (LanNetwork first = LanNetwork.open(LOOPBACK);
             LanNetwork second = LanNetwork.open(LOOPBACK)) {
            byte[] payload = new byte[first.getMaximumDatagramLength()];

            new Random(PAYLOAD_SEED).nextBytes(payload);

            Assertions.assertEquals(UdpDatagramEndpoint.DEFAULT_MAXIMUM_DATAGRAM_LENGTH - DatagramPorts.PORT_LENGTH, payload.length);

            DatagramLink<NetworkAddress> source = first.openPort(GameNetwork.GAME_PORT);
            DatagramLink<NetworkAddress> target = second.openPort(GameNetwork.GAME_PORT);

            source.send(ByteBuffer.wrap(payload), second.getLocalAddress());

            Assertions.assertArrayEquals(payload, awaitDatagram(target));
        }
    }

    @Test
    void a_datagram_should_have_the_mark_and_the_port_number_in_front() throws IOException {
        try (LanNetwork network = LanNetwork.open(LOOPBACK);
             UdpDatagramEndpoint plain = UdpDatagramEndpoint.open(new EndpointSettings.Builder(LOOPBACK).build())) {
            DatagramLink<NetworkAddress> port = network.openPort(GameNetwork.FIRST_MOD_PORT);
            byte[] payload = "hello".getBytes(StandardCharsets.US_ASCII);
            byte[] expected = ByteBuffer.allocate(MarkedDatagramLink.MARK_LENGTH + DatagramPorts.PORT_LENGTH + payload.length)
                                        .putInt(0x9C5CF901)
                                        .put((byte) GameNetwork.FIRST_MOD_PORT)
                                        .put(payload)
                                        .array();

            port.send(ByteBuffer.wrap(payload), plain.getLocalAddress());

            Assertions.assertArrayEquals(expected, awaitDatagram(plain));

            plain.send(ByteBuffer.wrap(expected).position(MarkedDatagramLink.MARK_LENGTH), network.getLocalAddress());
            plain.send(ByteBuffer.wrap(expected), network.getLocalAddress());

            Assertions.assertArrayEquals(payload, awaitDatagram(port));
            Assertions.assertNull(port.receive(ByteBuffer.allocate(expected.length)), "the datagram without the mark is dropped");
        }
    }
}
