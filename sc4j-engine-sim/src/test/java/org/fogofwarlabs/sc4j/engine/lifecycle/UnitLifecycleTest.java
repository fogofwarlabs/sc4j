package org.fogofwarlabs.sc4j.engine.lifecycle;

import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.property.IntProperty;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.EntityRef;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests that the unit lifecycle spawns, completes, returns to construction, removes (at once or after a dying time), transfers (also to and from
 * no player) and retypes units, keeps the unit counts of the players unless the game keeps them, and announces every place to the listening
 * systems in registration order.
 */
final class UnitLifecycleTest {
    private static final int UNIT_LIMIT = 4;
    private static final int POSITION_X = 40;
    private static final int POSITION_Y = 60;
    private static final int DYING_TIME = 3;

    private static final @NotNull SystemKey<Recorder> FIRST = SystemKey.of("first-recorder", Recorder.class);
    private static final @NotNull SystemKey<Recorder> SECOND = SystemKey.of("second-recorder", Recorder.class);

    /**
     * Records the places it hears, with its name.
     */
    private static final class Recorder implements GameSystem, UnitLifecycleListener {
        private final @NotNull String name;
        private final @NotNull List<@NotNull String> calls;

        private Recorder(@NotNull String name, @NotNull List<@NotNull String> calls) {
            this.name  = name;
            this.calls = calls;
        }

        @Override
        public void attach(@NotNull Game game) {
        }

        @Override
        public void onSpawned(@NotNull Unit unit) {
            this.calls.add(this.name + " spawned " + unit.getIndex() + " " + unit.getLifecycleState());
        }

        @Override
        public void onCompleted(@NotNull Unit unit) {
            this.calls.add(this.name + " completed " + unit.getIndex() + " " + unit.getLifecycleState());
        }

        @Override
        public void onConstructionRestarted(@NotNull Unit unit) {
            this.calls.add(this.name + " restarted " + unit.getIndex() + " " + unit.getLifecycleState());
        }

        @Override
        public void onRemoved(@NotNull Unit unit, @NotNull RemovalCause cause) {
            this.calls.add(this.name + " removed " + unit.getIndex() + " " + cause + " " + unit.getOwner() + " " + unit.getLifecycleState());
        }

        @Override
        public void onOwnerChanged(@NotNull Unit unit, @Nullable Player previousOwner) {
            this.calls.add(this.name + " owner " + unit.getIndex() + " " + previousOwner + " " + unit.getOwner());
        }

        @Override
        public void onTypeChanged(@NotNull Unit unit, @Nullable UnitType previousType) {
            this.calls.add(this.name + " type " + unit.getIndex() + " " + previousType + " " + unit.getType());
        }
    }

    private static int getCount(@NotNull Game game, @NotNull IntProperty property, @NotNull Player player, @NotNull UnitType type) {
        return game.getContent().getPlayerTable(UnitType.KIND).get(property, player, type);
    }

    private final @NotNull UnitType soldier;
    private final @NotNull UnitType tower;
    private final @NotNull UnitType unregistered;

    private final @NotNull List<@NotNull String> calls;

    UnitLifecycleTest() {
        this.soldier      = new UnitType(ContentId.of("test", "soldier"));
        this.tower        = new UnitType(ContentId.of("test", "tower"));
        this.unregistered = new UnitType(ContentId.of("test", "unregistered"));

        this.calls = new ArrayList<>();
    }

