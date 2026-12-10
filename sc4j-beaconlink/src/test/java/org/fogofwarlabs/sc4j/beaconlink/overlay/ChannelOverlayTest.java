package org.fogofwarlabs.sc4j.beaconlink.overlay;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.beaconlink.api.*;
import org.fogofwarlabs.sc4j.beaconlink.client.BeaconLinkClient;
import org.fogofwarlabs.sc4j.beaconlink.peer.PeerSocket;
import org.fogofwarlabs.sc4j.beaconlink.test.client.ClientScenario;
import org.fogofwarlabs.sc4j.beaconlink.test.nat.LoopbackNat;
import org.fogofwarlabs.sc4j.beaconlink.test.nat.NatType;
import org.fogofwarlabs.sc4j.engine.lockstep.DepartureReason;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.lockstep.PeerDeparture;
import org.fogofwarlabs.sc4j.engine.lockstep.PeerTurn;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitingTimes;
import org.fogofwarlabs.sc4j.engine.net.transport.DatagramLockstepTransport;
import org.fogofwarlabs.sc4j.engine.net.transport.PeerRoute;
import org.fogofwarlabs.sc4j.engine.net.transport.ResendDelivery;
import org.fogofwarlabs.sc4j.engine.net.transport.TransportTimeouts;
import org.fogofwarlabs.sc4j.net.DatagramLink;
import org.fogofwarlabs.sc4j.net.DatagramPorts;
import org.fogofwarlabs.sc4j.net.GameNetwork;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.fogofwarlabs.sc4j.net.PeerReachability;
import org.fogofwarlabs.sc4j.net.Reachability;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests the overlay over participant channels on 127.0.0.1 behind emulated NATs: datagrams go by participant and port, a datagram of a port
 * nobody opened or to a participant not added is dropped, a removed participant's channel closes, a kept participant whose channel was lost
 * gets a new channel while a removed or released one does not, a kept participant whose channel closed before it opened (a failed reopen, an
 * ended program) is lost and unreachable until a channel to it opens, and a game over the overlay plays on after a lost channel and releases
 * a participant once it reported its departure.
 */
final class ChannelOverlayTest {
    private static final @NotNull ParticipantIdentity IDENTITY = ClientScenario.createParticipant("1.0.0");

    private static final long CHANNEL_STEP_MILLIS = 100L;
    private static final long CONNECT_MILLIS = 20_000L;
    private static final long OUTAGE_MILLIS = 30_000L;
    private static final long RECONNECT_MILLIS = 120_000L;
    private static final long REOPEN_WAIT_MILLIS = 3 * ChannelOverlay.REOPEN_INTERVAL_MILLIS;

    private static final double ALL_LOST = 1.0;
    private static final double NONE_LOST = 0.0;

    private static final int TEST_PORT = 9;

    private static final int SESSION_ID = 0x2026_1129;
    private static final int TURNS_IN_TRANSIT = 2;
    private static final int TURNS_BEFORE_OUTAGE = 10;
    private static final int TURNS_PLAYED_ON = 10;
    private static final @NotNull DepartureReason LEAVE_REASON = DepartureReason.of(3);
    /**
     * The timing of the game's transport: its drop time lies far beyond the outage; only the overlay's new channels keep the game going.
     */
    private static final @NotNull TransportTimeouts PATIENT_TIMEOUTS = new TransportTimeouts(
            TransportTimeouts.DEFAULT_RESEND_MILLIS, new WaitingTimes(WaitingTimes.STANDARD_OVERDUE_MILLIS, 0L, 10 * RECONNECT_MILLIS)
    );

    /**
     * Holds one machine's transport of a game over the overlay: it sends turns until it leaves, counts the turn steps it received and keeps
     * the departures it took.
     */
    private static final class Machine {
        private final @NotNull DatagramLockstepTransport<LinkParticipant> transport;

        private final @NotNull List<@NotNull PeerDeparture> departures;

        private int sent;
        private int receivedSteps;
        private boolean left;

        private Machine(@NotNull DatagramLockstepTransport<LinkParticipant> transport) {
            this.transport = transport;

            this.departures = new ArrayList<>();

            this.sent          = 0;
            this.receivedSteps = 0;
            this.left          = false;
        }

        private void leave() {
            this.left = true;

            this.transport.leave(LEAVE_REASON);
        }

