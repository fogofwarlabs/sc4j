package org.fogofwarlabs.sc4j.net.udp;

import org.fogofwarlabs.sc4j.net.LocalInterface;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.*;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Tests a {@link UdpDatagramEndpoint} on real sockets: datagrams between two endpoints, the wait for a datagram, which closing ends, and multicast on
 * a port shared with a {@link MulticastSocket} of the JDK.
 */
final class UdpDatagramEndpointTest {
    private static final @NotNull NetworkAddress LOOPBACK = NetworkAddress.ofLoopback(NetworkAddress.ANY_PORT);
    private static final @NotNull Duration WAIT = Duration.ofSeconds(10L);
    private static final @NotNull Duration SHORT_WAIT = Duration.ofMillis(20L);

    private static final @NotNull String GROUP_IP = "239.255.77.33";
    private static final int MULTICAST_LENGTH = 1400;
    private static final int PAYLOAD_SEED = 2;

    private static @NotNull UdpDatagramEndpoint open(@NotNull NetworkAddress address) throws IOException {
        return UdpDatagramEndpoint.open(new EndpointSettings.Builder(address).build());
    }

    private static byte @NotNull [] createPayload() {
        byte[] payload = new byte[MULTICAST_LENGTH];

        new Random(PAYLOAD_SEED).nextBytes(payload);

        return payload;
    }

    /**
     * Checks with a socket of the JDK whether the system lets a multicast datagram leave from an interface.
     */
    private static boolean canSendMulticast(@NotNull LocalInterface localInterface) {
        byte[] payload = createPayload();

        try (MulticastSocket socket = new MulticastSocket()) {
            socket.setNetworkInterface(localInterface.toNetworkInterface());
            socket.send(new DatagramPacket(payload, payload.length, NetworkAddress.parse(GROUP_IP, socket.getLocalPort()).toSocketAddress()));

            return true;
        } catch (IOException exception) {
            return false;
        }
    }

    @Test
    void a_datagram_should_arrive_with_the_address_of_its_sender() throws IOException {
        try (UdpDatagramEndpoint first = open(LOOPBACK);
             UdpDatagramEndpoint second = open(LOOPBACK)) {
            byte[] payload = {1, 2, 3};
            ByteBuffer buffer = ByteBuffer.allocate(first.getMaximumDatagramLength());

            Assertions.assertNull(second.receive(buffer));

            first.send(ByteBuffer.wrap(payload), second.getLocalAddress());

            Assertions.assertTrue(second.waitForDatagram(WAIT));
            Assertions.assertEquals(first.getLocalAddress(), second.receive(buffer));
            Assertions.assertArrayEquals(payload, Arrays.copyOf(buffer.array(), buffer.position()));
            Assertions.assertThrows(IOException.class,
                                    () -> first.send(ByteBuffer.allocate(first.getMaximumDatagramLength() + 1), second.getLocalAddress()));
        }
    }

    @Test
    void open_should_refuse_a_port_in_use_and_an_ipv6_address() throws IOException {
        try (UdpDatagramEndpoint endpoint = open(LOOPBACK)) {
            NetworkAddress used = endpoint.getLocalAddress();

            Assertions.assertThrows(BindException.class, () -> open(used));
        }

        Assertions.assertThrows(IllegalArgumentException.class, () -> open(NetworkAddress.parse("::1", NetworkAddress.ANY_PORT)));
    }

    @Test
    void send_should_refuse_an_ipv6_address() throws IOException {
        try (UdpDatagramEndpoint endpoint = open(LOOPBACK)) {
            Assertions.assertThrows(IOException.class, () -> endpoint.send(ByteBuffer.allocate(1), NetworkAddress.parse("::1", 6112)));
        }
    }

    @Test
    void wait_for_datagram_should_end_when_the_time_passed() throws IOException {
        try (UdpDatagramEndpoint endpoint = open(LOOPBACK)) {
            Assertions.assertFalse(endpoint.waitForDatagram(Duration.ZERO));
            Assertions.assertFalse(endpoint.waitForDatagram(SHORT_WAIT));

            endpoint.send(ByteBuffer.allocate(1), endpoint.getLocalAddress());

            Assertions.assertTrue(endpoint.waitForDatagram(WAIT));
            Assertions.assertTrue(endpoint.waitForDatagram(Duration.ZERO), "the datagram still waits");

            endpoint.receive(ByteBuffer.allocate(1));

            Assertions.assertFalse(endpoint.waitForDatagram(Duration.ZERO));
        }
    }

