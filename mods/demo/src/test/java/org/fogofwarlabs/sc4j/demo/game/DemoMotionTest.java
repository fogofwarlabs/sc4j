package org.fogofwarlabs.sc4j.demo.game;

import org.fogofwarlabs.sc4j.demo.content.DemoContent;
import org.fogofwarlabs.sc4j.demo.map.DemoMaps;
import org.fogofwarlabs.sc4j.engine.collision.CollisionSystem;
import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.map.StartLocation;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.path.PathfindingSystem;
import org.fogofwarlabs.sc4j.engine.path.StandardPathfindingSystem;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests the motion of the demo's units on Ashen Ford: a group sent to one point settles there and then stands still (no unit is pushed to and
 * fro), a group sent across the map searches its path once on the order and rarely afterwards, so that the cost of a tick of a long move stays
 * near that of a short one, a scattered group attack-moved into the built base of a computer player searches few cells, and a unit that fights
 * an enemy in range stands where it is while a teammate presses in behind it.
 */
final class DemoMotionTest {
    private static final int GROUP_SIZE = 24;
    private static final int GROUP_X = 1600;
    private static final int GROUP_Y = 1250;

    private static final int GATHER_X = 1450;
    private static final int GATHER_Y = 1150;
    private static final int SETTLE_TICKS = 500;
    private static final int STILL_TICKS = 200;

    private static final int SHORT_TARGET_X = 1700;
    private static final int SHORT_TARGET_Y = 1450;
    private static final int LONG_TARGET_X = 300;
    private static final int LONG_TARGET_Y = 1700;
    private static final int MOVE_TICKS = 600;
    private static final int MAXIMUM_ORDER_SEARCHES = 4;
    private static final int MAXIMUM_SEARCHES_PER_UNIT = 2;
    private static final int MAXIMUM_COST_RATIO = 4;
    private static final int WARM_UP_RUNS = 2;

    private static final int BASE_BUILDING_TICKS = 12000;
    private static final int SCATTERED_GROUP_SIZE = 40;
    private static final int SCATTER_LEFT = 150;
    private static final int SCATTER_TOP = 150;
    private static final int SCATTER_SIZE = 600;
    private static final int SCATTER_STEP_X = 7919;
    private static final int SCATTER_STEP_Y = 104729;
    private static final int ATTACK_MOVE_TICKS = 300;
    private static final long MAXIMUM_ATTACK_MOVE_CELLS = 300000;

    private static final int FIGHT_X = 1000;
    private static final int FIGHT_Y = 900;
    private static final int ENEMY_OFFSET = 40;
    private static final int FIGHT_TICKS = 300;
    private static final int MINIMUM_FIGHTING_TICKS = 20;

    @Test
    void a_settled_group_stands_still() throws IOException {
        try (DemoGameScenario scenario = new DemoGameScenario()) {
            Game game = createGame(scenario);
            Simulation simulation = new Simulation(game);
            List<Unit> units = createGroup(scenario, game);
            OrderType move = scenario.getContent().getOrders().getMove();

            for (Unit unit : units) {
                game.getSystem(OrderSystem.KEY).assignOrder(unit, move, OrderTarget.ofPoint(GATHER_X, GATHER_Y));
            }

            runTicks(game, SETTLE_TICKS);

            int[] positionX = new int[units.size()];
            int[] positionY = new int[units.size()];

            for (int index = 0; index < units.size(); index++) {
                positionX[index] = units.get(index).getPositionX();
                positionY[index] = units.get(index).getPositionY();
            }

            for (int tick = 0; tick < STILL_TICKS; tick++) {
                simulation.tick();

                for (int index = 0; index < units.size(); index++) {
                    Unit unit = units.get(index);

                    Assertions.assertTrue(game.getSystem(MovementSystem.KEY).isAtDestination(unit), "unit " + unit.getIndex() + " arrived");
                    Assertions.assertEquals(positionX[index], unit.getPositionX(), "x of unit " + unit.getIndex() + " in tick " + tick);
                    Assertions.assertEquals(positionY[index], unit.getPositionY(), "y of unit " + unit.getIndex() + " in tick " + tick);
                }
            }
        }
    }

