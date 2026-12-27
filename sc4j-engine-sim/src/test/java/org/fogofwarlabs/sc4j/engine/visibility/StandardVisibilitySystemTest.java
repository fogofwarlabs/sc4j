package org.fogofwarlabs.sc4j.engine.visibility;

import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.value.CollisionShape;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.map.grid.IsometricGridTopology;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.spatial.TableUnitBounds;
import org.fogofwarlabs.sc4j.engine.spatial.UnitBounds;
import org.fogofwarlabs.sc4j.engine.spatial.UnitBoundsFactory;
import org.fogofwarlabs.sc4j.engine.terrain.GameTerrain;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainGrid;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the sight, exploration, elevation, topology, ground and cloaking rules of {@link StandardVisibilitySystem} in engine-only games.
 */
final class StandardVisibilitySystemTest {
    private static final int MAP_SIZE = 32;
    private static final int TILE_SIZE = SkirmishScenario.TILE_SIZE;
    private static final int SCOUT_SIGHT_RANGE = 4 * TILE_SIZE;
    private static final int TOWER_EXTENT = 48;
    private static final int UNIT_LIMIT = 4;
    private static final int MANY_PLAYERS = 70;

    private static final int DIAMOND_WIDTH = 64;
    private static final int DIAMOND_HEIGHT = 32;
    private static final int WALK_DIVISIONS = 4;

    private static final int ELEVATION_CHANGES = 600;
    private static final int COLUMN_STRIDE = 37;
    private static final int COLUMN_START = 5;
    private static final int ROW_STRIDE = 53;
    private static final int ROW_START = 11;
    private static final int ELEVATION_LEVELS = 3;
    private static final int @NotNull [] SCOUT_X = {160, 480, 800};
    private static final int @NotNull [] SCOUT_Y = {160, 512, 300};

    private static final @NotNull UnitType SCOUT = new UnitType(ContentId.of("test", "scout"));
    private static final @NotNull UnitType TOWER = new UnitType(ContentId.of("test", "tower"));

    /**
     * Reads the bounds of a tower around the unit position; no unit is placed.
     */
    private static final @NotNull UnitBounds UNPLACED_BOUNDS = new UnitBounds() {
        @Override
        public int getLeft(@NotNull Unit unit) {
            return unit.getPositionX() - TOWER_EXTENT;
        }

        @Override
        public int getTop(@NotNull Unit unit) {
            return unit.getPositionY() - TOWER_EXTENT;
        }

        @Override
        public int getRight(@NotNull Unit unit) {
            return unit.getPositionX() + TOWER_EXTENT;
        }

        @Override
        public int getBottom(@NotNull Unit unit) {
            return unit.getPositionY() + TOWER_EXTENT;
        }

        @Override
        public int getWidth(@NotNull Unit unit) {
            return 2 * TOWER_EXTENT + 1;
        }

        @Override
        public int getHeight(@NotNull Unit unit) {
            return 2 * TOWER_EXTENT + 1;
        }

        @Override
        public int getCenterX(@NotNull Unit unit) {
            return unit.getPositionX();
        }

        @Override
        public int getCenterY(@NotNull Unit unit) {
            return unit.getPositionY();
        }

        @Override
        public boolean isPlaced(@NotNull Unit unit) {
            return false;
        }
    };

    @Test
    void units_reveal_their_sight_to_their_owner() {
        Game game = createGame(SkirmishScenario.createOpenMap(MAP_SIZE, MAP_SIZE), 2);
        Simulation simulation = new Simulation(game);
        Unit unit = createUnit(game, 0, 160, 160);
        VisibilitySystem visibility = game.getSystem(VisibilitySystem.KEY);
        Player owner = game.getPlayer(0);
        Player other = game.getPlayer(1);

        simulation.tick();

        Assertions.assertEquals(SCOUT_SIGHT_RANGE, visibility.getSightRange(unit));
        Assertions.assertTrue(visibility.isVisible(owner, 160, 160));
        Assertions.assertTrue(visibility.isVisible(owner, 160 + SCOUT_SIGHT_RANGE - TILE_SIZE, 160));
        Assertions.assertFalse(visibility.isVisible(owner, 160 + SCOUT_SIGHT_RANGE + TILE_SIZE, 160));
        Assertions.assertFalse(visibility.isVisible(other, 160, 160));
        Assertions.assertTrue(visibility.isUnitVisible(owner, unit));

        unit.setPosition(800, 800);
        simulation.tick();

        Assertions.assertFalse(visibility.isVisible(owner, 160, 160));
        Assertions.assertTrue(visibility.isExplored(owner, 160, 160));
        Assertions.assertFalse(visibility.isExplored(other, 160, 160));
        Assertions.assertTrue(visibility.isVisible(owner, 800, 800));
    }

