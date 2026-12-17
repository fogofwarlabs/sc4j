package org.fogofwarlabs.sc4j.net;

import org.fogofwarlabs.sc4j.net.udp.DatagramEndpoint;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

/**
 * Tests the room key tag over in-memory links: the holders of the key exchange datagrams; a datagram without the tag, with another room's tag,
 * with the tag of another port or changed on the way is dropped; a tagged link carries the wrapped link's datagrams less the tag; a key of
 * another length or a port out of range is refused.
 */
final class AuthenticatedDatagramLinkTest {
    private static final int RECEIVE_OFFSET = 3;

    /**
     * Holds back the first datagram it is given instead of sending it, so that a test can send it changed.
     */
    private static final class CapturingLink implements DatagramLink<InetSocketAddress> {
        private final @NotNull DatagramLink<InetSocketAddress> link;
        private final @NotNull ByteBuffer copy;

        private CapturingLink(@NotNull DatagramLink<InetSocketAddress> link, @NotNull ByteBuffer copy) {
            this.link = link;
            this.copy = copy;
        }

        @Override
        public int getMaximumDatagramLength() {
            return this.link.getMaximumDatagramLength();
        }


        @Override
        public void send(@NotNull ByteBuffer datagram, @NotNull InetSocketAddress target) throws IOException {
            if (this.copy.position() == 0) {
                this.copy.put(datagram);
            } else {
                this.link.send(datagram, target);
            }
        }

        @Override
        public @Nullable InetSocketAddress receive(@NotNull ByteBuffer buffer) throws IOException {
            return this.link.receive(buffer);
        }

        @Override
        public void close() throws IOException {
            this.link.close();
        }
    }

    private static void send(@NotNull DatagramLink<InetSocketAddress> link, @NotNull String text, @NotNull InetSocketAddress target) throws IOException {
        link.send(ByteBuffer.wrap(text.getBytes(StandardCharsets.UTF_8)), target);
    }

    private static @NotNull String receive(@NotNull DatagramLink<InetSocketAddress> link) throws IOException {
        ByteBuffer buffer = ByteBuffer.allocate(link.getMaximumDatagramLength());

        return link.receive(buffer) == null ? "" : new String(buffer.array(), 0, buffer.position(), StandardCharsets.UTF_8);
    }

    @Test
    void receive_should_take_only_the_datagrams_tagged_with_the_room_key() throws IOException {
        InMemoryDatagramNetwork network = new InMemoryDatagramNetwork();
        byte[] roomKey = AuthenticatedDatagramLink.createKey();
        DatagramEndpoint hostEndpoint = network.open();
        DatagramEndpoint guestEndpoint = network.open();
        DatagramEndpoint strangerEndpoint = network.open();
        InetSocketAddress host = hostEndpoint.getLocalAddress();

        try (AuthenticatedDatagramLink<InetSocketAddress> hostLink = new AuthenticatedDatagramLink<>(hostEndpoint, roomKey);
             AuthenticatedDatagramLink<InetSocketAddress> guestLink = new AuthenticatedDatagramLink<>(guestEndpoint, roomKey);
             AuthenticatedDatagramLink<InetSocketAddress> otherRoomLink = new AuthenticatedDatagramLink<>(strangerEndpoint,
                                                                                                          AuthenticatedDatagramLink.createKey())) {
            send(strangerEndpoint, "no tag at all", host);
            send(otherRoomLink, "another room", host);
            send(guestLink, "turn", host);
            send(strangerEndpoint, "", host);

            Assertions.assertEquals("turn", receive(hostLink), "the datagrams before the guest's are dropped");
            Assertions.assertEquals("", receive(hostLink), "the empty datagram is shorter than a tag");
            Assertions.assertEquals(3, hostLink.getDroppedCount());
            Assertions.assertEquals(hostEndpoint.getMaximumDatagramLength() - AuthenticatedDatagramLink.TAG_LENGTH,
                                    hostLink.getMaximumDatagramLength());
            Assertions.assertThrows(IllegalArgumentException.class,
                                    () -> guestLink.send(ByteBuffer.allocate(guestLink.getMaximumDatagramLength() + 1), host));
        }
    }