        private void step() {
            this.transport.poll();

            if (this.left) {
                return;
            }

            while (this.transport.getTurnsInTransit() < TURNS_IN_TRANSIT) {
                this.transport.sendTurn(new byte[]{(byte) this.sent});
                this.sent++;
            }

            List<PeerTurn> turns = this.transport.receiveTurns();

            while (turns != null) {
                this.receivedSteps++;
                turns = this.transport.receiveTurns();
            }

            this.departures.addAll(this.transport.takeDepartures());
        }
    }

    private static @NotNull String receiveText(@NotNull DatagramLink<@NotNull LinkParticipant> port, @NotNull LinkParticipant expectedSender) throws IOException {
        ByteBuffer buffer = ByteBuffer.allocate(port.getMaximumDatagramLength());
        LinkParticipant sender = port.receive(buffer);

        if (sender == null) {
            return "";
        }

        Assertions.assertEquals(expectedSender, sender, "the datagram's sender");

        return new String(buffer.array(), 0, buffer.position(), StandardCharsets.UTF_8);
    }

    private static void sendText(@NotNull DatagramLink<@NotNull LinkParticipant> port, @NotNull LinkParticipant target, @NotNull String text) throws IOException {
        port.send(ByteBuffer.wrap(text.getBytes(StandardCharsets.UTF_8)), target);
    }

    private static boolean isOpen(@NotNull BeaconLinkClient client, @NotNull BeaconLinkClient other) {
        ParticipantChannel channel = client.getOverlay().getChannel(other.getParticipant());

        return channel != null && channel.getState() == ChannelState.OPEN;
    }

    private static @NotNull ParticipantChannel requireChannel(@NotNull BeaconLinkClient client, @NotNull BeaconLinkClient other) {
        ParticipantChannel channel = client.getOverlay().getChannel(other.getParticipant());

        Assertions.assertNotNull(channel, "the overlay holds a channel to the participant");

        return channel;
    }


    private final @NotNull ClientScenario scenario;

    ChannelOverlayTest() {
        this.scenario = new ClientScenario();
    }

    @AfterEach
    void closeScenario() {
        this.scenario.close();
    }

    private @NotNull List<@NotNull BeaconLinkClient> openClients(@NotNull NatType @NotNull ... types) throws IOException {
        PeerSocket node = this.scenario.openNode(ClientScenario.createNodeConfiguration());
        List<BeaconLinkClient> clients = new ArrayList<>();

        for (NatType type : types) {
            clients.add(this.openClient(node, this.scenario.openNat(type)));
        }

        return clients;
    }

    private @NotNull BeaconLinkClient openClient(@NotNull PeerSocket node, @NotNull LoopbackNat nat) throws IOException {
        BeaconLinkClient client = this.scenario.openClient(IDENTITY, List.of(ClientScenario.listed(node)), nat.openEndpoint());

        this.scenario.await(() -> client.getObservedAddress() != null, "the client registers");

        return client;
    }

    /**
     * Adds every client to every other client's overlay and waits until every channel is open.
     */
    private void connectMesh(@NotNull List<@NotNull BeaconLinkClient> clients) throws IOException {
        List<ParticipantChannel> channels = new ArrayList<>();

        for (BeaconLinkClient client : clients) {
            for (BeaconLinkClient other : clients) {
                if (other != client) {
                    channels.add(client.getOverlay().addParticipant(other.getParticipant()));
                }
            }
        }

        this.scenario.advanceUntil(() -> channels.stream().allMatch(channel -> channel.getState() == ChannelState.OPEN), CONNECT_MILLIS,
                                   CHANNEL_STEP_MILLIS, "every channel of the mesh opens");
    }

    /**
     * Keeps two clients in each other's overlay and waits until both channels are open.
     */
    private void keepEachOther(@NotNull BeaconLinkClient first, @NotNull BeaconLinkClient second) throws IOException {
        first.getOverlay().keepParticipant(second.getParticipant());
        second.getOverlay().keepParticipant(first.getParticipant());
        this.scenario.advanceUntil(() -> isOpen(first, second) && isOpen(second, first), CONNECT_MILLIS, CHANNEL_STEP_MILLIS,
                                   "the kept participants' channels open");
    }

    /**
     * Loses every datagram through a NAT until a channel through it is lost, then lets them pass again.
     */
    private void cutUntilLost(@NotNull LoopbackNat nat, @NotNull ParticipantChannel channel) throws IOException {
        nat.setLossRate(ALL_LOST);
        this.scenario.advanceUntil(() -> channel.getState() == ChannelState.CLOSED, OUTAGE_MILLIS, CHANNEL_STEP_MILLIS,
                                   "the channel through the cut NAT is lost");
        nat.setLossRate(NONE_LOST);

        Assertions.assertEquals(ChannelFailure.CONNECTION_LOST, channel.getFailure());
    }

