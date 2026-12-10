package org.fogofwarlabs.sc4j.engine.net.game;

import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.net.transport.PeerRoute;
import org.fogofwarlabs.sc4j.net.DelayedDatagramLink;
import org.fogofwarlabs.sc4j.net.InMemoryDatagramNetwork;
import org.fogofwarlabs.sc4j.net.LinkConditions;
import org.fogofwarlabs.sc4j.net.test.ManualNetworkClock;
import org.fogofwarlabs.sc4j.net.udp.DatagramEndpoint;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests the reliable messages of three participants over an in-memory network: messages reach the chosen participants once and in order
 * through loss and jitter, each on its channel; a participant that leaves departs at the others and its departure completes; a removed
 * participant is told and receives nothing more; a participant that stays silent is never dropped and receives its messages once it polls.
 */
final class PeerMessagesTest {
    private static final long LINK_SEED = 0x5eedL;
    private static final long LATENCY_MILLIS = 5L;
    private static final long JITTER_MILLIS = 30L;
    private static final int LOSS_PERCENT = 20;

    private static final long ROUND_MILLIS = 5L;
    private static final int ROUND_LIMIT = 20_000;

    private static final int PARTICIPANT_COUNT = 3;
    private static final int MESSAGE_COUNT = 40;
    private static final int CHAT_CHANNEL = PeerMessages.FIRST_GAME_CHANNEL;
    private static final int NOTICE_CHANNEL = PeerMessages.FIRST_GAME_CHANNEL + 1;
    private static final long SILENT_MILLIS = 60_000L;
    private static final int UNKNOWN_PEER_NUMBER = 9;

    /**
     * Tests a condition of the polled messages.
     */
    @FunctionalInterface
    private interface Condition {
        boolean isMet();
    }

    private static @NotNull List<byte @NotNull []> receiveAll(@NotNull PeerMessages<?> messages, int channel, @NotNull LockstepPeer sender) {
        List<byte[]> received = new ArrayList<>();

        for (PeerMessage message = messages.receive(channel); message != null; message = messages.receive(channel)) {
            Assertions.assertSame(sender, message.getSender());
            Assertions.assertEquals(channel, message.getChannel());

            received.add(message.getBytes());
        }

        return received;
    }


    private final @NotNull InMemoryDatagramNetwork network;
    private final @NotNull ManualNetworkClock clock;

    private final @NotNull List<@NotNull PeerMessages<InetSocketAddress>> machines;

    PeerMessagesTest() {
        this.network = new InMemoryDatagramNetwork();
        this.clock   = new ManualNetworkClock();

        this.machines = new ArrayList<>();
    }

    @AfterEach
    void closeMachines() throws IOException {
        for (PeerMessages<InetSocketAddress> machine : this.machines) {
            machine.close();
        }
    }

    @Test
    void messages_reach_the_chosen_participants_once_and_in_order_through_loss() throws IOException {
        this.openMachines(LOSS_PERCENT);

        PeerMessages<InetSocketAddress> first = this.machines.get(0);
        PeerMessages<InetSocketAddress> second = this.machines.get(1);
        PeerMessages<InetSocketAddress> third = this.machines.get(2);
        List<byte[]> secondChat = new ArrayList<>();
        List<byte[]> thirdChat = new ArrayList<>();
        List<byte[]> secondNotices = new ArrayList<>();
        List<byte[]> thirdNotices = new ArrayList<>();

        for (int index = 0; index < MESSAGE_COUNT; index++) {
            first.send(CHAT_CHANNEL, new byte[]{(byte) index}, List.of(second.getLocalPeer(), first.getLocalPeer(), second.getLocalPeer()));
        }

        first.sendToAll(NOTICE_CHANNEL, new byte[]{1, 2, 3});
        this.pollUntil(() -> {
            secondChat.addAll(receiveAll(second, CHAT_CHANNEL, first.getLocalPeer()));
            thirdChat.addAll(receiveAll(third, CHAT_CHANNEL, first.getLocalPeer()));
            secondNotices.addAll(receiveAll(second, NOTICE_CHANNEL, first.getLocalPeer()));
            thirdNotices.addAll(receiveAll(third, NOTICE_CHANNEL, first.getLocalPeer()));

            return secondChat.size() == MESSAGE_COUNT && secondNotices.size() == 1 && thirdNotices.size() == 1;
        });

        for (int index = 0; index < MESSAGE_COUNT; index++) {
            Assertions.assertArrayEquals(new byte[]{(byte) index}, secondChat.get(index), "message " + index);
        }

        Assertions.assertTrue(thirdChat.isEmpty(), "a participant that was not chosen receives nothing");
        Assertions.assertArrayEquals(new byte[]{1, 2, 3}, thirdNotices.getFirst());
        Assertions.assertNull(first.receive(CHAT_CHANNEL), "the sender receives none of its own messages");
        Assertions.assertEquals(List.of(first.getLocalPeer(), second.getLocalPeer(), third.getLocalPeer()), first.getPeers());
    }