    @Test
    void close_should_end_a_wait_of_another_thread() throws Exception {
        UdpDatagramEndpoint endpoint = open(LOOPBACK);
        CountDownLatch started = new CountDownLatch(1);
        CompletableFuture<Void> ended = new CompletableFuture<>();
        Thread waiting = Thread.ofPlatform().daemon().start(() -> {
            started.countDown();

            Assertions.assertThrows(IOException.class, () -> endpoint.waitForDatagram(Duration.ofDays(1L)));

            ended.complete(null);
        });

        Assertions.assertTrue(started.await(WAIT.toMillis(), TimeUnit.MILLISECONDS));

        endpoint.close();
        endpoint.close();

        ended.get(WAIT.toMillis(), TimeUnit.MILLISECONDS);
        waiting.join();

        Assertions.assertThrows(IOException.class, endpoint::getLocalAddress);
        Assertions.assertThrows(IOException.class, () -> endpoint.waitForDatagram(Duration.ZERO));
    }

    @Test
    void multicast_should_work_beside_a_socket_of_the_jdk_on_the_same_port() throws IOException {
        List<LocalInterface> interfaces = LocalInterface.findAll().stream()
                                                        .filter(localInterface -> !localInterface.isLoopback() && localInterface.isMulticast())
                                                        .filter(UdpDatagramEndpointTest::canSendMulticast)
                                                        .toList();

        Assumptions.assumeFalse(interfaces.isEmpty(), "this machine sends no multicast datagrams");

        LocalInterface localInterface = interfaces.getFirst();
        NetworkInterface jdkInterface = localInterface.toNetworkInterface();
        EndpointSettings settings = new EndpointSettings.Builder(NetworkAddress.ofEveryInterface(NetworkAddress.ANY_PORT))
                .setMaximumDatagramLength(MULTICAST_LENGTH)
                .setPortShared(true)
                .build();
        byte[] payload = createPayload();

        try (UdpDatagramEndpoint endpoint = UdpDatagramEndpoint.open(settings);
             MulticastSocket socket = new MulticastSocket(null)) {
            int port = endpoint.getLocalAddress().getPort();
            NetworkAddress group = NetworkAddress.parse(GROUP_IP, port);
            NetworkAddress sender = localInterface.getAddresses().getFirst().withPort(port);
            DatagramPacket packet = new DatagramPacket(new byte[MULTICAST_LENGTH], MULTICAST_LENGTH);
            ByteBuffer buffer = ByteBuffer.allocate(MULTICAST_LENGTH);

            socket.setReuseAddress(true);
            socket.bind(new InetSocketAddress(port));
            socket.setNetworkInterface(jdkInterface);
            socket.setSoTimeout((int) WAIT.toMillis());
            socket.joinGroup(group.toSocketAddress(), jdkInterface);
            endpoint.join(group, localInterface);
            endpoint.join(group, localInterface);

            endpoint.send(ByteBuffer.wrap(payload), group, localInterface);
            socket.receive(packet);

            Assertions.assertArrayEquals(payload, Arrays.copyOf(packet.getData(), packet.getLength()));
            Assertions.assertEquals(sender, NetworkAddress.of((InetSocketAddress) packet.getSocketAddress()));
            Assertions.assertTrue(endpoint.waitForDatagram(WAIT), "the endpoint receives its own datagram");
            Assertions.assertEquals(sender, endpoint.receive(buffer.clear()));

            socket.send(new DatagramPacket(payload, payload.length, group.toSocketAddress()));

            Assertions.assertTrue(endpoint.waitForDatagram(WAIT));
            Assertions.assertEquals(sender, endpoint.receive(buffer.clear()));
            Assertions.assertArrayEquals(payload, buffer.array());

            endpoint.leave(group, localInterface);
            endpoint.leave(group, localInterface);
        }
    }
}
