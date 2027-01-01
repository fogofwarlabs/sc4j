package org.fogofwarlabs.sc4j.engine.path;

import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.MovementLayer;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.value.CollisionShape;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventListenerFactory;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.spatial.UnitBounds;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainGrid;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the paths, the room and straight-walk queries and the failed-path event of {@link StandardPathfindingSystem} around terrain and
 * structures.
 */
final class StandardPathfindingSystemTest {
    private static final int TILE_SIZE = 32;
    private static final int WALK_CELL_SIZE = 8;
    private static final int MAP_TILES = 16;

    private static final int UNIT_LIMIT = 4;
    private static final int UNIT_EXTENT = 6;
    private static final int TOWER_EXTENT = 23;

    private static final int WALL_COLUMN = 8;
    private static final int WALL_END_ROW = 12;
    private static final int EXTENDED_WALL_END_ROW = 14;

    private static final int LEG_LIMIT = StandardPathfindingSystem.WAYPOINT_CAPACITY + 1;
    private static final int SAMPLE_DISTANCE = 2;
    private static final int MAXIMUM_DETOUR_CELLS = 1200;

    private static final int FIRST_LAKE_COLUMN = 1;
    private static final int SECOND_LAKE_COLUMN = 9;
    private static final int LAKE_WIDTH = 6;

    private final @NotNull UnitType soldier;
    private final @NotNull UnitType tower;
    private final @NotNull MovementLayer naval;
    private final @NotNull UnitType boat;

    StandardPathfindingSystemTest() {
        this.soldier = new UnitType(ContentId.of("test", "soldier"));
        this.tower   = new UnitType(ContentId.of("test", "tower"));
        this.naval   = new MovementLayer(ContentId.of("test", "naval"));
        this.boat    = new UnitType(ContentId.of("test", "boat"));
    }

    @Test
    void units_walk_around_a_wall_in_few_straight_legs_off_the_wall() {
        Game game = this.createGame(createWalledTerrain(WALL_END_ROW));
        Unit unit = this.createUnit(game, this.soldier, 2 * TILE_SIZE, 2 * TILE_SIZE);
        int targetX = (WALL_COLUMN + 4) * TILE_SIZE;
        int targetY = 2 * TILE_SIZE;
        List<int[]> waypoints = this.walkPath(game, unit, targetX, targetY);

        Assertions.assertTrue(waypoints.size() <= 4, "a few legs: " + waypoints.size());
        Assertions.assertArrayEquals(new int[]{targetX, targetY}, waypoints.getLast());

        int previousX = 2 * TILE_SIZE;
        int previousY = 2 * TILE_SIZE;
        int lowestY = previousY;

        for (int[] waypoint : waypoints) {
            this.assertLegClear(game, null, previousX, previousY, waypoint[0], waypoint[1]);

            previousX = waypoint[0];
            previousY = waypoint[1];
            lowestY   = Math.max(lowestY, previousY);
        }

        Assertions.assertTrue(lowestY >= WALL_END_ROW * TILE_SIZE, "the path goes around the end of the wall");
    }

    @Test
    void structures_block_their_cells_while_they_stand() {
        Game game = this.createGame(createWalledTerrain(0));
        Simulation simulation = new Simulation(game);
        Unit unit = this.createUnit(game, this.soldier, 2 * TILE_SIZE, 4 * TILE_SIZE);
        Unit structure = this.createUnit(game, this.tower, 6 * TILE_SIZE, 4 * TILE_SIZE);
        int targetX = 10 * TILE_SIZE;
        int targetY = 4 * TILE_SIZE;
        List<int[]> around = this.walkPath(game, unit, targetX, targetY);

        Assertions.assertTrue(around.size() >= 2, "the path bends around the structure");

        int previousX = 2 * TILE_SIZE;
        int previousY = 4 * TILE_SIZE;

        for (int[] waypoint : around) {
            this.assertLegClear(game, structure, previousX, previousY, waypoint[0], waypoint[1]);

            previousX = waypoint[0];
            previousY = waypoint[1];
        }

        List<int[]> onto = this.walkPath(game, this.createUnit(game, this.soldier, 2 * TILE_SIZE, 4 * TILE_SIZE),
                                         structure.getPositionX(), structure.getPositionY());

        Assertions.assertArrayEquals(new int[]{structure.getPositionX(), structure.getPositionY()}, onto.getLast(),
                                     "a destination on a structure is the last waypoint");

        game.getUnitLifecycle().remove(structure, RemovalCause.REMOVED);
        simulation.tick();
        unit.setPosition(2 * TILE_SIZE, 4 * TILE_SIZE);

        List<int[]> straight = this.walkPath(game, unit, targetX, targetY);

        Assertions.assertEquals(1, straight.size(), "without the structure the way is straight");
    }

