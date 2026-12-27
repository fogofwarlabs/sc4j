package org.fogofwarlabs.sc4j.engine.net.room;

import org.fogofwarlabs.sc4j.engine.game.GameOptions;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.game.Team;
import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.lockstep.ConnectionState;
import org.fogofwarlabs.sc4j.engine.lockstep.TurnSchedule;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitingTimes;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomSlot;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomState;
import org.fogofwarlabs.sc4j.engine.net.transport.TransportTimeouts;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.net.LinkConditions;
import org.fogofwarlabs.sc4j.net.discovery.RoomDescription;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests the network settings of a game's tick rate: the turn rates a tick rate offers and their turn schedules, the turn rate read back from
 * session rules and from a room's published mod data, the copies with other link conditions, and the ready drop time.
 */
final class NetworkGameSettingsTest {
    private static final int NORMAL_MILLISECONDS = 50;
    private static final int SLOW_MILLISECONDS = 250;
    private static final int SLOW_TICKS_PER_SECOND = 4;
    private static final int UNOFFERED_RATE = 7;
    private static final long READY_DROP_MILLIS = 4000L;

    @Test
    void a_tick_rate_offers_the_turn_rates_it_reaches_with_their_schedules() {
        NetworkGameSettings settings = new NetworkGameSettings(TickRate.ofMilliseconds(NORMAL_MILLISECONDS));
        TurnSchedule schedule = settings.createSchedule(NetworkGameSettings.DEFAULT_TURN_RATE);

        Assertions.assertEquals(20, settings.getTicksPerSecond());
        Assertions.assertEquals(NetworkGameSettings.TURN_RATES, settings.getTurnRates());
        Assertions.assertEquals(NetworkGameSettings.DEFAULT_TURN_RATE, settings.getDefaultTurnRate());
        Assertions.assertEquals(2, schedule.getTicksPerTurn());
        Assertions.assertEquals(NetworkGameSettings.LATENCY_TURNS, schedule.getLatencyTurns());
        Assertions.assertEquals(4, settings.createSchedule(5).getTicksPerTurn());
        Assertions.assertEquals(1, settings.createSchedule(20).getTicksPerTurn());
        Assertions.assertThrows(IllegalArgumentException.class, () -> settings.createSchedule(UNOFFERED_RATE));
    }

    @Test
    void a_slow_tick_rate_offers_one_turn_per_tick() {
        NetworkGameSettings settings = new NetworkGameSettings(TickRate.ofMilliseconds(SLOW_MILLISECONDS));

        Assertions.assertEquals(List.of(SLOW_TICKS_PER_SECOND), settings.getTurnRates());
        Assertions.assertEquals(SLOW_TICKS_PER_SECOND, settings.getDefaultTurnRate());
        Assertions.assertEquals(1, settings.createSchedule(SLOW_TICKS_PER_SECOND).getTicksPerTurn());
    }

    @Test
    void the_turn_rate_reads_back_from_the_rules_and_from_the_published_mod_data() {
        NetworkGameSettings settings = new NetworkGameSettings(TickRate.ofMilliseconds(NORMAL_MILLISECONDS));
        RoomState room = RoomState.create(MapReference.create("duel", new byte[]{1}), List.of(RoomSlot.open(0, Team.NONE, 0)), 1,
                                          GameOptions.DEFAULTS, settings.createTurnBasedRules(20));
        byte[] modData = settings.createTurnRateData().create(room);

        Assertions.assertEquals(20, settings.readTurnRate(room.getRules()));
        Assertions.assertEquals(NetworkGameSettings.DEFAULT_TURN_RATE, settings.readTurnRate(SessionRules.TICK_STAMPED_DEFAULTS),
                                "rules without a turn schedule read as the default turn rate");
        Assertions.assertArrayEquals(new byte[]{20}, modData);
        Assertions.assertEquals(20, settings.readTurnRate(new RoomDescription("room", "duel", 1, 2, modData)));
        Assertions.assertEquals(NetworkGameSettings.DEFAULT_TURN_RATE, settings.readTurnRate(new RoomDescription("room", "duel", 1, 2)),
                                "a description without mod data reads as the default turn rate");
        Assertions.assertEquals(NetworkGameSettings.DEFAULT_TURN_RATE,
                                settings.readTurnRate(new RoomDescription("room", "duel", 1, 2, new byte[]{UNOFFERED_RATE})),
                                "a turn rate the settings do not offer reads as the default turn rate");
    }

    @Test
    void a_copy_with_other_link_conditions_keeps_the_rest() {
        NetworkGameSettings settings = new NetworkGameSettings(TickRate.ofMilliseconds(NORMAL_MILLISECONDS));
        LinkConditions conditions = new LinkConditions(15L, 30L, 5);
        NetworkGameSettings changed = settings.withLinkConditions(conditions);

        Assertions.assertSame(LinkConditions.NONE, settings.getLinkConditions());
        Assertions.assertSame(conditions, changed.getLinkConditions());
        Assertions.assertSame(settings.getTimeouts(), changed.getTimeouts());
        Assertions.assertSame(settings.getSnapshotIntervalSetting(), changed.getSnapshotIntervalSetting());
        Assertions.assertEquals(settings.getTurnRates(), changed.getTurnRates());
    }

    @Test
    void the_ready_drop_time_follows_the_transport_until_it_is_set() {
        NetworkGameSettings settings = new NetworkGameSettings(TickRate.ofMilliseconds(NORMAL_MILLISECONDS));
        TransportTimeouts timeouts = new TransportTimeouts(20L, new WaitingTimes(200L, 0L, 1000L));
        NetworkGameSettings timed = settings.withTimeouts(timeouts);
        NetworkGameSettings set = timed.withReadyDropMillis(READY_DROP_MILLIS);

        Assertions.assertEquals(TransportTimeouts.DEFAULTS.getWaitingTimes().getDropMillis(ConnectionState.DISCONNECTED),
                                settings.getReadyDropMillis());
        Assertions.assertEquals(timeouts.getWaitingTimes().getDropMillis(ConnectionState.DISCONNECTED), timed.getReadyDropMillis());
        Assertions.assertEquals(READY_DROP_MILLIS, set.getReadyDropMillis());
        Assertions.assertEquals(READY_DROP_MILLIS, set.withTimeouts(TransportTimeouts.DEFAULTS).getReadyDropMillis(), "a set time stays");
        Assertions.assertThrows(IllegalArgumentException.class, () -> settings.withReadyDropMillis(-1L));
    }
}
