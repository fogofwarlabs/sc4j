package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.pool.PoolCapacities;
import org.fogofwarlabs.sc4j.engine.pool.PoolCapacityKey;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests the game setup of a room ({@link RoomState#createSetup}): the played slots become players with their team, colour and faction, a
 * slot nobody plays is left out, and over a base setup of the room's map the base's neutral players, seed, player count, pool capacities and
 * factions stay, the members' slots take the member kind, and a base of another map is refused. Also tests the room's copies with other slots
 * and capacity and the slot options a change merges.
 */
final class RoomSetupTest {
    private static final long SEED = 20261217L;
    private static final int CAPACITY = 2;

    private static final int FIRST_SLOT = 0;
    private static final int SECOND_SLOT = 1;
    private static final int THIRD_SLOT = 2;
    private static final int NEUTRAL_SLOT = 3;
    private static final int LATE_NEUTRAL_SLOT = 5;

    private static final @NotNull PoolCapacityKey ORDERS = new PoolCapacityKey("orders");
    private static final int ORDER_CAPACITY = 64;

    private static final @NotNull GameOption<Integer> HANDICAP = GameOption.of("handicap", Integer.class, 0);
    private static final @NotNull GameOption<Boolean> SHARED_VISION = GameOption.of("vision", Boolean.class, false);
    private static final int HANDICAP_PERCENT = 20;

    private final @NotNull SkirmishScenario scenario;
    private final @NotNull MapReference map;
    private final @NotNull PoolCapacities poolCapacities;

    RoomSetupTest() {
        this.scenario       = new SkirmishScenario();
        this.map            = MapReference.create("duel", new byte[]{1, 2, 3});
        this.poolCapacities = new PoolCapacities.Builder().set(ORDERS, ORDER_CAPACITY).build();
    }

    private @NotNull RoomState createRoom() {
        List<RoomSlot> slots = List.of(RoomSlot.open(FIRST_SLOT, Team.NONE, FIRST_SLOT), RoomSlot.open(SECOND_SLOT, Team.NONE, SECOND_SLOT),
                                       RoomSlot.open(THIRD_SLOT, Team.NONE, THIRD_SLOT));
        RoomState room = RoomState.create(this.map, slots, CAPACITY, GameOptions.DEFAULTS, SessionRules.TICK_STAMPED_DEFAULTS)
                                  .withJoined(new RoomMember(new LockstepPeer(0), "first"));
        RoomSlot second = room.findSlot(SECOND_SLOT);

        Assertions.assertNotNull(second);

        return room.withSlot(second.withState(SlotState.COMPUTER).withFaction(this.scenario.getRaiders()));
    }

    private @NotNull GameSetup createBase(@NotNull MapReference baseMap) {
        return new GameSetup.Builder(baseMap)
                .addPlayer(new PlayerSlot(FIRST_SLOT, ControllerKind.COMPUTER, Team.NONE, FIRST_SLOT, this.scenario.getWardens()))
                .addPlayer(new PlayerSlot(SECOND_SLOT, ControllerKind.COMPUTER, Team.NONE, SECOND_SLOT, this.scenario.getWardens()))
                .addPlayer(new PlayerSlot(THIRD_SLOT, ControllerKind.COMPUTER, Team.NONE, THIRD_SLOT, this.scenario.getWardens()))
                .addPlayer(new PlayerSlot(NEUTRAL_SLOT, ControllerKind.NEUTRAL, Team.NONE, NEUTRAL_SLOT, null))
                .addPlayer(new PlayerSlot(LATE_NEUTRAL_SLOT, ControllerKind.NEUTRAL, Team.NONE, LATE_NEUTRAL_SLOT, null))
                .setSeed(SEED)
                .setPoolCapacities(this.poolCapacities)
                .build();
    }


    @Test
    void the_setup_of_a_room_has_a_player_of_every_played_slot() {
        GameSetup setup = this.createRoom().createSetup(SEED);
        List<PlayerSlot> players = setup.getPlayers();

        Assertions.assertEquals(2, players.size(), "the open slot nobody plays is left out");
        Assertions.assertEquals(ControllerKind.HUMAN, players.get(0).getControllerKind());
        Assertions.assertNull(players.get(0).findFaction());
        Assertions.assertEquals(ControllerKind.COMPUTER, players.get(1).getControllerKind());
        Assertions.assertSame(this.scenario.getRaiders(), players.get(1).findFaction());
        Assertions.assertEquals(SEED, setup.getSeed());
    }

    @Test
    void the_setup_over_a_base_keeps_its_neutral_players_and_the_factions_of_slots_without_a_choice() {
        GameSetup setup = this.createRoom().createSetup(this.createBase(this.map), ControllerKind.COMPUTER);
        List<PlayerSlot> players = setup.getPlayers();

        Assertions.assertEquals(List.of(FIRST_SLOT, SECOND_SLOT, NEUTRAL_SLOT, LATE_NEUTRAL_SLOT),
                                players.stream().map(PlayerSlot::getSlotIndex).toList(), "the base player of the open slot is left out");
        Assertions.assertEquals(ControllerKind.COMPUTER, players.get(0).getControllerKind(), "a member's slot takes the member kind");
        Assertions.assertSame(this.scenario.getWardens(), players.get(0).findFaction(), "a slot without a choice takes the base faction");
        Assertions.assertSame(this.scenario.getRaiders(), players.get(1).findFaction(), "the slot's choice wins over the base faction");
        Assertions.assertEquals(ControllerKind.NEUTRAL, players.get(2).getControllerKind());
        Assertions.assertEquals(ControllerKind.NEUTRAL, players.get(3).getControllerKind());
        Assertions.assertEquals(LATE_NEUTRAL_SLOT + 1, setup.getPlayerCount());
        Assertions.assertEquals(SEED, setup.getSeed());
        Assertions.assertSame(this.poolCapacities, setup.getPoolCapacities(), "the base pool capacities stay");
    }

    @Test
    void a_base_setup_of_another_map_is_refused() {
        GameSetup base = this.createBase(MapReference.create("other", new byte[]{4, 5, 6}));

        Assertions.assertThrows(IllegalArgumentException.class, () -> this.createRoom().createSetup(base, ControllerKind.HUMAN));
    }

    @Test
    void the_copies_of_a_room_take_other_slots_and_capacity_and_a_slot_option_change_merges_into_the_slot() {
        RoomState room = this.createRoom();
        RoomMember first = room.getMembers().getFirst();
        RoomSlot third = room.findSlot(THIRD_SLOT);

        Assertions.assertNotNull(third);

        RoomState handicapped = RoomChange.slotOption(third, HANDICAP, HANDICAP_PERCENT).apply(room, first);
        RoomSlot changed = handicapped.findSlot(THIRD_SLOT);

        Assertions.assertNotNull(changed);

        RoomSlot merged = RoomChange.slotOption(changed, SHARED_VISION, true).apply(handicapped, first).findSlot(THIRD_SLOT);

        Assertions.assertNotNull(merged);
        Assertions.assertEquals(HANDICAP_PERCENT, merged.getOption(HANDICAP), "a slot option change keeps the slot's other options");
        Assertions.assertTrue(merged.getOption(SHARED_VISION));
        Assertions.assertEquals(0, third.getOption(HANDICAP), "a slot without options has the defaults");
        Assertions.assertNotEquals(third, changed, "the options are part of a slot's equality");
        Assertions.assertEquals(3, room.withCapacity(3).getCapacity());
        Assertions.assertThrows(IllegalArgumentException.class, () -> room.withCapacity(0), "the capacity holds the room's members");
        Assertions.assertEquals(List.of(changed), room.withSlots(List.of(changed)).getSlots());
    }
}