    @Test
    void room_and_straight_walks_follow_terrain_and_standing_structures_and_failed_paths_are_announced() {
        List<String> failures = new ArrayList<>();
        Game game = this.createGame(createWalledTerrain(MAP_TILES), (context, events) -> events.addListener(PathFailedEvent.TYPE, event -> {
            failures.add(event.getUnit().getIndex() + " " + event.getDestinationX());
        }));
        Simulation simulation = new Simulation(game);
        Unit unit = this.createUnit(game, this.soldier, 2 * TILE_SIZE, 2 * TILE_SIZE);
        Unit structure = this.createUnit(game, this.tower, 4 * TILE_SIZE, 6 * TILE_SIZE);
        PathfindingSystem paths = game.getSystem(PathfindingSystem.KEY);
        int wallX = WALL_COLUMN * TILE_SIZE + WALK_CELL_SIZE / 2;
        int structureX = structure.getPositionX();
        int structureY = structure.getPositionY();

        Assertions.assertTrue(paths.hasRoom(unit, 2 * TILE_SIZE, 4 * TILE_SIZE));
        Assertions.assertFalse(paths.hasRoom(unit, wallX, 2 * TILE_SIZE), "a wall leaves no room");
        Assertions.assertFalse(paths.hasRoom(unit, structureX, structureY), "a structure leaves no room");
        Assertions.assertTrue(paths.isClear(unit, 2 * TILE_SIZE, 2 * TILE_SIZE, 2 * TILE_SIZE, 4 * TILE_SIZE));
        Assertions.assertFalse(paths.isClear(unit, 2 * TILE_SIZE, 2 * TILE_SIZE, (WALL_COLUMN + 4) * TILE_SIZE, 2 * TILE_SIZE));
        Assertions.assertFalse(paths.isClear(unit, TILE_SIZE, structureY, 7 * TILE_SIZE, structureY));

        game.getUnitLifecycle().enterContainer(structure, null);
        simulation.tick();

        Assertions.assertTrue(paths.hasRoom(unit, structureX, structureY), "a structure off the map is no obstacle");
        Assertions.assertTrue(paths.isClear(unit, TILE_SIZE, structureY, 7 * TILE_SIZE, structureY));

        Assertions.assertTrue(paths.updatePath(unit, 2 * TILE_SIZE, 4 * TILE_SIZE));
        Assertions.assertFalse(paths.updatePath(unit, (WALL_COLUMN + 4) * TILE_SIZE, 2 * TILE_SIZE));
        Assertions.assertEquals(List.of(unit.getIndex() + " " + (WALL_COLUMN + 4) * TILE_SIZE), failures);

        PathfindingSystem straight = new StraightLinePathfinding();

        Assertions.assertTrue(straight.hasRoom(unit, wallX, 2 * TILE_SIZE));
        Assertions.assertTrue(straight.isClear(unit, 2 * TILE_SIZE, 2 * TILE_SIZE, (WALL_COLUMN + 4) * TILE_SIZE, 2 * TILE_SIZE));
    }