    @Test
    void a_participant_that_leaves_departs_at_the_others_and_its_departure_completes() throws IOException {
        this.openMachines(LOSS_PERCENT);

        PeerMessages<InetSocketAddress> first = this.machines.get(0);
        PeerMessages<InetSocketAddress> second = this.machines.get(1);
        PeerMessages<InetSocketAddress> third = this.machines.get(2);

        third.sendToAll(CHAT_CHANNEL, new byte[]{7});
        third.leave();

        Assertions.assertTrue(third.isLeft());
        Assertions.assertTrue(third.isDeparted(third.getLocalPeer()));
        Assertions.assertThrows(IllegalStateException.class, () -> third.sendToAll(CHAT_CHANNEL, new byte[]{8}));

        this.pollUntil(() -> first.isDeparted(third.getLocalPeer()) && second.isDeparted(third.getLocalPeer()) && third.isDepartureComplete());

        Assertions.assertArrayEquals(new byte[]{7}, receiveAll(first, CHAT_CHANNEL, third.getLocalPeer()).getFirst(),
                                     "the messages before the leave arrive");
        Assertions.assertFalse(first.isDeparted(second.getLocalPeer()));

        first.send(CHAT_CHANNEL, new byte[]{9}, List.of(third.getLocalPeer()));
    }

    @Test
    void a_removed_participant_is_told_and_receives_nothing_more() throws IOException {
        this.openMachines(LOSS_PERCENT);

        PeerMessages<InetSocketAddress> first = this.machines.get(0);
        PeerMessages<InetSocketAddress> second = this.machines.get(1);
        PeerMessages<InetSocketAddress> third = this.machines.get(2);

        first.removePeer(second.getLocalPeer());

        Assertions.assertTrue(first.isDeparted(second.getLocalPeer()));

        this.pollUntil(() -> second.isDeparted(first.getLocalPeer()));

        List<byte[]> thirdChat = new ArrayList<>();
        List<byte[]> thirdNotices = new ArrayList<>();

        first.sendToAll(CHAT_CHANNEL, new byte[]{1});
        second.sendToAll(NOTICE_CHANNEL, new byte[]{2});
        this.pollUntil(() -> {
            thirdChat.addAll(receiveAll(third, CHAT_CHANNEL, first.getLocalPeer()));
            thirdNotices.addAll(receiveAll(third, NOTICE_CHANNEL, second.getLocalPeer()));

            return !thirdChat.isEmpty() && !thirdNotices.isEmpty();
        });

        for (int round = 0; round < ROUND_LIMIT / 10; round++) {
            this.pollAll();
        }

        Assertions.assertNull(second.receive(CHAT_CHANNEL), "a removed participant receives nothing more");
        Assertions.assertNull(first.receive(NOTICE_CHANNEL), "nothing more arrives of a removed participant");
        Assertions.assertFalse(third.isDeparted(second.getLocalPeer()), "only the removing machine drops the participant");
    }

