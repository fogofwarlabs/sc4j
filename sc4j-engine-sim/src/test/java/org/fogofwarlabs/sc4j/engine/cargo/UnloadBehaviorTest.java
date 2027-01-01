package org.fogofwarlabs.sc4j.engine.cargo;

import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.rules.StandardOrder;
import org.fogofwarlabs.sc4j.engine.rules.StandardOrders;
import org.fogofwarlabs.sc4j.engine.rules.StandardRulesetSettings;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests that the unload order of the engine default ruleset takes a container to its target point and sets every passenger down there.
 */
final class UnloadBehaviorTest {
    private static final int MAP_TILES = 32;
    private static final int TICK_LIMIT = 600;
    private static final int CONTAINER_X = 200;
    private static final int UNLOAD_X = 600;
    private static final int ROW_Y = 200;
    private static final int NEAR_DISTANCE = 96;

    private static @NotNull Unit spawn(@NotNull Game game, @NotNull UnitType type, int x, int y) {
        Unit unit = SkirmishScenario.spawnUnit(game, game.getPlayer(0), type, x, y);

        Assertions.assertNotNull(unit);

        return unit;
    }

    private final @NotNull SkirmishScenario scenario;

    UnloadBehaviorTest() {
        this.scenario = new SkirmishScenario();
    }

    @Test
    void container_goes_to_the_point_and_sets_every_passenger_down() {
        Game game = this.createGame();
        CargoSystem cargo = game.getSystem(CargoSystem.KEY);
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        StandardOrders standard = StandardOrders.find(game.getContent().getDefinition(), "test");
        Simulation simulation = new Simulation(game);
        Unit scout = spawn(game, this.scenario.getScout(), CONTAINER_X, ROW_Y);
        List<Unit> passengers = List.of(spawn(game, this.scenario.getKeeper(), CONTAINER_X + 40, ROW_Y),
                                        spawn(game, this.scenario.getKeeper(), CONTAINER_X, ROW_Y + 40));

        for (Unit passenger : passengers) {
            Assertions.assertTrue(cargo.load(passenger, scout));
        }

        orders.assignOrder(scout, standard.getType(StandardOrder.UNLOAD), OrderTarget.ofPoint(UNLOAD_X, ROW_Y));

        for (int tick = 0; tick < TICK_LIMIT && cargo.getPassengerCount(scout) > 0; tick++) {
            simulation.tick();
        }

        Assertions.assertEquals(0, cargo.getPassengerCount(scout));
        Assertions.assertSame(standard.getType(StandardOrder.IDLE), orders.findOrderType(scout));
        Assertions.assertTrue(Math.abs(scout.getPositionX() - UNLOAD_X) <= StandardRulesetSettings.DEFAULT_ARRIVAL_DISTANCE);

        for (Unit passenger : passengers) {
            Assertions.assertTrue(passenger.isInWorld());
            Assertions.assertTrue(Math.abs(passenger.getPositionX() - UNLOAD_X) <= NEAR_DISTANCE);
        }
    }

    @Test
    void unload_order_of_an_empty_container_ends_at_once() {
        Game game = this.createGame();
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        StandardOrders standard = StandardOrders.find(game.getContent().getDefinition(), "test");
        Unit scout = spawn(game, this.scenario.getScout(), CONTAINER_X, ROW_Y);

        orders.assignOrder(scout, standard.getType(StandardOrder.UNLOAD), OrderTarget.ofPoint(UNLOAD_X, ROW_Y));
        new Simulation(game).tick();

        Assertions.assertSame(standard.getType(StandardOrder.IDLE), orders.findOrderType(scout));
        Assertions.assertEquals(CONTAINER_X, scout.getPositionX());
    }

    private @NotNull Game createGame() {
        GameDefinition.Builder builder = this.scenario.createDefinition(SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES))
                                                      .useSystem(CargoSystem.KEY, context -> new StandardCargoSystem.Builder().build());
        GameSetup setup = new GameSetup.Builder(new MapReference("open", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, Team.NONE, 1, null))
                .build();

        return Game.create(builder.build(), setup);
    }
}