    @Test
    void units_stop_short_of_unwalkable_terrain_and_miss_enclosed_areas() {
        Game game = this.createGame(createWalledTerrain(MAP_TILES));
        Unit unit = this.createUnit(game, this.soldier, 2 * TILE_SIZE, 2 * TILE_SIZE);
        PathfindingSystem paths = game.getSystem(PathfindingSystem.KEY);
        MutablePoint waypoint = new MutablePoint();
        int wallX = WALL_COLUMN * TILE_SIZE + WALK_CELL_SIZE / 2;

        Assertions.assertFalse(paths.isReachable(unit, (WALL_COLUMN + 4) * TILE_SIZE, 2 * TILE_SIZE));
        Assertions.assertFalse(paths.updatePath(unit, (WALL_COLUMN + 4) * TILE_SIZE, 2 * TILE_SIZE));
        Assertions.assertFalse(paths.getWaypoint(unit, waypoint));

        Assertions.assertTrue(paths.isReachable(unit, wallX, 2 * TILE_SIZE), "the nearest free cell of the wall is on the unit's side");
        Assertions.assertTrue(paths.updatePath(unit, wallX, 2 * TILE_SIZE));
        Assertions.assertTrue(paths.getWaypoint(unit, waypoint));
        Assertions.assertTrue(waypoint.getX() < WALL_COLUMN * TILE_SIZE, "the path ends before the wall");

        unit.setPosition(waypoint.getX(), waypoint.getY());

        Assertions.assertFalse(paths.updatePath(unit, wallX, 2 * TILE_SIZE), "a unit at the end of a short path has no path any more");

        paths.updatePath(unit, 2 * TILE_SIZE, 3 * TILE_SIZE);
        paths.releasePath(unit);

        Assertions.assertFalse(paths.getWaypoint(unit, waypoint));
    }

    @Test
    void a_search_around_the_end_of_a_wall_keeps_near_its_way() {
        Game game = this.createGame(createWalledTerrain(WALL_END_ROW));
        Unit unit = this.createUnit(game, this.soldier, 2 * TILE_SIZE, 2 * TILE_SIZE);
        StandardPathfindingSystem paths = (StandardPathfindingSystem) game.getSystem(PathfindingSystem.KEY);

        Assertions.assertTrue(paths.updatePath(unit, (WALL_COLUMN + 4) * TILE_SIZE, 2 * TILE_SIZE));
        Assertions.assertTrue(paths.getSearchedCellCount() <= MAXIMUM_DETOUR_CELLS, "searched cells: " + paths.getSearchedCellCount());
    }

    @Test
    void a_unit_whose_way_a_new_structure_cuts_searches_only_its_way_back_to_the_path() {
        long[] searchedCells = new long[2];

        for (int run = 0; run < searchedCells.length; run++) {
            Game game = this.createGame(createWalledTerrain(WALL_END_ROW));
            Simulation simulation = new Simulation(game);
            Unit unit = this.createUnit(game, this.soldier, 2 * TILE_SIZE, 10 * TILE_SIZE);
            StandardPathfindingSystem paths = (StandardPathfindingSystem) game.getSystem(PathfindingSystem.KEY);
            MutablePoint waypoint = new MutablePoint();
            int targetX = (WALL_COLUMN + 4) * TILE_SIZE;
            int targetY = 2 * TILE_SIZE;

            Assertions.assertTrue(paths.updatePath(unit, targetX, targetY));
            Assertions.assertTrue(paths.getWaypoint(unit, waypoint));

            Unit structure = this.createUnit(game, this.tower,
                                             (unit.getPositionX() + waypoint.getX()) / 2, (unit.getPositionY() + waypoint.getY()) / 2);

            simulation.tick();

            if (run == 1) {
                paths.releasePath(unit);
            }

            int searches = paths.getSearchCount();
            long cells = paths.getSearchedCellCount();

            Assertions.assertTrue(paths.updatePath(unit, targetX, targetY));
            Assertions.assertEquals(searches + 1, paths.getSearchCount());

            searchedCells[run] = paths.getSearchedCellCount() - cells;

            int previousX = unit.getPositionX();
            int previousY = unit.getPositionY();

            for (int[] leg : this.walkPath(game, unit, targetX, targetY)) {
                this.assertLegClear(game, structure, previousX, previousY, leg[0], leg[1]);

                previousX = leg[0];
                previousY = leg[1];
            }
        }

        Assertions.assertTrue(searchedCells[0] < searchedCells[1],
                              "the way back searched " + searchedCells[0] + " cells, a new path " + searchedCells[1]);
    }