    @Test
    void spawn_should_place_the_unit_and_announce_it_to_the_listeners_in_registration_order() {
        Game game = this.createGame();
        Player owner = game.getPlayer(0);
        Unit unit = game.getUnitLifecycle().spawn(owner, this.soldier, POSITION_X, POSITION_Y);

        Assertions.assertNotNull(unit);
        Assertions.assertSame(owner, unit.getOwner());
        Assertions.assertSame(this.soldier, unit.getType());
        Assertions.assertEquals(0, unit.getTypeIndex());
        Assertions.assertEquals(POSITION_X, unit.getPositionX());
        Assertions.assertEquals(POSITION_Y, unit.getPositionY());
        Assertions.assertSame(UnitLifecycleState.SPAWNED, unit.getLifecycleState());
        Assertions.assertFalse(unit.isComplete());
        Assertions.assertEquals(List.of("first spawned 1 SPAWNED", "second spawned 1 SPAWNED"), this.calls);
        Assertions.assertEquals(1, getCount(game, PlayerProperties.UNIT_COUNT, owner, this.soldier));
        Assertions.assertEquals(0, getCount(game, PlayerProperties.COMPLETED_UNIT_COUNT, owner, this.soldier));
        Assertions.assertThrows(IllegalArgumentException.class, () -> game.getUnitLifecycle().spawn(owner, this.unregistered, 0, 0));
    }

    @Test
    void spawn_should_free_the_slot_without_announcing_when_the_placement_finds_no_position() {
        Game game = this.createGame();
        Unit unit = game.getUnitLifecycle().spawn(game.getPlayer(0), this.soldier, POSITION_X, POSITION_Y, (placed, x, y, position) -> false);

        Assertions.assertNull(unit);
        Assertions.assertEquals(0, game.getPool(Unit.KIND).getAllocatedCount());
        Assertions.assertEquals(List.of(), this.calls);
        Assertions.assertEquals(0, getCount(game, PlayerProperties.UNIT_COUNT, game.getPlayer(0), this.soldier));
    }

    @Test
    void spawn_should_put_the_unit_where_the_placement_finds_a_position() {
        Game game = this.createGame();
        Unit unit = game.getUnitLifecycle().spawn(game.getPlayer(0), this.soldier, POSITION_X, POSITION_Y, (placed, x, y, position) -> {
            position.set(x + 1, y + 2);

            return true;
        });

        Assertions.assertNotNull(unit);
        Assertions.assertEquals(POSITION_X + 1, unit.getPositionX());
        Assertions.assertEquals(POSITION_Y + 2, unit.getPositionY());
    }

    @Test
    void complete_should_count_the_unit_as_completed() {
        Game game = this.createGame();
        Player owner = game.getPlayer(0);
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit building = lifecycle.spawn(owner, this.tower, POSITION_X, POSITION_Y);

        Assertions.assertNotNull(building);

        lifecycle.beginConstruction(building);

        Assertions.assertSame(UnitLifecycleState.UNDER_CONSTRUCTION, building.getLifecycleState());
        Assertions.assertThrows(IllegalStateException.class, () -> lifecycle.beginConstruction(building));

        lifecycle.complete(building);

        Assertions.assertTrue(building.isComplete());
        Assertions.assertEquals(1, getCount(game, PlayerProperties.COMPLETED_UNIT_COUNT, owner, this.tower));
        Assertions.assertEquals(List.of("first spawned 1 SPAWNED", "second spawned 1 SPAWNED", "first completed 1 COMPLETE",
                                        "second completed 1 COMPLETE"), this.calls);
        Assertions.assertThrows(IllegalStateException.class, () -> lifecycle.complete(building));
    }

    @Test
    void remove_should_announce_the_removal_before_the_slot_is_freed() {
        Game game = this.createGame();
        Player owner = game.getPlayer(0);
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit unit = lifecycle.spawn(owner, this.soldier, POSITION_X, POSITION_Y);

        Assertions.assertNotNull(unit);

        lifecycle.complete(unit);
        this.calls.clear();
        lifecycle.remove(unit, RemovalCause.DEATH);

        Assertions.assertEquals(List.of("first removed 1 death Player 0 COMPLETE", "second removed 1 death Player 0 COMPLETE"), this.calls);
        Assertions.assertSame(UnitLifecycleState.REMOVED, unit.getLifecycleState());
        Assertions.assertNull(unit.getOwner());
        Assertions.assertFalse(game.getPool(Unit.KIND).isAllocated(unit.getIndex()));
        Assertions.assertEquals(0, getCount(game, PlayerProperties.UNIT_COUNT, owner, this.soldier));
        Assertions.assertEquals(0, getCount(game, PlayerProperties.COMPLETED_UNIT_COUNT, owner, this.soldier));
        Assertions.assertThrows(IllegalStateException.class, () -> lifecycle.remove(unit, RemovalCause.REMOVED));
    }

