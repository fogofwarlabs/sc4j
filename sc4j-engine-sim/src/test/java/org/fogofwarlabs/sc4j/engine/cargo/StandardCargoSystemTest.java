package org.fogofwarlabs.sc4j.engine.cargo;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventListenerFactory;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitEnteredContainerEvent;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitRemovingEvent;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.rules.StandardOrder;
import org.fogofwarlabs.sc4j.engine.rules.StandardOrders;
import org.fogofwarlabs.sc4j.engine.spatial.UnitBounds;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

/**
 * Tests that the engine default cargo system checks, loads and unloads units by its rules and the game's refusals, keeps the passengers in
 * boarding order and frees the slot of a passenger that leaves its container by any way.
 */
final class StandardCargoSystemTest {
    private static final int MAP_TILES = 32;
    private static final int CONTAINER_X = 320;
    private static final int CONTAINER_Y = 320;
    private static final int NEARBY_X = 360;
    private static final int UNLOAD_X = 480;

    private static @NotNull Unit spawn(@NotNull Game game, int owner, @NotNull UnitType type, int x, int y) {
        Unit unit = SkirmishScenario.spawnUnit(game, game.getPlayer(owner), type, x, y);

        Assertions.assertNotNull(unit);

        return unit;
    }

    private static boolean isOutside(@NotNull UnitBounds bounds, @NotNull Unit unit, @NotNull Unit container) {
        return bounds.getRight(unit) < bounds.getLeft(container) || bounds.getLeft(unit) > bounds.getRight(container) ||
               bounds.getBottom(unit) < bounds.getTop(container) || bounds.getTop(unit) > bounds.getBottom(container);
    }

    private final @NotNull SkirmishScenario scenario;

    StandardCargoSystemTest() {
        this.scenario = new SkirmishScenario();
    }

    @Test
    void load_should_take_the_unit_off_the_map_into_the_container_with_its_idle_order() {
        Game game = this.createGame(new StandardCargoSystem.Builder(), null);
        CargoSystem cargo = game.getSystem(CargoSystem.KEY);
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        StandardOrders standard = StandardOrders.find(game.getContent().getDefinition(), "test");
        Unit scout = spawn(game, 0, this.scenario.getScout(), CONTAINER_X, CONTAINER_Y);
        Unit keeper = spawn(game, 0, this.scenario.getKeeper(), NEARBY_X, CONTAINER_Y);

        orders.assignOrder(keeper, standard.getType(StandardOrder.MOVE), OrderTarget.ofPoint(UNLOAD_X, CONTAINER_Y));

        Assertions.assertSame(ActionVerdict.ALLOWED, cargo.checkLoad(keeper, scout));
        Assertions.assertTrue(cargo.load(keeper, scout));
        Assertions.assertFalse(keeper.isInWorld());
        Assertions.assertSame(scout, keeper.findContainer());
        Assertions.assertSame(standard.getType(StandardOrder.IDLE), orders.findOrderType(keeper));
        Assertions.assertEquals(SkirmishScenario.SCOUT_CARGO_CAPACITY, cargo.getCapacity(scout));
        Assertions.assertEquals(SkirmishScenario.WORKER_CARGO_SIZE, cargo.getLoad(scout));
        Assertions.assertEquals(1, cargo.getPassengerCount(scout));
        Assertions.assertEquals(List.of(keeper), cargo.getPassengers(scout));
        Assertions.assertSame(ActionVerdict.INVALID_TARGET, cargo.checkLoad(keeper, scout));
    }

    @Test
    void load_should_keep_an_order_the_entered_listener_gives_the_passenger() {
        EventListenerFactory listeners = (context, events) -> {
            OrderSystem orders = context.require(OrderSystem.KEY);

            events.addListener(UnitEnteredContainerEvent.TYPE, event -> orders.assignOrder(event.getUnit(), this.scenario.getPatrol(),
                                                                                           OrderTarget.ofPoint(UNLOAD_X, UNLOAD_X)));
        };
        Game game = this.createGame(new StandardCargoSystem.Builder(), listeners);
        CargoSystem cargo = game.getSystem(CargoSystem.KEY);
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        Unit scout = spawn(game, 0, this.scenario.getScout(), CONTAINER_X, CONTAINER_Y);
        Unit keeper = spawn(game, 0, this.scenario.getKeeper(), NEARBY_X, CONTAINER_Y);

        orders.assignOrder(keeper, this.scenario.getMove(), OrderTarget.ofPoint(UNLOAD_X, CONTAINER_Y));

        Assertions.assertTrue(cargo.load(keeper, scout));
        Assertions.assertSame(this.scenario.getPatrol(), orders.findOrderType(keeper));
        Assertions.assertEquals(List.of(keeper), cargo.getPassengers(scout));
    }