    @Test
    void higher_ground_hides_itself_and_what_lies_behind_it() {
        TerrainGrid terrain = SkirmishScenario.createOpenTerrain(MAP_SIZE, MAP_SIZE);
        GridTopology walkCells = terrain.getWalkGrid();

        for (int row = 0; row < walkCells.getRowCount(); row++) {
            for (int column = 6 * WALK_DIVISIONS; column < 7 * WALK_DIVISIONS; column++) {
                terrain.setElevation(column, row, 1);
            }
        }

        Game game = createGame(new MapModel.Builder("ridge", terrain).build(), 2);
        Simulation simulation = new Simulation(game);
        VisibilitySystem visibility = game.getSystem(VisibilitySystem.KEY);
        Player owner = game.getPlayer(0);

        createUnit(game, 0, 5 * TILE_SIZE + TILE_SIZE / 2, 16 * TILE_SIZE);
        simulation.tick();

        Assertions.assertTrue(visibility.isVisible(owner, 5 * TILE_SIZE + TILE_SIZE / 2, 16 * TILE_SIZE));
        Assertions.assertTrue(visibility.isVisible(owner, 2 * TILE_SIZE + TILE_SIZE / 2, 16 * TILE_SIZE));
        Assertions.assertFalse(visibility.isVisible(owner, 6 * TILE_SIZE + TILE_SIZE / 2, 16 * TILE_SIZE));
        Assertions.assertFalse(visibility.isVisible(owner, 7 * TILE_SIZE + TILE_SIZE / 2, 16 * TILE_SIZE));
        Assertions.assertFalse(visibility.isVisible(owner, 8 * TILE_SIZE + TILE_SIZE / 2, 16 * TILE_SIZE));
    }

    @Test
    void elevation_changes_during_a_game_give_the_sight_of_a_map_that_had_them_from_the_start() {
        TerrainGrid raised = SkirmishScenario.createOpenTerrain(MAP_SIZE, MAP_SIZE);
        GridTopology walkCells = raised.getWalkGrid();

        for (int change = 0; change < ELEVATION_CHANGES; change++) {
            raised.setElevation(findChangedColumn(walkCells, change), findChangedRow(walkCells, change), change % ELEVATION_LEVELS);
        }

        Game original = createGame(new MapModel.Builder("raised", raised).build(), 2);
        Game changed = createGame(SkirmishScenario.createOpenMap(MAP_SIZE, MAP_SIZE), 2);
        Simulation changedSimulation = new Simulation(changed);
        GameTerrain terrain = changed.getTerrain();

        for (int scout = 0; scout < SCOUT_X.length; scout++) {
            createUnit(original, scout % 2, SCOUT_X[scout], SCOUT_Y[scout]);
            createUnit(changed, scout % 2, SCOUT_X[scout], SCOUT_Y[scout]);
        }

        changedSimulation.tick();

        for (int change = 0; change < ELEVATION_CHANGES; change++) {
            terrain.setElevation(findChangedColumn(walkCells, change), findChangedRow(walkCells, change), change % ELEVATION_LEVELS);

            if (change == ELEVATION_CHANGES / 2) {
                changedSimulation.tick();
            }
        }

        changedSimulation.tick();
        new Simulation(original).tick();

        VisibilitySystem originalSight = original.getSystem(VisibilitySystem.KEY);
        VisibilitySystem changedSight = changed.getSystem(VisibilitySystem.KEY);

        for (int player = 0; player < 2; player++) {
            Player originalPlayer = original.getPlayer(player);
            Player changedPlayer = changed.getPlayer(player);

            for (int row = 0; row < walkCells.getRowCount(); row++) {
                for (int column = 0; column < walkCells.getColumnCount(); column++) {
                    int x = walkCells.getCenterX(column, row);
                    int y = walkCells.getCenterY(column, row);

                    Assertions.assertEquals(originalSight.isVisible(originalPlayer, x, y), changedSight.isVisible(changedPlayer, x, y));
                }
            }
        }
    }

