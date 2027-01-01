package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.lockstep.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.HashSchedule;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;

/**
 * Tests the shared parts of the network sessions without a network: roster, rules, hash exchange and departure log.
 */
final class SessionPartsTest {
    private static final int HASH_INTERVAL = 4;
    private static final int HASH_CAPACITY = 4;
    private static final long HASH = 0x0123_4567_89AB_CDEFL;

    private static final int TICKS_PER_TURN = 2;
    private static final int LATENCY_TURNS = 3;

    private static final int DEPARTURE_TICK = 9;
    private static final @NotNull DepartureReason LEAVE_REASON = DepartureReason.of(7);

    private final @NotNull LockstepPeer local;
    private final @NotNull LockstepPeer remote;
    private final @NotNull LockstepPeer observer;
    private final @NotNull Player player;

    private final @NotNull SessionRoster roster;
    private final @NotNull CommandRegistry<CommandType<?>> commands;

    SessionPartsTest() {
        this.local    = new LockstepPeer(0);
        this.remote   = new LockstepPeer(2);
        this.observer = new LockstepPeer(5);
        this.player   = new Player(1);

        this.roster   = SessionRoster.of(List.of(this.local, this.remote, this.observer), Arrays.asList(this.player, this.player, null), this.local);
        this.commands = new CommandRegistry<>(1);

        this.commands.freeze();
    }

    @Test
    void roster_should_find_participants_by_their_peer_instance_in_execution_order() {
        Assertions.assertEquals(3, this.roster.getCount());
        Assertions.assertSame(this.local, this.roster.getLocal().getPeer());
        Assertions.assertEquals(1, this.roster.indexOf(this.remote));
        Assertions.assertEquals(-1, this.roster.indexOf(new LockstepPeer(2)), "another instance of the same number takes no part");
        Assertions.assertSame(this.player, this.roster.findPlayer(this.remote));
        Assertions.assertTrue(this.roster.getParticipant(2).isObserver());
        Assertions.assertThrows(IllegalArgumentException.class, () -> SessionRoster.of(List.of(this.local, this.local),
                                                                                       Arrays.asList(this.player, null), this.local));
        Assertions.assertThrows(IllegalArgumentException.class, () -> SessionRoster.of(List.of(this.remote), List.of(this.player), this.local));
    }

    @Test
    void rules_should_describe_both_input_exchanges() {
        SessionRules turnBased = SessionRules.turnBased(new TurnSchedule(TICKS_PER_TURN, LATENCY_TURNS));
        SessionRules tickStamped = SessionRules.tickStamped(HASH_INTERVAL, EnumSet.of(InputMode.DELAY), 1, HASH_INTERVAL);

        Assertions.assertEquals(InputExchange.TURN_BASED, turnBased.getInputExchange());
        Assertions.assertEquals(TICKS_PER_TURN * LATENCY_TURNS, turnBased.getMaximumDelay());
        Assertions.assertEquals(TICKS_PER_TURN, turnBased.getHashInterval());
        Assertions.assertFalse(turnBased.isAllowed(InputMode.ROLLBACK));
        Assertions.assertEquals(InputExchange.TICK_STAMPED, tickStamped.getInputExchange());
        Assertions.assertNull(tickStamped.findTurnSchedule());
        Assertions.assertTrue(tickStamped.getHashSchedule().isHashTick(HASH_INTERVAL));
        Assertions.assertThrows(IllegalArgumentException.class, () -> SessionRules.tickStamped(1, EnumSet.noneOf(InputMode.class), 1, 1));
    }

    @Test
    void hash_exchange_should_check_a_received_hash_once_when_the_local_hash_of_its_tick_is_known() throws IOException {
        List<String> desyncs = new ArrayList<>();
        List<SyncMismatch> mismatches = new ArrayList<>();
        CommandTurnWriter outgoing = new CommandTurnWriter(this.player);
        HashExchange hashes = new HashExchange(this.roster, HashSchedule.every(HASH_INTERVAL), HASH_CAPACITY, outgoing,
                                               (mismatch, tick, count) -> {
                                                   desyncs.add(mismatch.getPeer() + " " + tick);
                                                   mismatches.add(mismatch);
                                               });
        CommandTurn received = this.createTurn(HASH_INTERVAL, HASH + 1);
        List<Long> recorded = new ArrayList<>();

        hashes.setHashListener((tick, hash) -> recorded.add(hash));
        hashes.check(received, 1);

        Assertions.assertEquals(List.of(), desyncs, "the hash waits for the local hash of its tick");

        hashes.record(HASH_INTERVAL, HASH, HASH_INTERVAL + 1);
        hashes.check(received, HASH_INTERVAL + 2);

        SyncMismatch mismatch = mismatches.getFirst();

        Assertions.assertEquals(List.of("Peer 2 " + (HASH_INTERVAL + 1)), desyncs, "checked once, when the local hash came");
        Assertions.assertEquals(SyncMismatch.Kind.DIFFERENT_VALUE, mismatch.getKind());
        Assertions.assertEquals(HASH_INTERVAL, mismatch.getTick(), "the listener hears the checked tick");
        Assertions.assertEquals(HASH, ByteBuffer.wrap(mismatch.getLocalPayload()).getLong(), "the listener hears the local hash");
        Assertions.assertEquals(HASH + 1, ByteBuffer.wrap(mismatch.getReceivedPayload()).getLong(), "the listener hears the received hash");
        Assertions.assertEquals(List.of(HASH), recorded);
        Assertions.assertEquals(1, hashes.getDesyncMonitor().getDesyncCount());
        Assertions.assertTrue(CommandTurn.read(new PeerTurn(this.local, outgoing.takeTurn()), this.player, this.commands).hasStateHash(),
                              "the outgoing turns carry the recorded hash");
    }

    @Test
    void departure_log_should_tell_each_departure_at_the_tick_it_takes_effect() {
        List<String> heard = new ArrayList<>();
        DepartureLog departures = new DepartureLog(this.roster, null, (departure, tick) -> heard.add(tick + " " + departure.getPeer()));
        PeerDeparture leave = new PeerDeparture(this.remote, DepartureKind.LEFT, LEAVE_REASON);

        departures.take(leave, DEPARTURE_TICK);
        departures.notifyDue(DEPARTURE_TICK - 1);

        Assertions.assertEquals(List.of(), heard);
        Assertions.assertTrue(departures.hasDeparted(this.remote));
        Assertions.assertTrue(departures.hasDeparted(1));
        Assertions.assertTrue(departures.isDepartureTick(1, DEPARTURE_TICK), "the departure goes into the player's input of its tick");
        Assertions.assertFalse(departures.isDepartureTick(1, DEPARTURE_TICK - 1));
        Assertions.assertFalse(departures.isDepartureTick(0, DEPARTURE_TICK));

        departures.notifyDue(DEPARTURE_TICK);
        departures.notifyDue(DEPARTURE_TICK);

        Assertions.assertEquals(List.of(DEPARTURE_TICK + " Peer 2"), heard, "heard once");
        Assertions.assertEquals(List.of(leave), departures.getDepartures());
    }

    private @NotNull CommandTurn createTurn(int hashTick, long hash) throws IOException {
        CommandTurnWriter writer = new CommandTurnWriter(this.player);
        CommandTurn turn = new CommandTurn(this.remote, this.player);

        writer.setStateHash(hashTick, hash);
        turn.read(writer.takeTurn(), this.commands);

        return turn;
    }
}
