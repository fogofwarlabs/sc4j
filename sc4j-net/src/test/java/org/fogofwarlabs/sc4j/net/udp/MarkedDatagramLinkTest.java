package org.fogofwarlabs.sc4j.net.udp;

import org.fogofwarlabs.sc4j.net.InMemoryDatagramNetwork;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Tests that a {@link MarkedDatagramLink} puts its mark in front of every datagram and passes on only the datagrams that start with it.
 */
final class MarkedDatagramLinkTest {
    private static final byte @NotNull [] MARK = {(byte) 0x9C, 0x5C, (byte) 0xF9, 1};
    private static final int BUFFER_LENGTH = 4096;

    private static byte @NotNull [] text(@NotNull String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }

    private static byte @NotNull [] mark(@NotNull String text) {
        byte[] payload = text(text);

        return ByteBuffer.allocate(MARK.length + payload.length).put(MARK).put(payload).array();
    }

    private static byte @NotNull [] getWritten(@NotNull ByteBuffer buffer) {
        return Arrays.copyOf(buffer.array(), buffer.position());
    }

    private final @NotNull DatagramEndpoint plain;
    private final @NotNull DatagramEndpoint carrier;
    private final @NotNull MarkedDatagramLink<NetworkAddress> link;

    MarkedDatagramLinkTest() {
        InMemoryDatagramNetwork network = new InMemoryDatagramNetwork();

        this.plain   = network.open();
        this.carrier = network.open();
        this.link    = new MarkedDatagramLink<>(this.carrier);
    }

    @Test
    void send_should_put_the_mark_in_front() throws IOException {
        ByteBuffer buffer = ByteBuffer.allocate(BUFFER_LENGTH);

        this.link.send(ByteBuffer.wrap(text("hello")), this.plain.getLocalAddress());

        Assertions.assertEquals(this.carrier.getLocalAddress(), this.plain.receive(buffer));
        Assertions.assertArrayEquals(mark("hello"), getWritten(buffer));
    }

    @Test
    void the_longest_datagram_should_be_shorter_by_the_mark() throws IOException {
        int length = this.link.getMaximumDatagramLength();
        ByteBuffer buffer = ByteBuffer.allocate(BUFFER_LENGTH);

        this.link.send(ByteBuffer.allocate(length), this.plain.getLocalAddress());
        this.plain.receive(buffer);

        Assertions.assertEquals(this.carrier.getMaximumDatagramLength(), buffer.position());
        Assertions.assertThrows(IOException.class, () -> this.link.send(ByteBuffer.allocate(length + 1), this.plain.getLocalAddress()));
    }

    @Test
    void receive_should_drop_the_datagrams_without_the_mark() throws IOException {
        NetworkAddress target = this.carrier.getLocalAddress();
        byte[] otherVersion = mark("newer");
        ByteBuffer buffer = ByteBuffer.allocate(BUFFER_LENGTH);

        otherVersion[MARK.length - 1]++;

        for (byte[] datagram : new byte[][]{text("hello"), {MARK[0]}, {}, otherVersion, mark("ok")}) {
            this.plain.send(ByteBuffer.wrap(datagram), target);
        }

        Assertions.assertEquals(this.plain.getLocalAddress(), this.link.receive(buffer));
        Assertions.assertArrayEquals(text("ok"), getWritten(buffer));
        Assertions.assertNull(this.link.receive(buffer));
    }

    @Test
    void receive_should_write_from_the_position_of_the_buffer_and_cut_a_longer_datagram() throws IOException {
        ByteBuffer buffer = ByteBuffer.allocate(4).put((byte) '-');

        this.plain.send(ByteBuffer.wrap(mark("hello")), this.carrier.getLocalAddress());

        Assertions.assertNotNull(this.link.receive(buffer));
        Assertions.assertArrayEquals(text("-hel"), getWritten(buffer));
    }
}