    @Test
    void isometric_maps_reveal_their_diamond_cells() {
        IsometricGridTopology tiles = new IsometricGridTopology(DIAMOND_WIDTH, DIAMOND_HEIGHT, MAP_SIZE, MAP_SIZE);
        MapModel map = new MapModel.Builder("diamonds", new TerrainGrid(tiles, tiles.subdivide(WALK_DIVISIONS))).build();
        Game game = createGame(map, 2);
        Simulation simulation = new Simulation(game);
        VisibilitySystem visibility = game.getSystem(VisibilitySystem.KEY);
        Player owner = game.getPlayer(0);
        int centerX = tiles.getCenterX(MAP_SIZE / 2, MAP_SIZE / 2);
        int centerY = tiles.getCenterY(MAP_SIZE / 2, MAP_SIZE / 2);

        createUnit(game, 0, centerX, centerY);
        simulation.tick();

        Assertions.assertTrue(visibility.isVisible(owner, centerX, centerY));
        Assertions.assertTrue(visibility.isVisible(owner, centerX + SCOUT_SIGHT_RANGE - DIAMOND_WIDTH / 2, centerY));
        Assertions.assertTrue(visibility.isVisible(owner, centerX, centerY - SCOUT_SIGHT_RANGE + DIAMOND_HEIGHT / 2));
        Assertions.assertFalse(visibility.isVisible(owner, centerX + SCOUT_SIGHT_RANGE + DIAMOND_WIDTH, centerY));
        Assertions.assertFalse(visibility.isVisible(owner, centerX, centerY + SCOUT_SIGHT_RANGE + DIAMOND_HEIGHT));
        Assertions.assertFalse(visibility.isVisible(owner, 0, 0));
        Assertions.assertFalse(visibility.isVisible(game.getPlayer(1), centerX, centerY));
    }

    @Test
    void units_are_seen_when_any_cell_under_their_bounds_is_in_sight() {
        Game game = createGame(SkirmishScenario.createOpenMap(MAP_SIZE, MAP_SIZE), 2);
        Simulation simulation = new Simulation(game);
        VisibilitySystem visibility = game.getSystem(VisibilitySystem.KEY);
        Player owner = game.getPlayer(0);
        int sightEnd = 160 + SCOUT_SIGHT_RANGE;

        createUnit(game, 0, 160, 160);

        Unit tower = createUnit(game, 1, TOWER, sightEnd + TOWER_EXTENT - 1, 160);

        simulation.tick();

        Assertions.assertTrue(visibility.isVisible(owner, sightEnd - 1, 160));
        Assertions.assertFalse(visibility.isVisible(owner, sightEnd, 160));
        Assertions.assertFalse(visibility.isVisible(owner, tower.getPositionX(), tower.getPositionY()));
        Assertions.assertTrue(visibility.isUnitVisible(owner, tower), "the edge of the tower stands in sight");

        visibility.setCloaked(tower, true);

        Assertions.assertFalse(visibility.isUnitVisible(owner, tower), "an undetected tower stays hidden");

        visibility.setCloaked(tower, false);
        tower.setPosition(sightEnd + TOWER_EXTENT, 160);

        Assertions.assertFalse(visibility.isUnitVisible(owner, tower), "the tower stands next to the cells in sight");
    }

    @Test
    void units_without_placed_bounds_are_seen_at_their_position_only() {
        Game game = createGame(SkirmishScenario.createOpenMap(MAP_SIZE, MAP_SIZE), 2, created -> UNPLACED_BOUNDS);
        Simulation simulation = new Simulation(game);
        VisibilitySystem visibility = game.getSystem(VisibilitySystem.KEY);
        Player owner = game.getPlayer(0);
        int sightEnd = 160 + SCOUT_SIGHT_RANGE;

        createUnit(game, 0, 160, 160);

        Unit tower = createUnit(game, 1, TOWER, sightEnd, 160);

        simulation.tick();

        Assertions.assertFalse(visibility.isUnitVisible(owner, tower), "the bounds in sight do not count");

        tower.setPosition(sightEnd - 1, 160);

        Assertions.assertTrue(visibility.isUnitVisible(owner, tower));
    }

    @Test
    void units_on_isometric_maps_are_seen_when_any_diamond_cell_under_their_bounds_is_in_sight() {
        IsometricGridTopology tiles = new IsometricGridTopology(DIAMOND_WIDTH, DIAMOND_HEIGHT, MAP_SIZE, MAP_SIZE);
        MapModel map = new MapModel.Builder("diamonds", new TerrainGrid(tiles, tiles.subdivide(WALK_DIVISIONS))).build();
        Game game = createGame(map, 2);
        Simulation simulation = new Simulation(game);
        VisibilitySystem visibility = game.getSystem(VisibilitySystem.KEY);
        Player owner = game.getPlayer(0);
        int centerX = tiles.getCenterX(MAP_SIZE / 2, MAP_SIZE / 2);
        int centerY = tiles.getCenterY(MAP_SIZE / 2, MAP_SIZE / 2);
        int sightEnd = centerX + SCOUT_SIGHT_RANGE + DIAMOND_WIDTH / 2;

        createUnit(game, 0, centerX, centerY);

        Unit tower = createUnit(game, 1, TOWER, sightEnd + TOWER_EXTENT - 1, centerY);

        simulation.tick();

        Assertions.assertFalse(visibility.isVisible(owner, tower.getPositionX(), tower.getPositionY()));
        Assertions.assertTrue(visibility.isUnitVisible(owner, tower), "the edge of the tower stands in sight");

        tower.setPosition(sightEnd + TOWER_EXTENT + 1, centerY);

        Assertions.assertFalse(visibility.isUnitVisible(owner, tower), "the tower stands next to the cells in sight");
    }

