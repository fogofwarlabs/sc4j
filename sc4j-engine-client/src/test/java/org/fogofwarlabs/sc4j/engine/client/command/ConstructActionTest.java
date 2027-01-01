package org.fogofwarlabs.sc4j.engine.client.command;

import org.fogofwarlabs.sc4j.engine.client.input.KeyBindingTable;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.MapPopulator;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.ConstructBuildingCommandType;
import org.fogofwarlabs.sc4j.engine.production.ConstructionSystem;
import org.fogofwarlabs.sc4j.engine.production.StandardConstructionSystem;
import org.fogofwarlabs.sc4j.engine.rules.StandardOrder;
import org.fogofwarlabs.sc4j.engine.rules.StandardRulesetSettings;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Checks that {@link ConstructAction} submits the construction command at the pointed site and refuses a blocked site only when the construction
 * system checks the site on order.
 */
final class ConstructActionTest {
    private static final int COMMAND_ID = 5;
    private static final int GROUP_SIZE = 4;
    private static final int MAP_TILES = 24;
    private static final int GOLD = 1000;

    private static final int WORKER_X = 3 * SkirmishScenario.TILE_SIZE;
    private static final int WORKER_Y = 3 * SkirmishScenario.TILE_SIZE;
    private static final int BLOCKED_SITE_X = 10 * SkirmishScenario.TILE_SIZE;
    private static final int BLOCKED_SITE_Y = 10 * SkirmishScenario.TILE_SIZE;
    private static final int FREE_SITE_X = 16 * SkirmishScenario.TILE_SIZE;
    private static final int FREE_SITE_Y = 16 * SkirmishScenario.TILE_SIZE;

    /**
     * Executes every submitted command at once and counts the commands.
     */
    private static final class ExecutingSink implements CommandSink {
        private final @NotNull Game game;

        private int count;

        private ExecutingSink(@NotNull Game game) {
            this.game = game;

            this.count = 0;
        }

        @Override
        public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
            type.execute(this.game, player, command);
            this.count++;
        }
    }

    private final @NotNull SkirmishScenario scenario;

    ConstructActionTest() {
        this.scenario = new SkirmishScenario();
    }

    @Test
    void issue_should_refuse_a_blocked_site() {
        Game game = this.createGame();
        ConstructionSystem construction = game.getSystem(ConstructionSystem.KEY);
        Unit worker = this.createWorker(game);
        ExecutingSink sink = new ExecutingSink(game);
        ConstructAction action = this.createAction(game);

        Assertions.assertFalse(action.issue(this.createIssuer(game, sink, worker), CommandTarget.at(BLOCKED_SITE_X, BLOCKED_SITE_Y), false));
        Assertions.assertEquals(0, sink.count, "no command for a refused site");
        Assertions.assertNull(construction.findConstructionType(worker));

        Assertions.assertTrue(action.issue(this.createIssuer(game, sink, worker), CommandTarget.at(FREE_SITE_X, FREE_SITE_Y), false));
        Assertions.assertEquals(1, sink.count);
        Assertions.assertSame(this.scenario.getGranary(), construction.findConstructionType(worker));
    }

    @Test
    void issue_should_queue_a_construction_after_the_worker_s_orders() {
        Game game = this.createGame();
        ConstructionSystem construction = game.getSystem(ConstructionSystem.KEY);
        Unit worker = this.createWorker(game);
        ExecutingSink sink = new ExecutingSink(game);
        ConstructAction action = this.createAction(game);

        Assertions.assertTrue(action.issue(this.createIssuer(game, sink, worker), CommandTarget.at(FREE_SITE_X, FREE_SITE_Y), false));
        Assertions.assertTrue(action.issue(this.createIssuer(game, sink, worker), CommandTarget.at(FREE_SITE_X, FREE_SITE_Y), true));

        Assertions.assertEquals(2, sink.count);
        Assertions.assertSame(this.scenario.getGranary(), construction.findConstructionType(worker));
        Assertions.assertEquals(1, game.getSystem(OrderSystem.KEY).getQueuedOrderCount(worker), "the second construction waits in the queue");
    }

    private @NotNull ConstructAction createAction(@NotNull Game game) {
        return new ConstructAction(game, new ConstructBuildingCommandType(COMMAND_ID), this.scenario.getGranary());
    }

    private @NotNull CommandIssuer createIssuer(@NotNull Game game, @NotNull CommandSink sink, @NotNull Unit worker) {
        OrderedSelection selection = new OrderedSelection(GROUP_SIZE);

        selection.select(worker);

        return new StandardCommandIssuer(game.getPlayer(0), sink, selection, new KeyBindingTable<>(), (x, y) -> null);
    }

    /**
     * Spawns the worker of the local player with gold to build, and a building of the player on the blocked site.
     *
     * @param game the game
     * @return the worker
     */
    private @NotNull Unit createWorker(@NotNull Game game) {
        Player player = game.getPlayer(0);
        UnitType granary = this.scenario.getGranary();
        Unit worker = SkirmishScenario.spawnUnit(game, player, this.scenario.getKeeper(), WORKER_X, WORKER_Y);

        Assertions.assertNotNull(worker);
        Assertions.assertNotNull(SkirmishScenario.spawnUnit(game, player, granary, BLOCKED_SITE_X, BLOCKED_SITE_Y));

        game.getSystem(EconomySystem.KEY).setAmount(player, this.scenario.getGold(), GOLD);

        // The player sees the building from the first tick.
        new Simulation(game).tick();

        ConstructionSystem construction = game.getSystem(ConstructionSystem.KEY);

        Assertions.assertFalse(construction.checkConstruction(worker, granary, BLOCKED_SITE_X, BLOCKED_SITE_Y).isAllowed());
        Assertions.assertTrue(construction.checkConstruction(worker, granary, FREE_SITE_X, FREE_SITE_Y).isAllowed());

        return worker;
    }

    private @NotNull Game createGame() {
        MapModel map = SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES);
        StandardRulesetSettings settings = this.scenario.createSettings().build();
        GameDefinition.Builder builder = this.scenario.createDefinition(map, settings)
                                                      .setMapPopulator(MapPopulator.NONE)
                                                      .useSystem(ConstructionSystem.KEY, context -> new StandardConstructionSystem.Builder()
                                                              .setBuildOrder(settings.getOrders().getType(StandardOrder.BUILD))
                                                              .build());
        GameSetup setup = new GameSetup.Builder(new MapReference(map.getName(), 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, this.scenario.getWardens()))
                .build();

        return Game.create(builder.build(), setup);
    }
}