    @Test
    void ports_carry_datagrams_by_participant_and_drop_datagrams_nobody_waits_for() throws IOException {
        List<BeaconLinkClient> clients = this.openClients(NatType.FULL_CONE, NatType.PORT_RESTRICTED, NatType.FULL_CONE);
        BeaconLinkClient first = clients.get(0);
        BeaconLinkClient second = clients.get(1);
        LinkParticipant stranger = clients.get(2).getParticipant();

        this.connectMesh(List.of(first, second));

        DatagramLink<LinkParticipant> firstPort = first.getOverlay().openPort(TEST_PORT);
        DatagramLink<LinkParticipant> firstOther = first.getOverlay().openPort(TEST_PORT + 1);
        DatagramLink<LinkParticipant> secondPort = second.getOverlay().openPort(TEST_PORT);

        sendText(firstOther, second.getParticipant(), "to a port nobody opened");
        sendText(firstPort, stranger, "to a participant not added");
        sendText(firstPort, second.getParticipant(), "over the overlay");
        this.scenario.advanceUntil(() -> {
            try {
                return receiveText(secondPort, first.getParticipant()).equals("over the overlay");
            } catch (IOException exception) {
                throw Exceptions.newUncheckedIOException(exception);
            }
        }, CONNECT_MILLIS, CHANNEL_STEP_MILLIS, "the datagram arrives at the port");

        sendText(secondPort, first.getParticipant(), "back");
        this.scenario.advanceUntil(() -> {
            try {
                return receiveText(firstPort, second.getParticipant()).equals("back");
            } catch (IOException exception) {
                throw Exceptions.newUncheckedIOException(exception);
            }
        }, CONNECT_MILLIS, CHANNEL_STEP_MILLIS, "the answer arrives");

        Assertions.assertEquals("", receiveText(secondPort, first.getParticipant()), "nothing of the other port");
        Assertions.assertEquals(List.of(second.getParticipant()), first.getOverlay().getParticipants());
        Assertions.assertThrows(IllegalStateException.class, () -> first.getOverlay().openPort(TEST_PORT));
        Assertions.assertThrows(IllegalArgumentException.class, () -> first.getOverlay().openPort(DatagramPorts.MAXIMUM_PORT + 1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> first.getOverlay().addParticipant(first.getParticipant()));

        ParticipantChannel secondChannel = second.getOverlay().getChannel(first.getParticipant());

        Assertions.assertNotNull(secondChannel);

        first.getOverlay().removeParticipant(second.getParticipant());
        this.scenario.advanceUntil(() -> secondChannel.getState() == ChannelState.CLOSED, CONNECT_MILLIS, CHANNEL_STEP_MILLIS,
                                   "the removed participant's channel closes");

        Assertions.assertEquals(ChannelFailure.CLOSED_BY_PEER, secondChannel.getFailure());
        Assertions.assertNull(first.getOverlay().getChannel(second.getParticipant()));

        firstPort.close();

        Assertions.assertThrows(IOException.class, () -> sendText(firstPort, second.getParticipant(), "closed"));
        Assertions.assertDoesNotThrow(() -> first.getOverlay().openPort(TEST_PORT).close(), "a closed port opens again");
    }

    @Test
    void a_kept_participant_gets_a_new_channel_after_a_lost_one_and_a_removed_or_released_one_does_not() throws IOException {
        PeerSocket node = this.scenario.openNode(ClientScenario.createNodeConfiguration());
        LoopbackNat cutNat = this.scenario.openNat(NatType.FULL_CONE);
        BeaconLinkClient cut = this.openClient(node, cutNat);
        BeaconLinkClient other = this.openClient(node, this.scenario.openNat(NatType.PORT_RESTRICTED));
        ParticipantChannel lost = cut.getOverlay().keepParticipant(other.getParticipant());

        other.getOverlay().keepParticipant(cut.getParticipant());

        Assertions.assertSame(lost, cut.getOverlay().keepParticipant(other.getParticipant()), "keeping again changes nothing");

        this.scenario.advanceUntil(() -> isOpen(cut, other) && isOpen(other, cut), CONNECT_MILLIS, CHANNEL_STEP_MILLIS,
                                   "the kept participants' channels open");

        this.cutUntilLost(cutNat, lost);
        this.scenario.advanceUntil(() -> isOpen(cut, other) && isOpen(other, cut), RECONNECT_MILLIS, CHANNEL_STEP_MILLIS,
                                   "the kept participants get new channels");

        Assertions.assertNotSame(lost, requireChannel(cut, other));

        ParticipantChannel closedByPeer = requireChannel(other, cut);

        cut.getOverlay().removeParticipant(other.getParticipant());
        this.scenario.advanceUntil(() -> closedByPeer.getState() == ChannelState.CLOSED, CONNECT_MILLIS, CHANNEL_STEP_MILLIS,
                                   "the removed participant's channel closes");
        this.scenario.advance(REOPEN_WAIT_MILLIS);

        Assertions.assertNull(cut.getOverlay().getChannel(other.getParticipant()), "a removed participant gets no new channel");
        Assertions.assertNotSame(closedByPeer, requireChannel(other, cut), "the side that still keeps the participant opens a new channel");

        ParticipantChannel released = requireChannel(other, cut);

        other.getOverlay().releaseParticipant(cut.getParticipant());
        this.scenario.advanceUntil(() -> released.getState() == ChannelState.CLOSED, RECONNECT_MILLIS, CHANNEL_STEP_MILLIS,
                                   "the channel nobody answers fails");
        this.scenario.advance(REOPEN_WAIT_MILLIS);

        Assertions.assertSame(released, other.getOverlay().getChannel(cut.getParticipant()), "a released participant gets no new channel");
    }

    @Test
    void a_kept_participant_whose_reopen_fails_is_unreachable_until_a_channel_to_it_opens() throws IOException {
        PeerSocket node = this.scenario.openNode(ClientScenario.createNodeConfiguration());
        LoopbackNat cutNat = this.scenario.openNat(NatType.FULL_CONE);
        BeaconLinkClient cut = this.openClient(node, cutNat);
        BeaconLinkClient other = this.openClient(node, this.scenario.openNat(NatType.PORT_RESTRICTED));
        LinkParticipant participant = other.getParticipant();
        LinkOverlay overlay = cut.getOverlay();
        PeerReachability<LinkParticipant> reachability = new LinkNetwork(cut).getReachability();

        this.keepEachOther(cut, other);

        ParticipantChannel lost = requireChannel(cut, other);

        Assertions.assertFalse(overlay.isLost(participant));
        Assertions.assertEquals(Reachability.REACHABLE, reachability.getReachability(participant));

        cutNat.setLossRate(ALL_LOST);
        this.scenario.advanceUntil(() -> lost.getState() == ChannelState.CLOSED, OUTAGE_MILLIS, CHANNEL_STEP_MILLIS,
                                   "the channel through the cut NAT is lost");

        Assertions.assertNotSame(lost, requireChannel(cut, other), "the lost channel is reopened at once");
        Assertions.assertFalse(overlay.isLost(participant), "a participant whose channel had opened is not lost while it reconnects");
        Assertions.assertEquals(Reachability.CONNECTING, reachability.getReachability(participant));

        this.scenario.advanceUntil(() -> overlay.isLost(participant), RECONNECT_MILLIS, CHANNEL_STEP_MILLIS, "the failed reopen loses the participant");

        Assertions.assertEquals(ChannelState.CONNECTING, requireChannel(cut, other).getState(), "a lost participant gets a new channel");
        Assertions.assertEquals(Reachability.UNREACHABLE, reachability.getReachability(participant), "a lost participant is unreachable while it reopens");

        this.scenario.advance(REOPEN_WAIT_MILLIS);

        Assertions.assertTrue(overlay.isLost(participant), "the participant stays lost while its reopens fail");

        cutNat.setLossRate(NONE_LOST);
        this.scenario.advanceUntil(() -> isOpen(cut, other), RECONNECT_MILLIS, CHANNEL_STEP_MILLIS, "a reopen succeeds");

        Assertions.assertFalse(overlay.isLost(participant), "a participant whose channel opened is no longer lost");
        Assertions.assertEquals(Reachability.REACHABLE, reachability.getReachability(participant));
    }

    @Test
    void a_kept_participant_whose_program_ended_is_unreachable_while_its_channel_reopens() throws IOException {
        List<BeaconLinkClient> clients = this.openClients(NatType.FULL_CONE, NatType.PORT_RESTRICTED);
        BeaconLinkClient kept = clients.get(0);
        BeaconLinkClient ended = clients.get(1);
        LinkParticipant participant = ended.getParticipant();
        LinkOverlay overlay = kept.getOverlay();
        PeerReachability<LinkParticipant> reachability = new LinkNetwork(kept).getReachability();

        this.keepEachOther(kept, ended);
        ended.close();
        this.scenario.advanceUntil(() -> overlay.isLost(participant), RECONNECT_MILLIS, CHANNEL_STEP_MILLIS,
                                   "the participant whose program ended is lost");

        Assertions.assertEquals(Reachability.UNREACHABLE, reachability.getReachability(participant));

        this.scenario.advance(REOPEN_WAIT_MILLIS);

        Assertions.assertNotNull(overlay.getChannel(participant), "the overlay keeps reopening the channel");
        Assertions.assertTrue(overlay.isLost(participant), "the participant stays lost");
        Assertions.assertEquals(Reachability.UNREACHABLE, reachability.getReachability(participant));

        overlay.releaseParticipant(participant);

        Assertions.assertFalse(overlay.isLost(participant), "a released participant is not lost");
    }

    @Test
    void a_game_over_the_overlay_plays_on_after_a_lost_channel_and_releases_a_departed_participant() throws IOException {
        PeerSocket node = this.scenario.openNode(ClientScenario.createNodeConfiguration());
        LoopbackNat cutNat = this.scenario.openNat(NatType.FULL_CONE);
        BeaconLinkClient cut = this.openClient(node, cutNat);
        BeaconLinkClient other = this.openClient(node, this.scenario.openNat(NatType.PORT_RESTRICTED));
        NetworkClock clock = this.scenario.getClock()::getEpochMillis;
        List<PeerRoute<LinkParticipant>> peers = List.of(new PeerRoute<>(new LockstepPeer(0), cut.getParticipant()),
                                                         new PeerRoute<>(new LockstepPeer(1), other.getParticipant()));
        List<BeaconLinkClient> clients = List.of(cut, other);
        List<Machine> machines = new ArrayList<>();

        for (int index = 0; index < clients.size(); index++) {
            LinkNetwork network = new LinkNetwork(clients.get(index));

            machines.add(new Machine(new DatagramLockstepTransport<>(network.openPort(GameNetwork.GAME_PORT), network.getReachability(),
                                                                     clock, PATIENT_TIMEOUTS, new ResendDelivery(),
                                                                     SESSION_ID, peers, peers.get(index).getPeer())));
        }

        Machine cutMachine = machines.get(0);
        Machine otherMachine = machines.get(1);

        for (Machine machine : machines) {
            this.scenario.addPollAction(machine::step);
        }

        this.scenario.advanceUntil(() -> machines.stream().allMatch(machine -> machine.receivedSteps >= TURNS_BEFORE_OUTAGE), CONNECT_MILLIS,
                                   CHANNEL_STEP_MILLIS, "the game runs over the channels the transports keep");

        ParticipantChannel lost = requireChannel(cut, other);

        this.cutUntilLost(cutNat, lost);

        int playedOn = cutMachine.receivedSteps + TURNS_PLAYED_ON;

        this.scenario.advanceUntil(() -> machines.stream().allMatch(machine -> machine.receivedSteps >= playedOn), RECONNECT_MILLIS,
                                   CHANNEL_STEP_MILLIS, "the game plays on over new channels");

        Assertions.assertNotSame(lost, requireChannel(cut, other));

        for (Machine machine : machines) {
            Assertions.assertEquals(List.of(), machine.departures, "nobody departed");
            Assertions.assertNull(machine.transport.getLocalDeparture(), "every machine takes part");
        }

        otherMachine.leave();
        this.scenario.advanceUntil(() -> !cutMachine.departures.isEmpty(), CONNECT_MILLIS, CHANNEL_STEP_MILLIS, "the departure is reported");

        ParticipantChannel departed = requireChannel(cut, other);

        other.getOverlay().removeParticipant(cut.getParticipant());
        this.scenario.advanceUntil(() -> departed.getState() == ChannelState.CLOSED, CONNECT_MILLIS, CHANNEL_STEP_MILLIS,
                                   "the departed participant's channel closes");
        this.scenario.advance(REOPEN_WAIT_MILLIS);

        Assertions.assertSame(departed, cut.getOverlay().getChannel(other.getParticipant()), "a departed participant gets no new channel");
        Assertions.assertNotNull(otherMachine.transport.getLocalDeparture(), "the machine that left reports its leave");
    }
}