    @Test
    void a_unit_that_searches_after_a_terrain_change_of_the_same_tick_gets_a_new_path() {
        List<Unit> units = new ArrayList<>();
        int targetX = (WALL_COLUMN + 4) * TILE_SIZE;
        int targetY = 2 * TILE_SIZE;
        Game game = this.createGame(createWalledTerrain(WALL_END_ROW), tickGame -> {
            PathfindingSystem paths = tickGame.getSystem(PathfindingSystem.KEY);

            Assertions.assertTrue(paths.updatePath(units.getFirst(), targetX, targetY));

            for (int walkY = WALL_END_ROW * TILE_SIZE / WALK_CELL_SIZE; walkY < EXTENDED_WALL_END_ROW * TILE_SIZE / WALK_CELL_SIZE; walkY++) {
                for (int walkX = WALL_COLUMN * TILE_SIZE / WALK_CELL_SIZE; walkX < (WALL_COLUMN + 1) * TILE_SIZE / WALK_CELL_SIZE; walkX++) {
                    tickGame.getTerrain().setPassable(MovementLayer.GROUND, walkX, walkY, false);
                }
            }

            Assertions.assertTrue(paths.updatePath(units.getLast(), targetX, targetY));
        });
        Unit second = this.createUnit(game, this.soldier, 6 * TILE_SIZE + WALK_CELL_SIZE, targetY);
        StandardPathfindingSystem paths = (StandardPathfindingSystem) game.getSystem(PathfindingSystem.KEY);
        MutablePoint waypoint = new MutablePoint();

        units.add(this.createUnit(game, this.soldier, 6 * TILE_SIZE, targetY));
        units.add(second);
        new Simulation(game).tick();

        Assertions.assertEquals(2, paths.getSearchCount(), "the path of the first unit is of the terrain before the change");
        Assertions.assertTrue(paths.getWaypoint(second, waypoint));

        this.assertLegClear(game, null, second.getPositionX(), second.getPositionY(), waypoint.getX(), waypoint.getY());
    }

    @Test
    void a_query_between_two_ticks_leaves_the_next_tick_as_it_is() {
        long unasked = this.runTowerTick(false);
        long asked = this.runTowerTick(true);

        Assertions.assertEquals(unasked, asked);
    }

    @Test
    void the_same_game_gives_the_same_paths() {
        List<List<int[]>> paths = new ArrayList<>();

        for (int run = 0; run < 2; run++) {
            Game game = this.createGame(createWalledTerrain(WALL_END_ROW));

            this.createUnit(game, this.tower, 4 * TILE_SIZE, 8 * TILE_SIZE);
            paths.add(this.walkPath(game, this.createUnit(game, this.soldier, TILE_SIZE, 10 * TILE_SIZE), 14 * TILE_SIZE, TILE_SIZE));
        }

        Assertions.assertEquals(paths.get(0).size(), paths.get(1).size());

        for (int index = 0; index < paths.get(0).size(); index++) {
            Assertions.assertArrayEquals(paths.get(0).get(index), paths.get(1).get(index));
        }
    }

    @Test
    void naval_units_path_over_the_water_of_their_layer_only() {
        Game game = this.createGame(this.createLakeTerrain());
        PathfindingSystem paths = game.getSystem(PathfindingSystem.KEY);
        TerrainGrid terrain = game.getMap().getTerrain();
        int lakeX = (FIRST_LAKE_COLUMN + 2) * TILE_SIZE;
        Unit boat = this.createUnit(game, this.boat, lakeX, 2 * TILE_SIZE);
        Unit walker = this.createUnit(game, this.soldier, (FIRST_LAKE_COLUMN + LAKE_WIDTH) * TILE_SIZE + TILE_SIZE / 2, 8 * TILE_SIZE);

        Assertions.assertTrue(paths.isReachable(boat, lakeX, (MAP_TILES - 3) * TILE_SIZE));
        Assertions.assertFalse(paths.isReachable(boat, (SECOND_LAKE_COLUMN + 2) * TILE_SIZE, 8 * TILE_SIZE));
        Assertions.assertTrue(paths.isReachable(walker, TILE_SIZE / 2, TILE_SIZE / 2));
        Assertions.assertTrue(paths.isReachable(walker, (MAP_TILES - 1) * TILE_SIZE + TILE_SIZE / 2, TILE_SIZE / 2));

        for (int[] waypoint : this.walkPath(game, boat, lakeX + 3 * TILE_SIZE, (MAP_TILES - 3) * TILE_SIZE)) {
            int column = terrain.getWalkGrid().findColumn(waypoint[0], waypoint[1]);
            int row = terrain.getWalkGrid().findRow(waypoint[0], waypoint[1]);

            Assertions.assertTrue(terrain.isPassable(this.naval, column, row), "a waypoint on land at " + waypoint[0] + "," + waypoint[1]);
        }
    }