    @Test
    void receive_should_drop_a_changed_datagram_and_keep_the_buffer_before_the_position() throws IOException {
        InMemoryDatagramNetwork network = new InMemoryDatagramNetwork();
        byte[] roomKey = AuthenticatedDatagramLink.createKey();
        DatagramEndpoint hostEndpoint = network.open();
        DatagramEndpoint guestEndpoint = network.open();
        InetSocketAddress host = hostEndpoint.getLocalAddress();
        ByteBuffer tagged = ByteBuffer.allocate(guestEndpoint.getMaximumDatagramLength());

        try (AuthenticatedDatagramLink<InetSocketAddress> hostLink = new AuthenticatedDatagramLink<>(hostEndpoint, roomKey);
             AuthenticatedDatagramLink<InetSocketAddress> guestLink = new AuthenticatedDatagramLink<>(new CapturingLink(guestEndpoint, tagged),
                                                                                                      roomKey)) {
            send(guestLink, "turn 1", host);

            tagged.flip();
            tagged.put(0, (byte) (tagged.get(0) ^ 1));
            guestEndpoint.send(tagged, host);
            send(guestLink, "turn 2", host);

            ByteBuffer buffer = ByteBuffer.allocate(hostLink.getMaximumDatagramLength() + RECEIVE_OFFSET);

            buffer.position(RECEIVE_OFFSET);

            Assertions.assertEquals(guestEndpoint.getLocalAddress(), hostLink.receive(buffer));
            Assertions.assertEquals("turn 2", new String(buffer.array(), RECEIVE_OFFSET, buffer.position() - RECEIVE_OFFSET, StandardCharsets.UTF_8),
                                    "the changed first turn is dropped, the next datagram lands at the same position");
            Assertions.assertEquals(1, hostLink.getDroppedCount());
        }
    }

    @Test
    void receive_should_drop_a_datagram_tagged_for_another_port() throws IOException {
        InMemoryDatagramNetwork network = new InMemoryDatagramNetwork();
        byte[] roomKey = AuthenticatedDatagramLink.createKey();
        DatagramEndpoint hostEndpoint = network.open();
        DatagramEndpoint guestEndpoint = network.open();
        InetSocketAddress host = hostEndpoint.getLocalAddress();

        try (AuthenticatedDatagramLink<InetSocketAddress> hostLink = new AuthenticatedDatagramLink<>(hostEndpoint, roomKey, GameNetwork.MESSAGE_PORT);
             AuthenticatedDatagramLink<InetSocketAddress> gameLink = new AuthenticatedDatagramLink<>(guestEndpoint, roomKey, GameNetwork.GAME_PORT);
             AuthenticatedDatagramLink<InetSocketAddress> messageLink = new AuthenticatedDatagramLink<>(guestEndpoint, roomKey,
                                                                                                        GameNetwork.MESSAGE_PORT);
             AuthenticatedDatagramLink<InetSocketAddress> keyLink = new AuthenticatedDatagramLink<>(guestEndpoint, roomKey)) {
            send(gameLink, "departure", host);
            send(keyLink, "untied", host);
            send(messageLink, "chat", host);

            Assertions.assertEquals("chat", receive(hostLink), "the game port's and the plain key's datagrams are dropped");
            Assertions.assertEquals(2, hostLink.getDroppedCount());
        }
    }

    @Test
    void constructor_should_refuse_a_key_of_another_length_or_a_port_out_of_range() {
        InMemoryDatagramNetwork network = new InMemoryDatagramNetwork();
        byte[] roomKey = AuthenticatedDatagramLink.createKey();

        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new AuthenticatedDatagramLink<>(network.open(), new byte[AuthenticatedDatagramLink.KEY_LENGTH - 1]));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new AuthenticatedDatagramLink<>(network.open(), new byte[AuthenticatedDatagramLink.KEY_LENGTH - 1],
                                                                      GameNetwork.GAME_PORT));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new AuthenticatedDatagramLink<>(network.open(), roomKey, DatagramPorts.MAXIMUM_PORT + 1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new AuthenticatedDatagramLink<>(network.open(), roomKey, -1));
    }
}