    @Test
    void a_silent_participant_is_never_dropped_and_receives_once_it_polls() throws IOException {
        this.openMachines(LOSS_PERCENT);

        PeerMessages<InetSocketAddress> first = this.machines.get(0);
        PeerMessages<InetSocketAddress> second = this.machines.get(1);
        PeerMessages<InetSocketAddress> third = this.machines.get(2);

        first.send(CHAT_CHANNEL, new byte[]{5}, List.of(third.getLocalPeer()));

        for (long elapsed = 0; elapsed < SILENT_MILLIS; elapsed += ROUND_MILLIS) {
            first.poll();
            second.poll();
            this.clock.advance(ROUND_MILLIS);
        }

        Assertions.assertFalse(first.isDeparted(third.getLocalPeer()), "the messages never drop a participant themselves");
        Assertions.assertFalse(second.isDeparted(third.getLocalPeer()));

        List<byte[]> received = new ArrayList<>();

        this.pollUntil(() -> {
            received.addAll(receiveAll(third, CHAT_CHANNEL, first.getLocalPeer()));

            return !received.isEmpty();
        });

        Assertions.assertArrayEquals(new byte[]{5}, received.getFirst());
    }

    @Test
    void the_messages_refuse_an_unknown_participant_channel_or_message_length() throws IOException {
        this.openMachines(0);

        PeerMessages<InetSocketAddress> first = this.machines.get(0);
        LockstepPeer stranger = new LockstepPeer(UNKNOWN_PEER_NUMBER);

        Assertions.assertThrows(IllegalArgumentException.class, () -> first.send(CHAT_CHANNEL, new byte[1], List.of(stranger)));
        Assertions.assertThrows(IllegalArgumentException.class, () -> first.sendToAll(PeerMessages.MAXIMUM_CHANNEL + 1, new byte[1]));
        Assertions.assertThrows(IllegalArgumentException.class, () -> first.sendToAll(-1, new byte[1]));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> first.sendToAll(CHAT_CHANNEL, new byte[PeerMessages.MAXIMUM_MESSAGE_LENGTH + 1]));
        Assertions.assertThrows(IllegalArgumentException.class, () -> first.removePeer(first.getLocalPeer()));
        Assertions.assertThrows(IllegalArgumentException.class, () -> first.isDeparted(stranger));

        DatagramEndpoint endpoint = this.network.open();
        List<PeerRoute<InetSocketAddress>> routes = List.of(new PeerRoute<>(first.getLocalPeer(), endpoint.getLocalAddress()));
        List<PeerRoute<InetSocketAddress>> sharedRoutes = List.of(new PeerRoute<>(first.getLocalPeer(), endpoint.getLocalAddress()),
                                                                  new PeerRoute<>(stranger, endpoint.getLocalAddress()));

        Assertions.assertThrows(IllegalArgumentException.class, () -> new PeerMessages<>(endpoint, this.clock, routes, stranger));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new PeerMessages<>(endpoint, this.clock, sharedRoutes, first.getLocalPeer()),
                                "two participants share an address");

        endpoint.close();
        first.close();

        Assertions.assertThrows(IllegalStateException.class, first::poll);
    }

    private void openMachines(int lossPercent) throws IOException {
        List<DatagramEndpoint> endpoints = new ArrayList<>();
        List<PeerRoute<InetSocketAddress>> routes = new ArrayList<>();

        for (int index = 0; index < PARTICIPANT_COUNT; index++) {
            DatagramEndpoint endpoint = this.network.open();

            endpoints.add(endpoint);
            routes.add(new PeerRoute<>(new LockstepPeer(index), endpoint.getLocalAddress()));
        }

        for (int index = 0; index < PARTICIPANT_COUNT; index++) {
            DelayedDatagramLink<InetSocketAddress> link = new DelayedDatagramLink<>(endpoints.get(index), this.clock, LINK_SEED + index,
                                                                                    new LinkConditions(LATENCY_MILLIS, JITTER_MILLIS, lossPercent));

            this.machines.add(new PeerMessages<>(link, this.clock, routes, routes.get(index).getPeer()));
        }
    }

    private void pollAll() throws IOException {
        for (PeerMessages<InetSocketAddress> machine : this.machines) {
            machine.poll();
        }

        this.clock.advance(ROUND_MILLIS);
    }

    private void pollUntil(@NotNull Condition condition) throws IOException {
        for (int round = 0; round < ROUND_LIMIT && !condition.isMet(); round++) {
            this.pollAll();
        }

        Assertions.assertTrue(condition.isMet(), "the machines did not get there in time");
    }
}