    @Test
    void sight_reaches_players_beyond_one_word_of_player_bits() {
        Game game = createGame(SkirmishScenario.createOpenMap(MAP_SIZE, MAP_SIZE), MANY_PLAYERS);
        Simulation simulation = new Simulation(game);
        VisibilitySystem visibility = game.getSystem(VisibilitySystem.KEY);
        Player last = game.getPlayer(MANY_PLAYERS - 1);
        Unit unit = createUnit(game, MANY_PLAYERS - 1, 160, 160);

        simulation.tick();

        Assertions.assertTrue(visibility.isVisible(last, 160, 160));
        Assertions.assertTrue(visibility.isUnitVisible(last, unit));
        Assertions.assertFalse(visibility.isVisible(game.getPlayer(MANY_PLAYERS - 1 - Long.SIZE), 160, 160));
        Assertions.assertFalse(visibility.isVisible(game.getPlayer(0), 160, 160));
    }

    @Test
    void cloaked_units_are_detected_by_their_owner_only() {
        Game game = createGame(SkirmishScenario.createOpenMap(MAP_SIZE, MAP_SIZE), 2);
        Simulation simulation = new Simulation(game);
        Unit unit = createUnit(game, 0, 160, 160);
        Unit observer = createUnit(game, 1, 192, 160);
        VisibilitySystem visibility = game.getSystem(VisibilitySystem.KEY);

        simulation.tick();

        Assertions.assertTrue(visibility.isUnitVisible(game.getPlayer(1), unit));

        visibility.setCloaked(unit, true);

        Assertions.assertFalse(visibility.isUnitVisible(game.getPlayer(1), unit));
        Assertions.assertTrue(visibility.isUnitVisible(game.getPlayer(0), unit));
        Assertions.assertTrue(visibility.isUnitVisible(game.getPlayer(0), observer));
    }

    private static int findChangedColumn(@NotNull GridTopology walkCells, int change) {
        return (change * COLUMN_STRIDE + COLUMN_START) % walkCells.getColumnCount();
    }

    private static int findChangedRow(@NotNull GridTopology walkCells, int change) {
        return (change * ROW_STRIDE + ROW_START) % walkCells.getRowCount();
    }

    private static @NotNull Unit createUnit(@NotNull Game game, int playerIndex, int x, int y) {
        return createUnit(game, playerIndex, SCOUT, x, y);
    }

    private static @NotNull Unit createUnit(@NotNull Game game, int playerIndex, @NotNull UnitType type, int x, int y) {
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit unit = lifecycle.spawn(game.getPlayer(playerIndex), type, x, y);

        Assertions.assertNotNull(unit);

        lifecycle.complete(unit);

        return unit;
    }

    private static @NotNull Game createGame(@NotNull MapModel map, int playerCount) {
        return createGame(map, playerCount, game -> new TableUnitBounds(game.getContent()));
    }

    private static @NotNull Game createGame(@NotNull MapModel map, int playerCount, @NotNull UnitBoundsFactory boundsFactory) {
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                .setMaps(setup -> map)
                .setUnitBounds(boundsFactory)
                .useSystem(VisibilitySystem.KEY, context -> new StandardVisibilitySystem())
                .addTickPhase(VisibilitySystem.KEY);

        builder.getContent().register(SCOUT, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.SIGHT_RANGE, SCOUT_SIGHT_RANGE).build());
        builder.getContent().register(TOWER, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.COLLISION, CollisionShape.box(TOWER_EXTENT))
                                                                                        .build());

        GameSetup.Builder setup = new GameSetup.Builder(new MapReference(map.getName(), 0L, new byte[0]));

        for (int slot = 0; slot < playerCount; slot++) {
            setup.addPlayer(new PlayerSlot(slot, ControllerKind.HUMAN, Team.NONE, slot, null));
        }

        return Game.create(builder.build(), setup.build());
    }
}