    @Test
    void container_off_the_map_should_neither_load_nor_unload() {
        Game game = this.createGame(new StandardCargoSystem.Builder(), null);
        CargoSystem cargo = game.getSystem(CargoSystem.KEY);
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit scout = spawn(game, 0, this.scenario.getScout(), CONTAINER_X, CONTAINER_Y);
        Unit holder = spawn(game, 0, this.scenario.getScout(), UNLOAD_X, UNLOAD_X);
        Unit first = spawn(game, 0, this.scenario.getKeeper(), NEARBY_X, CONTAINER_Y);
        Unit second = spawn(game, 0, this.scenario.getKeeper(), CONTAINER_X, NEARBY_X);

        Assertions.assertTrue(cargo.load(first, scout));

        lifecycle.enterContainer(scout, holder);

        Assertions.assertSame(ActionVerdict.UNSUPPORTED, cargo.checkLoad(second, scout));
        Assertions.assertFalse(cargo.load(second, scout));
        Assertions.assertFalse(cargo.unload(first));
        Assertions.assertEquals(0, cargo.unloadAll(scout, NEARBY_X, CONTAINER_Y));
        Assertions.assertEquals(List.of(first), cargo.getPassengers(scout));
        Assertions.assertSame(scout, first.findContainer());
        Assertions.assertTrue(second.isInWorld());
    }

    @Test
    void checkLoad_should_refuse_a_unit_off_the_map() {
        Game game = this.createGame(new StandardCargoSystem.Builder(), null);
        CargoSystem cargo = game.getSystem(CargoSystem.KEY);
        Unit scout = spawn(game, 0, this.scenario.getScout(), CONTAINER_X, CONTAINER_Y);
        Unit keeper = spawn(game, 0, this.scenario.getKeeper(), NEARBY_X, CONTAINER_Y);

        game.getUnitLifecycle().enterContainer(keeper, null);

        Assertions.assertSame(ActionVerdict.INVALID_TARGET, cargo.checkLoad(keeper, scout));
        Assertions.assertFalse(cargo.load(keeper, scout));
        Assertions.assertEquals(0, cargo.getPassengerCount(scout));
    }

    @Test
    void checkLoad_should_refuse_by_the_standard_rules() {
        Game game = this.createGame(new StandardCargoSystem.Builder(), null);
        CargoSystem cargo = game.getSystem(CargoSystem.KEY);
        Unit scout = spawn(game, 0, this.scenario.getScout(), CONTAINER_X, CONTAINER_Y);
        Unit otherScout = spawn(game, 0, this.scenario.getScout(), CONTAINER_X, NEARBY_X);
        Unit keeper = spawn(game, 0, this.scenario.getKeeper(), NEARBY_X, CONTAINER_Y);
        Unit first = spawn(game, 0, this.scenario.getSpearman(), NEARBY_X, NEARBY_X);
        Unit second = spawn(game, 0, this.scenario.getSpearman(), UNLOAD_X, NEARBY_X);
        Unit enemy = spawn(game, 1, this.scenario.getBrute(), UNLOAD_X, CONTAINER_Y);
        Unit unfinished = game.getUnitLifecycle().spawn(game.getPlayer(0), this.scenario.getKeeper(), UNLOAD_X, UNLOAD_X, null);

        Assertions.assertNotNull(unfinished);
        Assertions.assertSame(ActionVerdict.UNSUPPORTED, cargo.checkLoad(scout, keeper));
        Assertions.assertSame(ActionVerdict.INVALID_TARGET, cargo.checkLoad(scout, scout));
        Assertions.assertSame(ActionVerdict.INVALID_TARGET, cargo.checkLoad(otherScout, scout));
        Assertions.assertSame(ActionVerdict.INVALID_TARGET, cargo.checkLoad(enemy, scout));
        Assertions.assertSame(ActionVerdict.NOT_COMPLETE, cargo.checkLoad(unfinished, scout));
        Assertions.assertTrue(cargo.load(first, scout));
        Assertions.assertTrue(cargo.load(second, scout));
        Assertions.assertEquals(2 * SkirmishScenario.FIGHTER_CARGO_SIZE, cargo.getLoad(scout));
        Assertions.assertSame(ActionVerdict.NO_ROOM, cargo.checkLoad(keeper, scout));
        Assertions.assertFalse(cargo.load(keeper, scout));
        Assertions.assertTrue(keeper.isInWorld());
    }

