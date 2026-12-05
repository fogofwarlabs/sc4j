package org.fogofwarlabs.sc4j.net;

import org.fogofwarlabs.sc4j.net.udp.DatagramEndpoint;
import org.fogofwarlabs.sc4j.net.udp.UdpDatagramEndpoint;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

/**
 * Tests the port multiplexer over an in-memory link: every datagram reaches the link of its port, the datagrams of other ports wait at their
 * ports, a datagram of a port nobody opened is dropped, a port carries the link's datagrams less the port byte, and a closed port opens again.
 */
final class DatagramPortsTest {
    private static final int LOBBY_PORT = 1;
    private static final int GAME_PORT = 2;
    private static final int UNOPENED_PORT = 0x20;

    private static void send(@NotNull DatagramLink<InetSocketAddress> port, @NotNull String text, @NotNull InetSocketAddress target) throws IOException {
        port.send(ByteBuffer.wrap(text.getBytes(StandardCharsets.UTF_8)), target);
    }

    private static @NotNull String receive(@NotNull DatagramLink<InetSocketAddress> port) throws IOException {
        ByteBuffer buffer = ByteBuffer.allocate(port.getMaximumDatagramLength());

        return port.receive(buffer) == null ? "" : new String(buffer.array(), 0, buffer.position(), StandardCharsets.UTF_8);
    }

    @Test
    void open_should_route_every_datagram_to_its_port_and_drop_the_ports_nobody_opened() throws IOException {
        InMemoryDatagramNetwork network = new InMemoryDatagramNetwork();
        DatagramEndpoint leftEndpoint = network.open();
        DatagramEndpoint rightEndpoint = network.open();
        InetSocketAddress left = leftEndpoint.getLocalAddress();

        try (DatagramPorts<InetSocketAddress> leftPorts = new DatagramPorts<>(leftEndpoint);
             DatagramPorts<InetSocketAddress> rightPorts = new DatagramPorts<>(rightEndpoint)) {
            DatagramLink<InetSocketAddress> leftLobby = leftPorts.open(LOBBY_PORT);
            DatagramLink<InetSocketAddress> leftGame = leftPorts.open(GAME_PORT);
            DatagramLink<InetSocketAddress> rightLobby = rightPorts.open(LOBBY_PORT);
            DatagramLink<InetSocketAddress> rightGame = rightPorts.open(GAME_PORT);

            send(rightPorts.open(UNOPENED_PORT), "nobody", left);
            send(rightLobby, "first lobby", left);
            send(rightGame, "game", left);
            send(rightLobby, "second lobby", left);

            Assertions.assertEquals("game", receive(leftGame), "the game port skips the lobby's datagram");
            Assertions.assertEquals("", receive(leftGame));
            Assertions.assertEquals("first lobby", receive(leftLobby), "the lobby's datagram waited at its port");
            Assertions.assertEquals("second lobby", receive(leftLobby));
            Assertions.assertEquals("", receive(leftLobby), "the unopened port's datagram is dropped");

            Assertions.assertEquals(UdpDatagramEndpoint.DEFAULT_MAXIMUM_DATAGRAM_LENGTH - DatagramPorts.PORT_LENGTH,
                                    leftGame.getMaximumDatagramLength());
            Assertions.assertThrows(IOException.class, () -> rightGame.send(ByteBuffer.allocate(rightGame.getMaximumDatagramLength() + 1), left));
            Assertions.assertThrows(IllegalStateException.class, () -> leftPorts.open(GAME_PORT), "a port opens once");
            Assertions.assertThrows(IllegalArgumentException.class, () -> leftPorts.open(DatagramPorts.MAXIMUM_PORT + 1));

            leftGame.close();
            send(rightGame, "lost", left);

            Assertions.assertEquals("", receive(leftLobby), "the closed port's datagram is dropped");
            Assertions.assertThrows(IOException.class, () -> receive(leftGame));

            DatagramLink<InetSocketAddress> reopened = leftPorts.open(GAME_PORT);

            send(rightGame, "again", left);

            Assertions.assertEquals("again", receive(reopened));
        }

        Assertions.assertThrows(IOException.class, () -> leftEndpoint.receive(ByteBuffer.allocate(1)), "closing the ports closes the link");
    }
}