    @Test
    void a_long_group_move_searches_its_path_once_and_costs_about_a_short_one() throws IOException {
        try (DemoGameScenario scenario = new DemoGameScenario()) {
            long shortCost = 0;
            long longCost = 0;

            for (int run = 0; run <= WARM_UP_RUNS; run++) {
                shortCost = measureMove(scenario, SHORT_TARGET_X, SHORT_TARGET_Y);
                longCost  = measureMove(scenario, LONG_TARGET_X, LONG_TARGET_Y);
            }

            Assertions.assertTrue(longCost <= shortCost * MAXIMUM_COST_RATIO,
                                  "a long move costs " + longCost + " ns against " + shortCost + " ns of a short one");
        }
    }

    @Test
    void a_scattered_group_attack_moved_into_a_built_base_searches_few_cells() throws IOException {
        try (DemoGameScenario scenario = new DemoGameScenario()) {
            DemoContent content = scenario.getContent();
            MapReference map = scenario.getMaps().requireReference(DemoMaps.ASHEN_FORD);
            Game game = scenario.getGames().createGame(scenario.getGames().createPersonSetup(map, content.getDawnhold(), content.getCindermaw(), 1));
            StandardPathfindingSystem paths = (StandardPathfindingSystem) game.getSystem(PathfindingSystem.KEY);
            OrderType attackMove = content.getOrders().getAttackMove();
            StartLocation enemyStart = null;

            for (StartLocation location : scenario.getMaps().require(game.getSetup()).getStartLocations()) {
                if (location.getSlotIndex() == DemoGames.SECOND_SLOT) {
                    enemyStart = location;
                }
            }

            Assertions.assertNotNull(enemyStart);

            List<Unit> units = new ArrayList<>();

            runTicks(game, BASE_BUILDING_TICKS);

            for (int index = 0; index < SCATTERED_GROUP_SIZE; index++) {
                Unit unit = spawnUnit(game, game.getPlayer(0), content.requireUnitType(index % 3 == 2 ? "longeye" : "pikeward"),
                                      SCATTER_LEFT + index * SCATTER_STEP_X % SCATTER_SIZE, SCATTER_TOP + index * SCATTER_STEP_Y % SCATTER_SIZE);

                Assertions.assertNotNull(unit);
                units.add(unit);
            }

            for (Unit unit : units) {
                game.getSystem(OrderSystem.KEY).assignOrder(unit, attackMove, OrderTarget.ofPoint(enemyStart.getX(), enemyStart.getY()));
            }

            long cells = paths.getSearchedCellCount();

            runTicks(game, ATTACK_MOVE_TICKS);

            Assertions.assertTrue(paths.getSearchedCellCount() - cells <= MAXIMUM_ATTACK_MOVE_CELLS,
                                  "searched cells: " + (paths.getSearchedCellCount() - cells));
        }
    }

    @Test
    void a_fighting_unit_stands_still_while_a_teammate_presses_in_behind_it() throws IOException {
        try (DemoGameScenario scenario = new DemoGameScenario()) {
            Game game = createGame(scenario);
            Simulation simulation = new Simulation(game);
            UnitType pikeward = scenario.getContent().requireUnitType("pikeward");
            UnitType cleaver = scenario.getContent().requireUnitType("cleaver");
            Unit enemy = spawnUnit(game, game.getPlayer(1), cleaver, FIGHT_X + ENEMY_OFFSET, FIGHT_Y);
            Unit front = spawnUnit(game, game.getPlayer(0), pikeward, FIGHT_X, FIGHT_Y);
            Unit behind = spawnUnit(game, game.getPlayer(0), pikeward, FIGHT_X, FIGHT_Y);
            OrderType attack = scenario.getContent().getOrders().getAttack();
            int fightingTicks = 0;

            Assertions.assertNotNull(enemy);
            Assertions.assertNotNull(front);
            Assertions.assertNotNull(behind);

            simulation.tick();

            for (int tick = 0; tick < FIGHT_TICKS && game.getSystem(CombatSystem.KEY).getHitPoints(enemy) > 0 &&
                               game.getSystem(CombatSystem.KEY).getHitPoints(front) > 0; tick++) {
                boolean fighting = game.getSystem(OrderSystem.KEY).getOrderType(front) == attack &&
                                   game.getSystem(MovementSystem.KEY).isAtDestination(front);
                int frontX = front.getPositionX();
                int frontY = front.getPositionY();

                simulation.tick();

                if (fighting && game.getSystem(OrderSystem.KEY).getOrderType(front) == attack &&
                    game.getSystem(MovementSystem.KEY).isAtDestination(front)) {
                    fightingTicks++;

                    Assertions.assertEquals(frontX, front.getPositionX(), "x of the fighting unit in tick " + tick);
                    Assertions.assertEquals(frontY, front.getPositionY(), "y of the fighting unit in tick " + tick);
                }
            }

            Assertions.assertTrue(fightingTicks >= MINIMUM_FIGHTING_TICKS, "ticks the front unit fought: " + fightingTicks);
        }
    }

