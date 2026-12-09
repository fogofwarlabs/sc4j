package org.fogofwarlabs.sc4j.net;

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

/**
 * Tests the links of the in-memory datagram network: each direction between two endpoints delays its datagrams by its own latency, jitter
 * reorders them, loss loses a share and a broken link all of them, the same seed repeats the same arrivals whatever the other links carry, and
 * a network without a clock delivers at once and refuses a delay.
 */
final class InMemoryDatagramNetworkTest {
    private static final long SEED = 20261209L;

    private static final long SHORT_LATENCY_MILLIS = 30L;
    private static final long LONG_LATENCY_MILLIS = 70L;
    private static final long JITTER_MILLIS = 40L;
    private static final int LOSS_PERCENT = 25;

    private static final int DATAGRAM_COUNT = 200;
    private static final long STEP_MILLIS = 1L;

    private static void send(@NotNull DatagramEndpoint source, int value, @NotNull DatagramEndpoint target) throws IOException {
        source.send(ByteBuffer.allocate(Integer.BYTES).putInt(0, value), target.getLocalAddress());
    }

    /**
     * Receives every datagram that arrived at an endpoint, as the values sent.
     */
    private static @NotNull List<@NotNull Integer> receiveAll(@NotNull DatagramEndpoint endpoint) throws IOException {
        List<Integer> values = new ArrayList<>();
        ByteBuffer buffer = ByteBuffer.allocate(Integer.BYTES);
        InetSocketAddress source = endpoint.receive(buffer);

        while (source != null) {
            values.add(buffer.getInt(0));
            buffer.clear();
            source = endpoint.receive(buffer);
        }

        return values;
    }

    /**
     * Sends numbered datagrams from one endpoint to another over a link with jitter and loss, one every step, and returns them in the order they
     * arrived; the source sends as many datagrams to a third endpoint in between if asked to.
     */
    private static @NotNull List<@NotNull Integer> sendOverJitter(boolean busy) throws IOException {
        ManualNetworkClock clock = new ManualNetworkClock();
        InMemoryDatagramNetwork network = new InMemoryDatagramNetwork(clock, SEED);
        DatagramEndpoint source = network.open();
        DatagramEndpoint target = network.open();
        DatagramEndpoint other = network.open();
        List<Integer> arrived = new ArrayList<>();

        network.setConditions(source, target, new LinkConditions(SHORT_LATENCY_MILLIS, JITTER_MILLIS, LOSS_PERCENT));
        network.setConditions(source, other, new LinkConditions(SHORT_LATENCY_MILLIS, JITTER_MILLIS, LOSS_PERCENT));

        for (int value = 0; value < DATAGRAM_COUNT; value++) {
            send(source, value, target);

            if (busy) {
                send(source, value, other);
            }

            clock.advance(STEP_MILLIS);
            arrived.addAll(receiveAll(target));
        }

        clock.advance(SHORT_LATENCY_MILLIS + JITTER_MILLIS);
        arrived.addAll(receiveAll(target));

        return arrived;
    }

    @Test
    void set_conditions_should_delay_each_direction_by_its_own_latency() throws IOException {
        ManualNetworkClock clock = new ManualNetworkClock();
        InMemoryDatagramNetwork network = new InMemoryDatagramNetwork(clock, SEED);
        DatagramEndpoint first = network.open();
        DatagramEndpoint second = network.open();

        network.setConditions(first, second, new LinkConditions(SHORT_LATENCY_MILLIS, 0L, 0));
        network.setConditions(second, first, new LinkConditions(LONG_LATENCY_MILLIS, 0L, 0));
        send(first, 1, second);
        send(second, 2, first);
        clock.advance(SHORT_LATENCY_MILLIS - 1L);

        Assertions.assertEquals(List.of(), receiveAll(second));

        clock.advance(1L);

        Assertions.assertEquals(List.of(1), receiveAll(second));
        Assertions.assertEquals(List.of(), receiveAll(first));

        clock.advance(LONG_LATENCY_MILLIS - SHORT_LATENCY_MILLIS);

        Assertions.assertEquals(List.of(2), receiveAll(first));
        Assertions.assertEquals(LinkConditions.NONE, network.getConditions(first, network.open()));
    }

    @Test
    void jitter_and_loss_reorder_and_lose_datagrams_the_same_way_for_the_same_seed() throws IOException {
        List<Integer> arrived = sendOverJitter(false);
        List<Integer> sorted = new ArrayList<>(arrived);

        sorted.sort(Integer::compare);

        Assertions.assertNotEquals(sorted, arrived, "jitter reorders the datagrams");
        Assertions.assertTrue(arrived.size() < DATAGRAM_COUNT, "the link loses datagrams");
        Assertions.assertTrue(arrived.size() > DATAGRAM_COUNT / 2, "the link loses a share of them");
        Assertions.assertEquals(arrived, sendOverJitter(false), "the same seed repeats the same arrivals");
        Assertions.assertEquals(arrived, sendOverJitter(true), "the traffic on another link does not change the arrivals");
    }

    @Test
    void broken_link_loses_every_datagram_of_its_direction_only() throws IOException {
        InMemoryDatagramNetwork network = new InMemoryDatagramNetwork();
        DatagramEndpoint first = network.open();
        DatagramEndpoint second = network.open();

        network.setConditions(first, second, LinkConditions.BROKEN);
        send(first, 1, second);
        send(second, 2, first);

        Assertions.assertEquals(List.of(), receiveAll(second));
        Assertions.assertEquals(List.of(2), receiveAll(first));
        Assertions.assertEquals(1, network.getLostCount());
    }

    @Test
    void set_conditions_should_refuse_a_delay_when_the_network_has_no_clock() {
        InMemoryDatagramNetwork network = new InMemoryDatagramNetwork();
        DatagramEndpoint first = network.open();
        DatagramEndpoint second = network.open();
        DatagramEndpoint foreign = new InMemoryDatagramNetwork().open();
        LinkConditions delayed = new LinkConditions(SHORT_LATENCY_MILLIS, 0L, 0);

        Assertions.assertThrows(IllegalStateException.class, () -> network.setConditions(first, second, delayed));
        Assertions.assertThrows(IllegalArgumentException.class, () -> network.setConditions(first, foreign, LinkConditions.NONE));
    }
}
