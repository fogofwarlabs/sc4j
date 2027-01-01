package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.order.StandardOrderSystem;
import org.fogofwarlabs.sc4j.engine.pool.PoolCapacities;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.*;
import java.util.List;

/**
 * Tests the wire form of a game setup: the map reference, the slots with their factions, the seed, the options and the pool capacities survive
 * it, and a setup the codec cannot write is refused.
 */
final class GameSetupCodecTest {
    private static final @NotNull GameOption<Integer> START_RESOURCES = GameOption.of("startResources", Integer.class, 50);
    private static final @NotNull GameOption<String> SCENARIO = GameOption.required("scenario", String.class);
    private static final @NotNull GameOption<Double> SPEED = GameOption.of("speed", Double.class, 1.0);

    private static final long MAP_SIZE = 0x1_2345_6789L;
    private static final int PLAYER_COUNT = 8;
    private static final long SEED = 0x1234_5678_9ABCL;
    private static final int UNITS = 300;
    private static final int ORDERS = 40;

    @Test
    void read_should_return_the_setup_that_write_wrote() throws IOException {
        SkirmishScenario scenario = new SkirmishScenario();
        GameSetupCodec codec = new GameSetupCodec(List.of(scenario.getWardens(), scenario.getRaiders()), List.of(START_RESOURCES, SCENARIO),
                                                  List.of(StandardOrderSystem.QUEUED_ORDERS, Unit.KIND.getPoolCapacityKey()));
        GameSetup setup = new GameSetup.Builder(new MapReference("Twin Rocks", MAP_SIZE, new byte[]{1, 2, 3}))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.of(0), 0, scenario.getRaiders()))
                .addPlayer(new PlayerSlot(2, ControllerKind.OBSERVER, Team.NONE, 4, null))
                .setPlayerCount(PLAYER_COUNT)
                .setSeed(SEED)
                .setOptions(new GameOptions.Builder().set(SCENARIO, "duel").set(START_RESOURCES, 75).build())
                .setPoolCapacities(new PoolCapacities.Builder().set(Unit.KIND.getPoolCapacityKey(), UNITS)
                                                               .set(StandardOrderSystem.QUEUED_ORDERS, ORDERS)
                                                               .build())
                .build();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        codec.write(setup, new DataOutputStream(bytes));

        GameSetup read = codec.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));

        Assertions.assertEquals("Twin Rocks", read.getMap().getName());
        Assertions.assertEquals(MAP_SIZE, read.getMap().getSize());
        Assertions.assertArrayEquals(new byte[]{1, 2, 3}, read.getMap().getDigest());
        Assertions.assertEquals(setup.getPlayers(), read.getPlayers());
        Assertions.assertSame(scenario.getRaiders(), read.getPlayers().getFirst().findFaction());
        Assertions.assertSame(Team.NONE, read.getPlayers().getLast().getTeam());
        Assertions.assertEquals(PLAYER_COUNT, read.getPlayerCount());
        Assertions.assertEquals(SEED, read.getSeed());
        Assertions.assertEquals("duel", read.getOptions().get(SCENARIO));
        Assertions.assertEquals(75, read.getOptions().get(START_RESOURCES));
        Assertions.assertEquals(setup.getPoolCapacities(), read.getPoolCapacities());
        Assertions.assertEquals(UNITS, read.getPoolCapacities().get(Unit.KIND.getPoolCapacityKey()));
        Assertions.assertEquals(ORDERS, read.getPoolCapacities().get(StandardOrderSystem.QUEUED_ORDERS));
    }

    @Test
    void player_count_should_come_from_the_highest_slot_or_the_fixed_count_of_the_setup() {
        GameSetup.Builder builder = new GameSetup.Builder(new MapReference("map", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(3, ControllerKind.HUMAN, Team.of(0), 0, null));

        Assertions.assertEquals(4, builder.build().getPlayerCount());
        Assertions.assertEquals(PLAYER_COUNT, builder.setPlayerCount(PLAYER_COUNT).build().getPlayerCount());
        Assertions.assertThrows(IllegalArgumentException.class, () -> builder.setPlayerCount(3).build());
        Assertions.assertThrows(IllegalArgumentException.class, () -> builder.setPlayerCount(0));
    }

    @Test
    void write_should_refuse_a_faction_option_value_or_pool_capacity_without_wire_form() {
        SkirmishScenario scenario = new SkirmishScenario();
        GameSetupCodec codec = new GameSetupCodec(List.of(scenario.getWardens()), List.of(SPEED));
        GameSetup otherFaction = new GameSetup.Builder(new MapReference("map", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.of(0), 0, scenario.getRaiders()))
                .build();
        GameSetup doubleValue = new GameSetup.Builder(new MapReference("map", 0L, new byte[0]))
                .setOptions(new GameOptions.Builder().set(SPEED, 2.0).build())
                .build();
        GameSetup unknownPoolCapacity = new GameSetup.Builder(new MapReference("map", 0L, new byte[0]))
                .setPoolCapacities(new PoolCapacities.Builder().set(Unit.KIND.getPoolCapacityKey(), UNITS).build())
                .build();
        DataOutputStream output = new DataOutputStream(new ByteArrayOutputStream());

        Assertions.assertThrows(IllegalArgumentException.class, () -> codec.write(otherFaction, output));
        Assertions.assertThrows(IllegalArgumentException.class, () -> codec.write(doubleValue, output));
        Assertions.assertThrows(IllegalArgumentException.class, () -> codec.write(unknownPoolCapacity, output));
    }

    @Test
    void read_map_should_refuse_a_negative_map_size() throws IOException {
        GameSetupCodec codec = new GameSetupCodec(List.of(), List.of());
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream output = new DataOutputStream(bytes);

        output.writeUTF("map");
        output.writeLong(-1L);
        output.writeInt(0);

        DataInputStream input = new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()));

        Assertions.assertThrows(IOException.class, () -> codec.readMap(input));
    }
}