    /**
     * Sends a group to a point, checks its path searches and returns the simulation time of the move's ticks in nanoseconds.
     */
    private static long measureMove(@NotNull DemoGameScenario scenario, int targetX, int targetY) {
        Game game = createGame(scenario);
        Simulation simulation = new Simulation(game);
        List<Unit> units = createGroup(scenario, game);
        StandardPathfindingSystem paths = (StandardPathfindingSystem) game.getSystem(PathfindingSystem.KEY);
        OrderType move = scenario.getContent().getOrders().getMove();

        for (Unit unit : units) {
            game.getSystem(OrderSystem.KEY).assignOrder(unit, move, OrderTarget.ofPoint(targetX, targetY));
        }

        int searches = paths.getSearchCount();
        long start = System.nanoTime();

        simulation.tick();

        Assertions.assertTrue(paths.getSearchCount() - searches <= MAXIMUM_ORDER_SEARCHES,
                              "searches on the order tick: " + (paths.getSearchCount() - searches));

        runTicks(game, MOVE_TICKS - 1);

        long time = System.nanoTime() - start;

        Assertions.assertTrue(paths.getSearchCount() - searches <= GROUP_SIZE * MAXIMUM_SEARCHES_PER_UNIT,
                              "searches of the move: " + (paths.getSearchCount() - searches));

        return time;
    }

    private static @NotNull Game createGame(@NotNull DemoGameScenario scenario) {
        DemoContent content = scenario.getContent();
        MapReference map = scenario.getMaps().requireReference(DemoMaps.ASHEN_FORD);
        GameSetup setup = new GameSetup.Builder(map).addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, content.getDawnhold()))
                                                    .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, 1, 1, content.getCindermaw()))
                                                    .addPlayer(new PlayerSlot(2, ControllerKind.NEUTRAL, 2, 2, null))
                                                    .setSeed(1)
                                                    .build();

        return scenario.getGames().createGame(setup);
    }

    /**
     * Creates a group of Cindermaw cleavers, each at the free position nearest to the same point.
     */
    private static @NotNull List<@NotNull Unit> createGroup(@NotNull DemoGameScenario scenario, @NotNull Game game) {
        Player player = game.getPlayer(1);
        UnitType cleaver = scenario.getContent().requireUnitType("cleaver");
        List<Unit> units = new ArrayList<>();

        for (int index = 0; index < GROUP_SIZE; index++) {
            Unit unit = spawnUnit(game, player, cleaver, GROUP_X, GROUP_Y);

            Assertions.assertNotNull(unit);
            units.add(unit);
        }

        return units;
    }

    /**
     * Spawns a complete unit at the free position nearest to a point that the game's collision system finds.
     */
    private static @Nullable Unit spawnUnit(@NotNull Game game, @NotNull Player owner, @NotNull UnitType type, int x, int y) {
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit unit = lifecycle.spawn(owner, type, x, y, game.findSystem(CollisionSystem.KEY));

        if (unit != null) {
            lifecycle.complete(unit);
        }

        return unit;
    }

    private static void runTicks(@NotNull Game game, int count) {
        Simulation simulation = new Simulation(game);

        for (int tick = 0; tick < count; tick++) {
            simulation.tick();
        }
    }
}
