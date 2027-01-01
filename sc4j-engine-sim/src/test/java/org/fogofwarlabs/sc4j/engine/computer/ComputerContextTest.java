package org.fogofwarlabs.sc4j.engine.computer;

import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.rules.StandardOrder;
import org.fogofwarlabs.sc4j.engine.rules.StandardOrders;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that a computer player knows the units its player sees, or every unit when it is omniscient, and that it counts its own units by type.
 */
final class ComputerContextTest {
    private static final int MAP_TILES = 20;
    private static final int NEAR = 100;
    private static final int FAR = 600;

    private final @NotNull SkirmishScenario scenario;

    ComputerContextTest() {
        this.scenario = new SkirmishScenario();
    }

    @Test
    void a_computer_player_knows_what_its_player_sees_unless_omniscient() {
        Game game = this.createGame();
        StandardOrders orders = StandardOrders.find(game.getContent().getDefinition(), "test");
        OrderType gather = orders.getType(StandardOrder.GATHER);
        OrderType attackMove = orders.getType(StandardOrder.ATTACK_MOVE);
        ComputerSettings settings = new ComputerSettings.Builder(gather, attackMove).build();
        ComputerSettings omniscient = new ComputerSettings.Builder(gather, attackMove).setOmniscient(true).build();
        Unit own = SkirmishScenario.spawnUnit(game, game.getPlayer(0), this.scenario.getScout(), NEAR, NEAR);
        Unit enemy = SkirmishScenario.spawnUnit(game, game.getPlayer(1), this.scenario.getScout(), FAR, FAR);

        Assertions.assertNotNull(own);
        Assertions.assertNotNull(enemy);

        new Simulation(game).tick();

        ComputerContext context = new ComputerContext(game, game.getPlayer(0), settings);

        context.refresh();

        Assertions.assertTrue(context.isKnown(own));
        Assertions.assertFalse(context.isKnown(enemy));
        Assertions.assertTrue(new ComputerContext(game, game.getPlayer(0), omniscient).isKnown(enemy));
        Assertions.assertEquals(1, context.getCount(this.scenario.getScout()));
        Assertions.assertNull(context.findBase(), "no town hall");
    }

    private @NotNull Game createGame() {
        GameSetup setup = new GameSetup.Builder(new MapReference("open", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, this.scenario.getWardens()))
                .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, Team.NONE, 1, this.scenario.getRaiders()))
                .build();

        return Game.create(this.scenario.createDefinition(SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES)).build(), setup);
    }
}