    /**
     * Runs a tick, asks for room between the ticks or not, and runs a tick that builds a tower and searches a path past it.
     *
     * @param asked whether to ask between the ticks
     * @return the state hash after the second tick
     */
    private long runTowerTick(boolean asked) {
        List<Unit> units = new ArrayList<>();
        int unitY = 6 * TILE_SIZE;
        Game game = this.createGame(createWalledTerrain(WALL_END_ROW), tickGame -> {
            if (tickGame.getClock().getTick() == 1) {
                this.createUnit(tickGame, this.tower, 4 * TILE_SIZE, unitY);

                Assertions.assertTrue(tickGame.getSystem(PathfindingSystem.KEY).updatePath(units.getFirst(), 6 * TILE_SIZE, unitY));
            }
        });
        Simulation simulation = new Simulation(game);

        units.add(this.createUnit(game, this.soldier, 2 * TILE_SIZE, unitY));
        simulation.tick();

        if (asked) {
            Assertions.assertTrue(game.getSystem(PathfindingSystem.KEY).hasRoom(units.getFirst(), TILE_SIZE, TILE_SIZE));
        }

        simulation.tick();

        return game.computeSharedStateHash();
    }

    /**
     * Follows a unit's path by putting the unit on each waypoint in turn, and returns the waypoints up to the destination.
     */
    private @NotNull List<int[]> walkPath(@NotNull Game game, @NotNull Unit unit, int targetX, int targetY) {
        PathfindingSystem paths = game.getSystem(PathfindingSystem.KEY);
        MutablePoint waypoint = new MutablePoint();
        List<int[]> waypoints = new ArrayList<>();

        for (int leg = 0; leg < LEG_LIMIT; leg++) {
            Assertions.assertTrue(paths.updatePath(unit, targetX, targetY));
            Assertions.assertTrue(paths.getWaypoint(unit, waypoint));

            waypoints.add(new int[]{waypoint.getX(), waypoint.getY()});

            if (waypoint.getX() == targetX && waypoint.getY() == targetY) {
                return waypoints;
            }

            unit.setPosition(waypoint.getX(), waypoint.getY());
        }

        return Assertions.fail("The path does not reach the destination.");
    }

    /**
     * Checks that a unit of the soldier's size walking a leg keeps its bounds on ground-passable terrain of the game's map and off a structure.
     */
    private void assertLegClear(@NotNull Game game, @Nullable Unit structure, int fromX, int fromY, int toX, int toY) {
        TerrainGrid terrain = game.getMap().getTerrain();
        UnitBounds bounds = game.getUnitBounds();
        int distance = Math.max(Math.abs(toX - fromX), Math.abs(toY - fromY));
        int steps = Math.max(1, distance / SAMPLE_DISTANCE);

        for (int step = 0; step <= steps; step++) {
            int x = fromX + (toX - fromX) * step / steps;
            int y = fromY + (toY - fromY) * step / steps;

            for (int cornerY = y - UNIT_EXTENT; cornerY <= y + UNIT_EXTENT; cornerY += 2 * UNIT_EXTENT) {
                for (int cornerX = x - UNIT_EXTENT; cornerX <= x + UNIT_EXTENT; cornerX += 2 * UNIT_EXTENT) {
                    Assertions.assertTrue(terrain.isPassable(MovementLayer.GROUND, cornerX / WALK_CELL_SIZE, cornerY / WALK_CELL_SIZE),
                                          "the leg to " + toX + "," + toY + " reaches impassable terrain at " + cornerX + "," + cornerY);
                }
            }

            if (structure != null && (step < steps || toX != structure.getPositionX() || toY != structure.getPositionY())) {
                boolean inside = bounds.getLeft(structure) <= x && x <= bounds.getRight(structure) &&
                                 bounds.getTop(structure) <= y && y <= bounds.getBottom(structure);

                Assertions.assertFalse(inside, "the leg to " + toX + "," + toY + " crosses the structure at " + x + "," + y);
            }
        }
    }