    @Test
    void remove_should_keep_a_dying_unit_out_of_the_game_until_its_release_time() {
        Game game = this.createGame();
        Player owner = game.getPlayer(0);
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        EntityPool<Unit> units = game.getPool(Unit.KIND);
        Simulation simulation = new Simulation(game);
        Unit unit = lifecycle.spawn(owner, this.soldier, POSITION_X, POSITION_Y);

        Assertions.assertNotNull(unit);

        game.getContent().getTable(UnitType.KIND).set(UnitProperties.DYING_TIME, this.soldier, DYING_TIME);
        lifecycle.complete(unit);

        EntityRef<Unit> reference = units.createRef(unit);

        this.calls.clear();
        lifecycle.remove(unit, RemovalCause.DEATH);

        Assertions.assertEquals(List.of("first removed 1 death Player 0 COMPLETE", "second removed 1 death Player 0 COMPLETE"), this.calls);
        Assertions.assertSame(UnitLifecycleState.DYING, unit.getLifecycleState());
        Assertions.assertFalse(unit.isInGame());
        Assertions.assertSame(owner, unit.getOwner());
        Assertions.assertNull(units.getFirstUsed(), "no gameplay iteration sees it");
        Assertions.assertNull(units.resolve(reference), "no reference resolves to it");
        Assertions.assertSame(unit, units.getFirstRetired());
        Assertions.assertEquals(0, getCount(game, PlayerProperties.UNIT_COUNT, owner, this.soldier));
        Assertions.assertThrows(IllegalStateException.class, () -> lifecycle.remove(unit, RemovalCause.REMOVED));

        for (int tick = 1; tick < DYING_TIME; tick++) {
            simulation.tick();
        }

        Assertions.assertTrue(units.isRetired(unit.getIndex()));

        simulation.tick();

        Assertions.assertSame(UnitLifecycleState.REMOVED, unit.getLifecycleState());
        Assertions.assertNull(unit.getOwner());
        Assertions.assertNull(units.getFirstRetired());
        Assertions.assertSame(unit, units.getFirstFree(), "the slot is free again");
    }

    @Test
    void release_should_end_the_dying_of_a_unit_at_once() {
        Game game = this.createGame();
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit unit = lifecycle.spawn(game.getPlayer(0), this.soldier, POSITION_X, POSITION_Y);

        Assertions.assertNotNull(unit);

        lifecycle.remove(unit, RemovalCause.REMOVED, DYING_TIME);
        lifecycle.release(unit);

        Assertions.assertSame(UnitLifecycleState.REMOVED, unit.getLifecycleState());
        Assertions.assertFalse(game.getPool(Unit.KIND).isRetired(unit.getIndex()));
        Assertions.assertThrows(IllegalStateException.class, () -> lifecycle.release(unit));
    }

    @Test
    void transfer_should_move_the_counts_to_the_new_owner() {
        Game game = this.createGame();
        Player owner = game.getPlayer(0);
        Player newOwner = game.getPlayer(1);
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit unit = lifecycle.spawn(owner, this.soldier, POSITION_X, POSITION_Y);

        Assertions.assertNotNull(unit);

        lifecycle.complete(unit);
        this.calls.clear();
        lifecycle.transfer(unit, owner);
        lifecycle.transfer(unit, newOwner);

        Assertions.assertSame(newOwner, unit.getOwner());
        Assertions.assertEquals(List.of("first owner 1 Player 0 Player 1", "second owner 1 Player 0 Player 1"), this.calls);
        Assertions.assertEquals(0, getCount(game, PlayerProperties.COMPLETED_UNIT_COUNT, owner, this.soldier));
        Assertions.assertEquals(1, getCount(game, PlayerProperties.UNIT_COUNT, newOwner, this.soldier));
        Assertions.assertEquals(1, getCount(game, PlayerProperties.COMPLETED_UNIT_COUNT, newOwner, this.soldier));
    }

