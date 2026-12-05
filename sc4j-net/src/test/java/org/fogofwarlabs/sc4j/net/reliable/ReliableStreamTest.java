package org.fogofwarlabs.sc4j.net.reliable;

import org.fogofwarlabs.sc4j.net.DelayedDatagramLink;
import org.fogofwarlabs.sc4j.net.InMemoryDatagramNetwork;
import org.fogofwarlabs.sc4j.net.test.ManualNetworkClock;
import org.fogofwarlabs.sc4j.net.udp.DatagramEndpoint;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Tests the reliable stream on its port over an in-memory network: framed messages, one of them longer than many datagrams, arrive whole and in
 * order through loss, jitter and reordering; a remote end opens a stream only with its first data segment; closing a stream tells the other
 * end; a stream to a silent remote end fails after its timeout.
 */
final class ReliableStreamTest {
    private static final long LINK_SEED = 0x5eedL;
    private static final long LATENCY_MILLIS = 5L;
    private static final long JITTER_MILLIS = 30L;
    private static final int LOSS_PERCENT = 20;

    private static final long ROUND_MILLIS = 5L;
    private static final int ROUND_LIMIT = 20_000;

    private static final int MESSAGE_COUNT = 60;
    private static final int LONG_MESSAGE_LENGTH = 20_000;
    private static final int MAXIMUM_MESSAGE_LENGTH = 1 << 16;

    private static final int UNKNOWN_SEGMENT_TYPE = 9;

    /**
     * Tests a condition of the polled ports.
     */
    @FunctionalInterface
    private interface Condition {
        boolean isMet() throws IOException;
    }

    private static void pollUntil(@NotNull ManualNetworkClock clock, @NotNull Condition condition, @NotNull ReliablePort<?> @NotNull ... ports) throws IOException {
        for (int round = 0; round < ROUND_LIMIT && !condition.isMet(); round++) {
            clock.advance(ROUND_MILLIS);

            for (ReliablePort<?> port : ports) {
                port.poll();
            }
        }

        Assertions.assertTrue(condition.isMet(), "the ports did not get there in time");
    }

    private static @NotNull List<byte @NotNull []> createMessages() {
        Random random = new Random(LINK_SEED);
        List<byte[]> messages = new ArrayList<>();

        for (int index = 0; index < MESSAGE_COUNT; index++) {
            byte[] message = new byte[index == MESSAGE_COUNT / 2 ? LONG_MESSAGE_LENGTH : random.nextInt(index + 1) * 7];

            random.nextBytes(message);
            messages.add(message);
        }

        return messages;
    }


    private final @NotNull InMemoryDatagramNetwork network;
    private final @NotNull ManualNetworkClock clock;

    ReliableStreamTest() {
        this.network = new InMemoryDatagramNetwork();
        this.clock   = new ManualNetworkClock();
    }

    @Test
    void framed_messages_arrive_whole_and_in_order_through_loss_and_reordering() throws IOException {
        DatagramEndpoint clientEndpoint = this.network.open();
        DatagramEndpoint serverEndpoint = this.network.open();
        ReliablePort<InetSocketAddress> client = this.openLossyPort(clientEndpoint, 0, false);
        ReliablePort<InetSocketAddress> server = this.openLossyPort(serverEndpoint, 1, true);
        ReliableStream<InetSocketAddress> stream = client.connect(serverEndpoint.getLocalAddress());
        MessageFraming writer = new MessageFraming(MAXIMUM_MESSAGE_LENGTH);
        MessageFraming reader = new MessageFraming(MAXIMUM_MESSAGE_LENGTH);
        List<byte[]> messages = createMessages();
        List<byte[]> received = new ArrayList<>();
        List<ReliableStream<InetSocketAddress>> accepted = new ArrayList<>();

        for (byte[] message : messages) {
            writer.write(stream, message);
        }

        pollUntil(this.clock, () -> {
            ReliableStream<InetSocketAddress> opened = server.accept();

            if (opened != null) {
                accepted.add(opened);
            }

            for (ReliableStream<InetSocketAddress> remote : accepted) {
                byte[] message = reader.read(remote);

                while (message != null) {
                    received.add(message);
                    message = reader.read(remote);
                }
            }

            return received.size() == messages.size() && stream.isFlushed();
        }, client, server);

        Assertions.assertEquals(1, accepted.size(), "one stream per remote end");
        Assertions.assertEquals(clientEndpoint.getLocalAddress(), accepted.getFirst().getRemote());

        for (int index = 0; index < messages.size(); index++) {
            Assertions.assertArrayEquals(messages.get(index), received.get(index), "message " + index);
        }

        Assertions.assertTrue(stream.getRoundTrip().isMeasured(), "the acknowledgements measure the round trip");
    }