    /**
     * Creates a ground-passable terrain with a wall of impassable tiles in tile column {@link #WALL_COLUMN} from the top down to the given row.
     */
    private static @NotNull TerrainGrid createWalledTerrain(int wallEndRow) {
        TerrainGrid terrain = SkirmishScenario.createOpenTerrain(MAP_TILES, MAP_TILES);

        for (int walkY = 0; walkY < terrain.getWalkGrid().getRowCount(); walkY++) {
            for (int walkX = 0; walkX < terrain.getWalkGrid().getColumnCount(); walkX++) {
                boolean wall = walkX * WALK_CELL_SIZE / TILE_SIZE == WALL_COLUMN && walkY * WALK_CELL_SIZE / TILE_SIZE < wallEndRow;

                terrain.setPassable(MovementLayer.GROUND, walkX, walkY, !wall);
            }
        }

        return terrain;
    }

    /**
     * Creates a ground-passable terrain with two lakes of naval-passable water, {@link #LAKE_WIDTH} tiles wide, from tile row {@code 1} to the row
     * before the last, separated by land.
     */
    private @NotNull TerrainGrid createLakeTerrain() {
        TerrainGrid terrain = SkirmishScenario.createOpenTerrain(MAP_TILES, MAP_TILES);

        for (int walkY = 0; walkY < terrain.getWalkGrid().getRowCount(); walkY++) {
            for (int walkX = 0; walkX < terrain.getWalkGrid().getColumnCount(); walkX++) {
                int column = walkX * WALK_CELL_SIZE / TILE_SIZE;
                int row = walkY * WALK_CELL_SIZE / TILE_SIZE;
                boolean water = row >= 1 && row < MAP_TILES - 1 &&
                                (column >= FIRST_LAKE_COLUMN && column < FIRST_LAKE_COLUMN + LAKE_WIDTH ||
                                 column >= SECOND_LAKE_COLUMN && column < SECOND_LAKE_COLUMN + LAKE_WIDTH);

                terrain.setPassable(MovementLayer.GROUND, walkX, walkY, !water);
                terrain.setPassable(this.naval, walkX, walkY, water);
            }
        }

        return terrain;
    }

    private @NotNull Unit createUnit(@NotNull Game game, @NotNull UnitType type, int x, int y) {
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit unit = lifecycle.spawn(game.getPlayer(0), type, x, y);

        Assertions.assertNotNull(unit);

        lifecycle.complete(unit);

        return unit;
    }

    private @NotNull Game createGame(@NotNull TerrainGrid terrain) {
        return this.createGame(terrain, (context, events) -> {
        });
    }

    private @NotNull Game createGame(@NotNull TerrainGrid terrain, @NotNull EventListenerFactory listeners) {
        return this.createGame(terrain, listeners, game -> {
        });
    }

    private @NotNull Game createGame(@NotNull TerrainGrid terrain, @NotNull TickPhase phase) {
        return this.createGame(terrain, (context, events) -> {
        }, phase);
    }

    private @NotNull Game createGame(@NotNull TerrainGrid terrain, @NotNull EventListenerFactory listeners, @NotNull TickPhase phase) {
        MapModel map = new MapModel.Builder("walled", terrain).build();
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                .setMaps(setup -> map)
                .useSystem(PathfindingSystem.KEY, context -> new StandardPathfindingSystem())
                .addTickPhase(phase)
                .addEventListeners(listeners);

        builder.getContent().register(this.soldier,
                                      new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.COLLISION, CollisionShape.box(UNIT_EXTENT))
                                                                                 .build());
        builder.getContent().register(this.naval);
        builder.getContent().register(this.boat,
                                      new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.MOVEMENT_LAYER, this.naval)
                                                                                 .set(UnitProperties.COLLISION, CollisionShape.box(UNIT_EXTENT))
                                                                                 .build());
        builder.getContent().register(this.tower,
                                      new TypeDefinition.Builder<>(UnitType.KIND).add(UnitProperties.TAGS, UnitTag.STRUCTURE)
                                                                                 .set(UnitProperties.COLLISION, CollisionShape.box(TOWER_EXTENT))
                                                                                 .build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .build();

        return Game.create(builder.build(), setup);
    }
}