    @Test
    void transfer_should_move_the_counts_to_and_from_no_player() {
        Game game = this.createGame();
        Player owner = game.getPlayer(0);
        Player newOwner = game.getPlayer(1);
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit unit = lifecycle.spawn(owner, this.soldier, POSITION_X, POSITION_Y);

        Assertions.assertNotNull(unit);

        lifecycle.complete(unit);
        this.calls.clear();
        lifecycle.transfer(unit, null);

        Assertions.assertNull(unit.getOwner());
        Assertions.assertTrue(unit.isInGame());
        Assertions.assertEquals(0, getCount(game, PlayerProperties.UNIT_COUNT, owner, this.soldier));
        Assertions.assertEquals(0, getCount(game, PlayerProperties.COMPLETED_UNIT_COUNT, owner, this.soldier));

        lifecycle.transfer(unit, newOwner);

        Assertions.assertEquals(List.of("first owner 1 Player 0 null", "second owner 1 Player 0 null", "first owner 1 null Player 1",
                                        "second owner 1 null Player 1"), this.calls);
        Assertions.assertEquals(1, getCount(game, PlayerProperties.UNIT_COUNT, newOwner, this.soldier));
        Assertions.assertEquals(1, getCount(game, PlayerProperties.COMPLETED_UNIT_COUNT, newOwner, this.soldier));

        lifecycle.transfer(unit, null);
        lifecycle.remove(unit, RemovalCause.REMOVED);

        Assertions.assertEquals(0, getCount(game, PlayerProperties.UNIT_COUNT, newOwner, this.soldier));
        Assertions.assertEquals(0, getCount(game, PlayerProperties.UNIT_COUNT, owner, this.soldier));
    }

    @Test
    void restart_construction_should_take_the_unit_out_of_the_completed_count_until_it_is_complete_again() {
        Game game = this.createGame();
        Player owner = game.getPlayer(0);
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit unit = lifecycle.spawn(owner, this.soldier, POSITION_X, POSITION_Y);

        Assertions.assertNotNull(unit);
        Assertions.assertThrows(IllegalStateException.class, () -> lifecycle.restartConstruction(unit));

        lifecycle.complete(unit);
        this.calls.clear();
        lifecycle.setType(unit, this.tower);
        lifecycle.restartConstruction(unit);

        Assertions.assertSame(UnitLifecycleState.UNDER_CONSTRUCTION, unit.getLifecycleState());
        Assertions.assertEquals(List.of("first type 1 test:soldier test:tower", "second type 1 test:soldier test:tower",
                                        "first restarted 1 UNDER_CONSTRUCTION", "second restarted 1 UNDER_CONSTRUCTION"), this.calls);
        Assertions.assertEquals(1, getCount(game, PlayerProperties.UNIT_COUNT, owner, this.tower));
        Assertions.assertEquals(0, getCount(game, PlayerProperties.COMPLETED_UNIT_COUNT, owner, this.tower));
        Assertions.assertEquals(0, getCount(game, PlayerProperties.COMPLETED_UNIT_COUNT, owner, this.soldier));

        lifecycle.complete(unit);

        Assertions.assertEquals(1, getCount(game, PlayerProperties.COMPLETED_UNIT_COUNT, owner, this.tower));
    }