    @Test
    void checkLoad_should_refuse_a_unit_when_every_slot_is_taken() {
        Game game = this.createGame(new StandardCargoSystem.Builder().setSlotCount(1), null);
        CargoSystem cargo = game.getSystem(CargoSystem.KEY);
        Unit scout = spawn(game, 0, this.scenario.getScout(), CONTAINER_X, CONTAINER_Y);
        Unit first = spawn(game, 0, this.scenario.getKeeper(), NEARBY_X, CONTAINER_Y);
        Unit second = spawn(game, 0, this.scenario.getKeeper(), CONTAINER_X, NEARBY_X);

        Assertions.assertTrue(cargo.load(first, scout));
        Assertions.assertSame(ActionVerdict.NO_ROOM, cargo.checkLoad(second, scout));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new StandardCargoSystem.Builder().setSlotCount(0));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new StandardCargoSystem.Builder().setSlotCount(StandardCargoSystem.MAXIMUM_SLOT_COUNT + 1));
    }

    @Test
    void unload_should_set_the_passenger_down_around_its_container() {
        Game game = this.createGame(new StandardCargoSystem.Builder(), null);
        CargoSystem cargo = game.getSystem(CargoSystem.KEY);
        Unit scout = spawn(game, 0, this.scenario.getScout(), CONTAINER_X, CONTAINER_Y);
        Unit first = spawn(game, 0, this.scenario.getKeeper(), NEARBY_X, CONTAINER_Y);
        Unit second = spawn(game, 0, this.scenario.getKeeper(), CONTAINER_X, NEARBY_X);

        Assertions.assertFalse(cargo.unload(first));
        Assertions.assertTrue(cargo.load(first, scout));
        Assertions.assertTrue(cargo.load(second, scout));
        Assertions.assertTrue(cargo.unload(first));
        Assertions.assertTrue(first.isInWorld());
        Assertions.assertNull(first.findContainer());
        Assertions.assertTrue(isOutside(game.getUnitBounds(), first, scout));
        Assertions.assertEquals(List.of(second), cargo.getPassengers(scout));
    }

    @Test
    void unloadAll_should_set_every_passenger_down_around_the_point() {
        Game game = this.createGame(new StandardCargoSystem.Builder(), null);
        CargoSystem cargo = game.getSystem(CargoSystem.KEY);
        Unit scout = spawn(game, 0, this.scenario.getScout(), CONTAINER_X, CONTAINER_Y);
        Unit first = spawn(game, 0, this.scenario.getKeeper(), NEARBY_X, CONTAINER_Y);
        Unit second = spawn(game, 0, this.scenario.getKeeper(), CONTAINER_X, NEARBY_X);
        Unit third = spawn(game, 0, this.scenario.getKeeper(), NEARBY_X, NEARBY_X);

        for (Unit passenger : List.of(first, second, third)) {
            Assertions.assertTrue(cargo.load(passenger, scout));
        }

        Assertions.assertEquals(List.of(first, second, third), cargo.getPassengers(scout));
        Assertions.assertEquals(3, cargo.unloadAll(scout, NEARBY_X, CONTAINER_Y));
        Assertions.assertEquals(0, cargo.getPassengerCount(scout));

        for (Unit passenger : List.of(first, second, third)) {
            Assertions.assertTrue(passenger.isInWorld());
            Assertions.assertTrue(isOutside(game.getUnitBounds(), passenger, scout));
        }
    }

    @Test
    void passenger_that_leaves_by_the_lifecycle_frees_its_slot() {
        Game game = this.createGame(new StandardCargoSystem.Builder(), null);
        CargoSystem cargo = game.getSystem(CargoSystem.KEY);
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit scout = spawn(game, 0, this.scenario.getScout(), CONTAINER_X, CONTAINER_Y);
        Unit first = spawn(game, 0, this.scenario.getKeeper(), NEARBY_X, CONTAINER_Y);
        Unit second = spawn(game, 0, this.scenario.getKeeper(), CONTAINER_X, NEARBY_X);
        Unit third = spawn(game, 0, this.scenario.getKeeper(), NEARBY_X, NEARBY_X);

        for (Unit passenger : List.of(first, second, third)) {
            Assertions.assertTrue(cargo.load(passenger, scout));
        }

        lifecycle.exitContainer(second, UNLOAD_X, UNLOAD_X);

        Assertions.assertEquals(List.of(first, third), cargo.getPassengers(scout));

        lifecycle.remove(first, RemovalCause.DEATH);

        Assertions.assertEquals(List.of(third), cargo.getPassengers(scout));
        Assertions.assertEquals(SkirmishScenario.WORKER_CARGO_SIZE, cargo.getLoad(scout));

        lifecycle.remove(scout, RemovalCause.DEATH);

        Assertions.assertFalse(third.isInGame());
    }

    @Test
    void passenger_whose_removal_is_cancelled_with_its_container_frees_its_slot() {
        EventListenerFactory listeners = (context, events) -> events.addListener(UnitRemovingEvent.TYPE, event -> {
            if (event.getUnit().findType() == this.scenario.getKeeper()) {
                event.setCancelled(true);
            }
        });
        Game game = this.createGame(new StandardCargoSystem.Builder(), listeners);
        CargoSystem cargo = game.getSystem(CargoSystem.KEY);
        Unit scout = spawn(game, 0, this.scenario.getScout(), CONTAINER_X, CONTAINER_Y);
        Unit keeper = spawn(game, 0, this.scenario.getKeeper(), NEARBY_X, CONTAINER_Y);

        Assertions.assertTrue(cargo.load(keeper, scout));

        game.getUnitLifecycle().remove(scout, RemovalCause.DEATH);

        Assertions.assertFalse(scout.isInGame());
        Assertions.assertTrue(keeper.isInGame());
        Assertions.assertTrue(keeper.isInWorld());
        Assertions.assertNull(keeper.findContainer());
        Assertions.assertEquals(0, cargo.getPassengerCount(scout));
    }

    @Test
    void loading_listener_refuses_a_load_the_standard_rules_allow() {
        EventListenerFactory listeners = (context, events) -> events.addListener(UnitLoadingEvent.TYPE, event -> {
            if (event.getUnit().findType() == this.scenario.getKeeper()) {
                event.setRefusal(ActionVerdict.BUSY);
            }
        });
        Game game = this.createGame(new StandardCargoSystem.Builder(), listeners);
        CargoSystem cargo = game.getSystem(CargoSystem.KEY);
        Unit scout = spawn(game, 0, this.scenario.getScout(), CONTAINER_X, CONTAINER_Y);
        Unit keeper = spawn(game, 0, this.scenario.getKeeper(), NEARBY_X, CONTAINER_Y);
        Unit spearman = spawn(game, 0, this.scenario.getSpearman(), CONTAINER_X, NEARBY_X);
        Unit enemy = spawn(game, 1, this.scenario.getBrute(), NEARBY_X, NEARBY_X);

        Assertions.assertSame(ActionVerdict.BUSY, cargo.checkLoad(keeper, scout));
        Assertions.assertFalse(cargo.load(keeper, scout));
        Assertions.assertSame(ActionVerdict.INVALID_TARGET, cargo.checkLoad(enemy, scout));
        Assertions.assertTrue(cargo.load(spearman, scout));
    }

    @Test
    void snapshot_should_restore_the_passengers() throws IOException {
        Game game = this.createGame(new StandardCargoSystem.Builder(), null);
        CargoSystem cargo = game.getSystem(CargoSystem.KEY);
        Unit scout = spawn(game, 0, this.scenario.getScout(), CONTAINER_X, CONTAINER_Y);
        Unit first = spawn(game, 0, this.scenario.getKeeper(), NEARBY_X, CONTAINER_Y);
        Unit second = spawn(game, 0, this.scenario.getKeeper(), CONTAINER_X, NEARBY_X);

        Assertions.assertTrue(cargo.load(first, scout));
        Assertions.assertTrue(cargo.load(second, scout));

        StateSnapshot loaded = StateSnapshot.capture(game);
        long loadedHash = game.computeStateHash();

        Assertions.assertEquals(2, cargo.unloadAll(scout, NEARBY_X, CONTAINER_Y));
        Assertions.assertNotEquals(loadedHash, game.computeStateHash());

        loaded.restore(game);

        Assertions.assertEquals(loadedHash, game.computeStateHash());
        Assertions.assertEquals(List.of(first, second), cargo.getPassengers(scout));
        Assertions.assertSame(scout, second.findContainer());
    }

    @Test
    void game_without_cargo_system_has_none() {
        Game game = Game.create(this.scenario.createDefinition(SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES)).build(), this.createSetup());

        Assertions.assertNull(game.findSystem(CargoSystem.KEY));
    }

    private @NotNull Game createGame(StandardCargoSystem.@NotNull Builder cargo, @Nullable EventListenerFactory listeners) {
        GameDefinition.Builder builder = this.scenario.createDefinition(SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES))
                                                      .useSystem(CargoSystem.KEY, context -> cargo.build());

        if (listeners != null) {
            builder.addEventListeners(listeners);
        }

        return Game.create(builder.build(), this.createSetup());
    }

    private @NotNull GameSetup createSetup() {
        return new GameSetup.Builder(new MapReference("open", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, Team.NONE, 1, null))
                .build();
    }
}
