package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.engine.content.type.MovementLayer;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.PreplacedUnit;
import org.fogofwarlabs.sc4j.engine.map.StartLocation;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.map.grid.IsometricGridTopology;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainGrid;
import org.fogofwarlabs.sc4j.engine.trigger.StandardTriggerUtils;
import org.fogofwarlabs.sc4j.engine.visibility.VisibilitySystem;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests a full engine-only game on an isometric map: the map populator places the start units and the gold mines on diamond cells, and two engine
 * default computer players gather, build, train, path, collide and fight over the diamond grid until the annihilation triggers decide the game,
 * every unit staying on a cell of the map and every player seeing the cell of its start location.
 */
final class IsometricSkirmishTest {
    private static final long SEED = 0x1503_2026_1201L;
    private static final int TICK_LIMIT = 60000;
    private static final int CHECK_INTERVAL = 500;

    private static final int MAP_CELLS = 48;
    private static final int DIAMOND_WIDTH = 64;
    private static final int DIAMOND_HEIGHT = 32;
    private static final int WALK_DIVISIONS = 4;

    private static final int NEAR_START = 8;
    private static final int FAR_START = MAP_CELLS - 1 - NEAR_START;
    private static final int NEUTRAL_SLOT = 2;

    private static final int MINE_AMOUNT = 1500;
    private static final int @NotNull [][] MINE_OFFSETS = {{-5, 1}, {1, -5}, {-4, -4}};

    private final @NotNull SkirmishScenario scenario;

    IsometricSkirmishTest() {
        this.scenario = new SkirmishScenario();
    }

    @Test
    void two_computer_players_play_an_isometric_map_until_one_wins() {
        MapModel map = this.createMap();
        GridTopology cells = map.getTopology();
        GameSetup setup = new GameSetup.Builder(new MapReference(map.getName(), 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.COMPUTER, Team.NONE, 0, this.scenario.getWardens()))
                .addPlayer(new PlayerSlot(1, ControllerKind.COMPUTER, Team.NONE, 1, this.scenario.getRaiders()))
                .addPlayer(new PlayerSlot(NEUTRAL_SLOT, ControllerKind.NEUTRAL, Team.NONE, NEUTRAL_SLOT, null))
                .setSeed(SEED)
                .build();
        Game game = Game.create(this.scenario.createDefinition(map, StandardTriggerUtils.createAnnihilation()).build(), setup);
        Simulation simulation = new Simulation(game);
        VisibilitySystem visibility = game.getSystem(VisibilitySystem.KEY);

        Assertions.assertEquals(2 * (1 + 4) + 2 * MINE_OFFSETS.length, countUnits(game));

        simulation.tick();

        for (StartLocation start : map.getStartLocations()) {
            Assertions.assertTrue(visibility.isVisible(game.getPlayer(start.getSlotIndex()), start.getX(), start.getY()));
        }

        while (!game.getOutcome().isGameOver() && game.getClock().getGameTime() < TICK_LIMIT) {
            simulation.tick();

            if (game.getClock().getGameTime() % CHECK_INTERVAL == 0) {
                assertUnitsOnCells(game, cells);
            }
        }

        Assertions.assertTrue(game.getOutcome().isGameOver(), "the game is not decided after " + TICK_LIMIT + " ticks");
        Assertions.assertNotEquals(game.getOutcome().getOutcome(game.getPlayer(0)), game.getOutcome().getOutcome(game.getPlayer(1)));
    }

    private static int countUnits(@NotNull Game game) {
        EntityPool<Unit> units = game.getPool(Unit.KIND);
        int count = 0;

        for (Unit unit = units.findFirstUsed(); unit != null; unit = units.findNextUsed(unit)) {
            count++;
        }

        return count;
    }

    private static void assertUnitsOnCells(@NotNull Game game, @NotNull GridTopology cells) {
        EntityPool<Unit> units = game.getPool(Unit.KIND);

        for (Unit unit = units.findFirstUsed(); unit != null; unit = units.findNextUsed(unit)) {
            int column = cells.findColumn(unit.getPositionX(), unit.getPositionY());
            int row = cells.findRow(unit.getPositionX(), unit.getPositionY());

            Assertions.assertTrue(cells.contains(column, row), "unit " + unit.getIndex() + " at " + unit.getPositionX() + "," + unit.getPositionY());
        }
    }

    private @NotNull MapModel createMap() {
        IsometricGridTopology tiles = new IsometricGridTopology(DIAMOND_WIDTH, DIAMOND_HEIGHT, MAP_CELLS, MAP_CELLS);
        TerrainGrid terrain = new TerrainGrid(tiles, tiles.subdivide(WALK_DIVISIONS));
        GridTopology walkCells = terrain.getWalkGrid();

        for (int row = 0; row < walkCells.getRowCount(); row++) {
            for (int column = 0; column < walkCells.getColumnCount(); column++) {
                terrain.setPassable(MovementLayer.GROUND, column, row, true);
            }
        }

        for (int row = 0; row < MAP_CELLS; row++) {
            for (int column = 0; column < MAP_CELLS; column++) {
                terrain.setBuildable(column, row, true);
            }
        }

        MapModel.Builder builder = new MapModel.Builder("diamond skirmish", terrain)
                .addStartLocation(new StartLocation(0, tiles.getCenterX(NEAR_START, NEAR_START), tiles.getCenterY(NEAR_START, NEAR_START)))
                .addStartLocation(new StartLocation(1, tiles.getCenterX(FAR_START, FAR_START), tiles.getCenterY(FAR_START, FAR_START)));

        for (int[] offset : MINE_OFFSETS) {
            this.addMine(builder, tiles, NEAR_START + offset[0], NEAR_START + offset[1]);
            this.addMine(builder, tiles, FAR_START - offset[0], FAR_START - offset[1]);
        }

        return builder.build();
    }

    private void addMine(MapModel.@NotNull Builder builder, @NotNull GridTopology tiles, int column, int row) {
        builder.addPreplacedUnit(new PreplacedUnit(this.scenario.getGoldMine(), NEUTRAL_SLOT,
                                                   tiles.getCenterX(column, row), tiles.getCenterY(column, row),
                                                   this.scenario.getGold(), MINE_AMOUNT));
    }
}
