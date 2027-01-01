package org.fogofwarlabs.sc4j.engine.cargo;

import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.rules.StandardOrder;
import org.fogofwarlabs.sc4j.engine.rules.StandardOrders;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that the load order of the engine default ruleset brings a container and a unit together and loads the unit, whichever of the two
 * has the order, and ends when neither may board the other.
 */
final class LoadBehaviorTest {
    private static final int MAP_TILES = 32;
    private static final int TICK_LIMIT = 600;
    private static final int CONTAINER_X = 200;
    private static final int UNIT_X = 400;
    private static final int ROW_Y = 200;

    private static @NotNull Unit spawn(@NotNull Game game, int owner, @NotNull UnitType type, int x, int y) {
        Unit unit = SkirmishScenario.spawnUnit(game, game.getPlayer(owner), type, x, y);

        Assertions.assertNotNull(unit);

        return unit;
    }

    private static void runUntilLoaded(@NotNull Game game, @NotNull Unit unit) {
        Simulation simulation = new Simulation(game);

        for (int tick = 0; tick < TICK_LIMIT && unit.isInWorld(); tick++) {
            simulation.tick();
        }
    }

    private final @NotNull SkirmishScenario scenario;

    LoadBehaviorTest() {
        this.scenario = new SkirmishScenario();
    }

    @Test
    void container_walks_to_its_target_and_takes_it_in() {
        Game game = this.createGame();
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        StandardOrders standard = StandardOrders.find(game.getContent().getDefinition(), "test");
        Unit scout = spawn(game, 0, this.scenario.getScout(), CONTAINER_X, ROW_Y);
        Unit keeper = spawn(game, 0, this.scenario.getKeeper(), UNIT_X, ROW_Y);

        orders.assignOrder(scout, standard.getType(StandardOrder.LOAD), OrderTarget.ofUnit(keeper));
        runUntilLoaded(game, keeper);

        Assertions.assertSame(scout, keeper.findContainer());
        Assertions.assertSame(standard.getType(StandardOrder.IDLE), orders.findOrderType(scout));
        Assertions.assertSame(standard.getType(StandardOrder.IDLE), orders.findOrderType(keeper));
    }

    @Test
    void unit_walks_to_its_target_container_and_boards_it() {
        Game game = this.createGame();
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        StandardOrders standard = StandardOrders.find(game.getContent().getDefinition(), "test");
        Unit scout = spawn(game, 0, this.scenario.getScout(), CONTAINER_X, ROW_Y);
        Unit keeper = spawn(game, 0, this.scenario.getKeeper(), UNIT_X, ROW_Y);

        orders.assignOrder(keeper, standard.getType(StandardOrder.LOAD), OrderTarget.ofUnit(scout));
        runUntilLoaded(game, keeper);

        Assertions.assertSame(scout, keeper.findContainer());
        Assertions.assertSame(standard.getType(StandardOrder.IDLE), orders.findOrderType(keeper));
        Assertions.assertSame(standard.getType(StandardOrder.IDLE), orders.findOrderType(scout));
    }

    @Test
    void load_order_ends_when_neither_unit_may_board_the_other() {
        Game game = this.createGame();
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        StandardOrders standard = StandardOrders.find(game.getContent().getDefinition(), "test");
        Unit scout = spawn(game, 0, this.scenario.getScout(), CONTAINER_X, ROW_Y);
        Unit enemy = spawn(game, 1, this.scenario.getBrute(), UNIT_X, ROW_Y);

        orders.assignOrder(scout, standard.getType(StandardOrder.LOAD), OrderTarget.ofUnit(enemy));
        new Simulation(game).tick();

        Assertions.assertSame(standard.getType(StandardOrder.IDLE), orders.findOrderType(scout));
        Assertions.assertTrue(enemy.isInWorld());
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