    @Test
    void accept_should_open_a_stream_only_for_the_first_data_segment_and_close_should_reach_the_other_end() throws IOException {
        DatagramEndpoint clientEndpoint = this.network.open();
        DatagramEndpoint serverEndpoint = this.network.open();
        ReliablePort<InetSocketAddress> client = new ReliablePort<>(clientEndpoint, this.clock, false);
        ReliablePort<InetSocketAddress> server = new ReliablePort<>(serverEndpoint, this.clock, true);
        ByteBuffer foreign = ByteBuffer.allocate(ReliableStream.HEADER_LENGTH).put((byte) UNKNOWN_SEGMENT_TYPE).putInt(0).flip();

        clientEndpoint.send(foreign, serverEndpoint.getLocalAddress());
        server.poll();

        Assertions.assertNull(server.accept(), "only a first data segment opens a stream");

        ReliableStream<InetSocketAddress> stream = client.connect(serverEndpoint.getLocalAddress());
        MessageFraming framing = new MessageFraming(MAXIMUM_MESSAGE_LENGTH);
        List<ReliableStream<InetSocketAddress>> accepted = new ArrayList<>();

        framing.write(stream, new byte[]{1, 2, 3});
        pollUntil(this.clock, () -> {
            ReliableStream<InetSocketAddress> opened = server.accept();

            if (opened != null) {
                accepted.add(opened);
            }

            return !accepted.isEmpty() && stream.isFlushed();
        }, client, server);

        Assertions.assertThrows(IllegalStateException.class, () -> client.connect(serverEndpoint.getLocalAddress()),
                                "one open stream per remote end");

        stream.close();
        pollUntil(this.clock, () -> accepted.getFirst().isClosedByPeer(), client, server);

        Assertions.assertTrue(stream.isClosed());
        Assertions.assertArrayEquals(new byte[]{1, 2, 3}, new MessageFraming(MAXIMUM_MESSAGE_LENGTH).read(accepted.getFirst()),
                                     "the bytes that arrived before the close stay readable");
    }

    @Test
    void flush_should_fail_a_stream_whose_remote_end_stays_silent_for_the_timeout() throws IOException {
        DatagramEndpoint clientEndpoint = this.network.open();
        DatagramEndpoint silentEndpoint = this.network.open();
        ReliablePort<InetSocketAddress> client = new ReliablePort<>(clientEndpoint, this.clock, false);
        ReliableStream<InetSocketAddress> stream = client.connect(silentEndpoint.getLocalAddress());

        new MessageFraming(MAXIMUM_MESSAGE_LENGTH).write(stream, new byte[]{7});
        client.poll();
        this.clock.advance(ReliableStream.TIMEOUT_MILLIS - 1L);
        client.poll();

        Assertions.assertFalse(stream.isFailed());

        this.clock.advance(1L);
        client.poll();

        Assertions.assertTrue(stream.isFailed());
        Assertions.assertTrue(stream.isClosed());
        Assertions.assertFalse(stream.isClosedByPeer());
    }

    private @NotNull ReliablePort<InetSocketAddress> openLossyPort(@NotNull DatagramEndpoint endpoint, int seedOffset, boolean accepting) {
        return new ReliablePort<>(new DelayedDatagramLink<>(endpoint, this.clock, LINK_SEED + seedOffset,
                                                            LATENCY_MILLIS, JITTER_MILLIS, LOSS_PERCENT),
                                  this.clock, accepting);
    }
}