    @Test
    void a_game_that_keeps_its_own_unit_counts_gets_none_from_the_lifecycle() {
        Game game = this.createGame(false);
        Player owner = game.getPlayer(0);
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit unit = lifecycle.spawn(owner, this.soldier, POSITION_X, POSITION_Y);

        Assertions.assertNotNull(unit);

        lifecycle.complete(unit);
        lifecycle.transfer(unit, game.getPlayer(1));

        Assertions.assertFalse(game.getDefinition().isCountingUnits());
        Assertions.assertEquals(List.of("first spawned 1 SPAWNED", "second spawned 1 SPAWNED",
                                        "first completed 1 COMPLETE", "second completed 1 COMPLETE",
                                        "first owner 1 Player 0 Player 1", "second owner 1 Player 0 Player 1"), this.calls);
        Assertions.assertEquals(0, getCount(game, PlayerProperties.UNIT_COUNT, owner, this.soldier));
        Assertions.assertEquals(0, getCount(game, PlayerProperties.UNIT_COUNT, game.getPlayer(1), this.soldier));
        Assertions.assertEquals(0, getCount(game, PlayerProperties.COMPLETED_UNIT_COUNT, game.getPlayer(1), this.soldier));
    }

    @Test
    void set_type_should_set_the_type_index_and_move_the_counts_to_the_new_type() {
        Game game = this.createGame();
        Player owner = game.getPlayer(0);
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit unit = lifecycle.spawn(owner, this.soldier, POSITION_X, POSITION_Y);

        Assertions.assertNotNull(unit);

        this.calls.clear();
        lifecycle.setType(unit, this.tower);

        Assertions.assertSame(this.tower, unit.getType());
        Assertions.assertEquals(1, unit.getTypeIndex());
        Assertions.assertEquals(List.of("first type 1 test:soldier test:tower", "second type 1 test:soldier test:tower"), this.calls);
        Assertions.assertEquals(0, getCount(game, PlayerProperties.UNIT_COUNT, owner, this.soldier));
        Assertions.assertEquals(1, getCount(game, PlayerProperties.UNIT_COUNT, owner, this.tower));
        Assertions.assertThrows(IllegalArgumentException.class, () -> lifecycle.setType(unit, this.unregistered));
        Assertions.assertThrows(IllegalStateException.class, () -> lifecycle.setType(new Unit(1), this.tower));
    }

    @Test
    void set_type_should_move_a_unit_to_no_type_and_back_with_a_notice() {
        Game game = this.createGame();
        Player owner = game.getPlayer(0);
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit unit = lifecycle.spawn(owner, this.soldier, POSITION_X, POSITION_Y);

        Assertions.assertNotNull(unit);

        this.calls.clear();
        lifecycle.setType(unit, null);

        Assertions.assertNull(unit.getType());
        Assertions.assertEquals(TypeRegistry.NO_INDEX, unit.getTypeIndex());
        Assertions.assertEquals(List.of("first type 1 test:soldier null", "second type 1 test:soldier null"), this.calls);
        Assertions.assertEquals(0, getCount(game, PlayerProperties.UNIT_COUNT, owner, this.soldier));

        this.calls.clear();
        lifecycle.setType(unit, null);

        Assertions.assertEquals(List.of(), this.calls, "no type again changes nothing");

        lifecycle.setType(unit, this.tower);

        Assertions.assertSame(this.tower, unit.getType());
        Assertions.assertEquals(List.of("first type 1 null test:tower", "second type 1 null test:tower"), this.calls);
        Assertions.assertEquals(1, getCount(game, PlayerProperties.UNIT_COUNT, owner, this.tower));
    }

    private @NotNull Game createGame() {
        return this.createGame(true);
    }

    private @NotNull Game createGame(boolean countingUnits) {
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                .setCountingUnits(countingUnits)
                .useSystem(FIRST, context -> new Recorder("first", this.calls))
                .useSystem(SECOND, context -> new Recorder("second", this.calls));

        builder.getContent().register(this.soldier);
        builder.getContent().register(this.tower);

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", new byte[0])).addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, null))
                                                                                       .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, 1, 1, null))
                                                                                       .build();

        return Game.create(builder.build(), setup);
    }
}
