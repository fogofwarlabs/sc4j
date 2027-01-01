package org.fogofwarlabs.sc4j.engine.movement;

import org.fogofwarlabs.sc4j.engine.collision.CollisionSystem;
import org.fogofwarlabs.sc4j.engine.collision.StandardCollisionSystem;
import org.fogofwarlabs.sc4j.engine.content.definition.MotionProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.MotionProfile;
import org.fogofwarlabs.sc4j.engine.content.type.MovementLayer;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.math.FixedPointUtils;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.fogofwarlabs.sc4j.engine.path.PathFailedEvent;
import org.fogofwarlabs.sc4j.engine.path.PathfindingSystem;
import org.fogofwarlabs.sc4j.engine.path.StandardPathfindingSystem;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.spatial.SpatialIndex;
import org.fogofwarlabs.sc4j.engine.spatial.StandardSpatialIndex;
import org.fogofwarlabs.sc4j.engine.spatial.UnitBounds;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainGrid;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that the {@link StandardMovementSystem} moves, stops, turns and paths units, asks about each step and changes motion at once, and that the
 * engine default collision system finds free positions.
 */
final class StandardMovementSystemTest {
    private static final int UNIT_LIMIT = 4;
    private static final int HALF_SIZE = 4;
    private static final int UNIT_SIZE = 2 * HALF_SIZE + 1;
    private static final int SEARCH_DISTANCE = 64;
    private static final int FRAME_LIMIT = 200;

    private static final int TILE_SIZE = 32;
    private static final int WALK_CELL_SIZE = 8;
    private static final int MAP_TILES = 8;
    private static final int WALL_TILE = 4;
    private static final int WALL_LENGTH = 6;
    private static final int PATH_TICK_LIMIT = 1000;

    private static final int TOP_SPEED = 512;
    private static final int ACCELERATION = 64;
    private static final int STOPPING_DISTANCE = 2048;
    private static final int TURN_RATE = 40;

    private static final int DIRECTION_RIGHT = SkirmishScenario.MOTION_MODEL.getDirectionResolution().getStepCount() / 4;
    private static final int DIRECTION_LEFT = SkirmishScenario.MOTION_MODEL.getDirectionResolution().getStepCount() * 3 / 4;

    private static final @NotNull MotionProfile WALKER = new MotionProfile(ContentId.of("test", "walker"));
    private static final @NotNull UnitType SOLDIER = new UnitType(ContentId.of("test", "soldier"));

    /**
     * Reads square bounds around the unit position; a unit is placed once it has an owner.
     */
    private static final @NotNull UnitBounds SQUARE_BOUNDS = new UnitBounds() {
        @Override
        public int getLeft(@NotNull Unit unit) {
            return unit.getPositionX() - HALF_SIZE;
        }

        @Override
        public int getTop(@NotNull Unit unit) {
            return unit.getPositionY() - HALF_SIZE;
        }

        @Override
        public int getRight(@NotNull Unit unit) {
            return unit.getPositionX() + HALF_SIZE;
        }

        @Override
        public int getBottom(@NotNull Unit unit) {
            return unit.getPositionY() + HALF_SIZE;
        }

        @Override
        public int getWidth(@NotNull Unit unit) {
            return UNIT_SIZE;
        }

        @Override
        public int getHeight(@NotNull Unit unit) {
            return UNIT_SIZE;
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
            return unit.findOwner() != null;
        }
    };

    private static int runUntilArrived(@NotNull Game game, @NotNull Unit unit) {
        Simulation simulation = new Simulation(game);
        MotionState motion = game.getSystem(MovementSystem.KEY).findMotionState();

        int maximumSpeed = 0;

        for (int tick = 0; tick < FRAME_LIMIT && !game.getSystem(MovementSystem.KEY).isAtDestination(unit); tick++) {
            simulation.tick();

            maximumSpeed = Math.max(maximumSpeed, motion.getCurrentSpeed(unit));
        }

        return maximumSpeed;
    }

    private static @NotNull Unit createUnit(@NotNull Game game, int x, int y) {
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit unit = lifecycle.spawn(game.getPlayer(0), SOLDIER, x, y);

        Assertions.assertNotNull(unit);

        lifecycle.complete(unit);

        return unit;
    }

    /**
     * Creates a ground-passable terrain with a wall of impassable tiles in tile column {@link #WALL_TILE} from the top down to the given length.
     */
    private static @NotNull TerrainGrid createWalledTerrain(int wallLength) {
        TerrainGrid terrain = SkirmishScenario.createOpenTerrain(MAP_TILES, MAP_TILES);

        for (int walkY = 0; walkY < terrain.getWalkGrid().getRowCount(); walkY++) {
            for (int walkX = 0; walkX < terrain.getWalkGrid().getColumnCount(); walkX++) {
                boolean wall = walkX * WALK_CELL_SIZE / TILE_SIZE == WALL_TILE && walkY * WALK_CELL_SIZE / TILE_SIZE < wallLength;

                terrain.setPassable(MovementLayer.GROUND, walkX, walkY, !wall);
            }
        }

        return terrain;
    }

    private static @NotNull Game createPathGame(@NotNull TerrainGrid terrain) {
        return buildGame(createPathBuilder(), terrain);
    }

    private static @NotNull GameDefinition.Builder createPathBuilder() {
        return new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                .useSystem(SpatialIndex.KEY, context -> new StandardSpatialIndex())
                .useSystem(PathfindingSystem.KEY, context -> new StandardPathfindingSystem())
                .useSystem(MovementSystem.KEY, context -> new StandardMovementSystem(SkirmishScenario.MOTION_MODEL))
                .addTickPhase(MovementSystem.KEY);
    }

    private static @NotNull Game createGame() {
        return createGame(null);
    }

    private static @NotNull Game createGame(@Nullable TerrainGrid terrain) {
        return buildGame(createBuilder(), terrain);
    }

    private static @NotNull GameDefinition.Builder createBuilder() {
        return new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                .useSystem(SpatialIndex.KEY, context -> new StandardSpatialIndex())
                .useSystem(MovementSystem.KEY, context -> new StandardMovementSystem(SkirmishScenario.MOTION_MODEL))
                .useSystem(CollisionSystem.KEY, context -> new StandardCollisionSystem(SEARCH_DISTANCE))
                .addTickPhase(MovementSystem.KEY);
    }

    /**
     * Builds a game of the definition with the square unit bounds, on a map of the terrain if there is one.
     */
    private static @NotNull Game buildGame(@NotNull GameDefinition.Builder builder, @Nullable TerrainGrid terrain) {
        builder.setUnitBounds(content -> SQUARE_BOUNDS);

        if (terrain != null) {
            MapModel map = new MapModel.Builder("walled", terrain).build();

            builder.setMaps(setup -> map);
        }

        builder.getContent().register(WALKER,
                                      new TypeDefinition.Builder<>(MotionProfile.KIND).set(MotionProperties.TOP_SPEED, TOP_SPEED)
                                                                                      .set(MotionProperties.ACCELERATION, ACCELERATION)
                                                                                      .set(MotionProperties.STOPPING_DISTANCE, STOPPING_DISTANCE)
                                                                                      .set(MotionProperties.TURN_RATE, TURN_RATE)
                                                                                      .build());
        builder.getContent().register(SOLDIER, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.MOTION_PROFILE, WALKER).build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .build();

        return Game.create(builder.build(), setup);
    }

    @Test
    void units_accelerate_to_their_destination_and_stop_there() {
        Game game = createGame();
        Unit unit = createUnit(game, 10, 10);
        MovementSystem movement = game.getSystem(MovementSystem.KEY);
        MotionState motion = movement.findMotionState();

        movement.setDestination(unit, 120, 10);

        Assertions.assertFalse(movement.isAtDestination(unit));

        int maximumSpeed = runUntilArrived(game, unit);

        Assertions.assertEquals(120, unit.getPositionX());
        Assertions.assertEquals(10, unit.getPositionY());
        Assertions.assertEquals(TOP_SPEED, maximumSpeed);
        Assertions.assertEquals(DIRECTION_RIGHT, motion.getMovementDirection(unit).getStep());
        Assertions.assertTrue(movement.isAtDestination(unit));
    }

    @Test
    void stopped_units_stand_still_and_turn_to_a_direction_or_at_once() {
        Game game = createGame();
        Simulation simulation = new Simulation(game);
        Unit unit = createUnit(game, 50, 50);
        MovementSystem movement = game.getSystem(MovementSystem.KEY);
        MotionState motion = movement.findMotionState();

        movement.setDestination(unit, 50, 150);
        simulation.tick();
        simulation.tick();
        movement.stop(unit);

        int stoppedX = unit.getPositionX();
        int stoppedY = unit.getPositionY();

        movement.turnTo(unit, motion.getDirectionResolution().get(DIRECTION_LEFT));

        for (int tick = 0; tick < FRAME_LIMIT; tick++) {
            simulation.tick();
        }

        Assertions.assertEquals(stoppedX, unit.getPositionX());
        Assertions.assertEquals(stoppedY, unit.getPositionY());
        Assertions.assertEquals(DIRECTION_LEFT, motion.getHeading(unit).getStep());
        Assertions.assertTrue(movement.isAtDestination(unit));

        movement.setHeading(unit, motion.getDirectionResolution().get(DIRECTION_RIGHT));

        for (int tick = 0; tick < FRAME_LIMIT; tick++) {
            simulation.tick();
        }

        Assertions.assertEquals(DIRECTION_RIGHT, motion.getHeading(unit).getStep(), "a unit turned at once keeps facing the direction");
        Assertions.assertEquals(stoppedX, unit.getPositionX());
    }

    @Test
    void following_units_reach_their_target() {
        Game game = createGame();
        Unit unit = createUnit(game, 10, 10);
        Unit target = createUnit(game, 80, 90);

        game.getSystem(MovementSystem.KEY).setTargetUnit(unit, target);
        runUntilArrived(game, unit);

        Assertions.assertEquals(80, unit.getPositionX());
        Assertions.assertEquals(90, unit.getPositionY());
    }

    @Test
    void collision_default_finds_free_positions_and_movement_makes_units_immovable() {
        Game game = createGame();
        Simulation simulation = new Simulation(game);
        Unit blocker = createUnit(game, 100, 100);
        Unit unit = createUnit(game, 10, 10);
        CollisionSystem collision = game.getSystem(CollisionSystem.KEY);
        MovementSystem movement = game.getSystem(MovementSystem.KEY);
        MotionState motion = movement.findMotionState();
        MutablePoint position = new MutablePoint();

        Assertions.assertTrue(collision.isBlocking(unit, blocker));
        Assertions.assertFalse(collision.isBlocking(unit, unit));
        Assertions.assertTrue(collision.findFreePosition(unit, 40, 40, position));
        Assertions.assertEquals(40, position.getX());
        Assertions.assertEquals(40, position.getY());
        Assertions.assertTrue(collision.findFreePosition(unit, 100, 100, position));
        Assertions.assertEquals(100 - UNIT_SIZE, position.getX());
        Assertions.assertEquals(100 - UNIT_SIZE, position.getY());

        movement.setDestination(unit, 60, 10);
        simulation.tick();
        movement.setImmovable(unit, true);

        Assertions.assertTrue(movement.isImmovable(unit));
        Assertions.assertTrue(motion.isImmovable(unit));
        Assertions.assertEquals(0, motion.getCurrentSpeed(unit));
        Assertions.assertTrue(movement.isAtDestination(unit));

        movement.setDestination(unit, 60, 10);

        Assertions.assertFalse(movement.isImmovable(unit));

        movement.setImmovable(unit, true);
        movement.setImmovable(unit, false);

        Assertions.assertFalse(movement.isImmovable(unit));
    }

    @Test
    void stepping_listeners_cancel_or_move_the_step_of_a_unit() {
        int[] mode = {0};
        Game game = buildGame(createBuilder().addInitializer(created -> created.getEvents().addListener(UnitSteppingEvent.TYPE, event -> {
            if (mode[0] == 1) {
                event.setCancelled(true);
            } else if (mode[0] == 2) {
                event.setPosition(event.getPositionX(), 30);
            }
        })), null);
        Simulation simulation = new Simulation(game);
        Unit unit = createUnit(game, 10, 10);
        MovementSystem movement = game.getSystem(MovementSystem.KEY);
        MotionState motion = movement.findMotionState();
        int fixedX = motion.getFixedPositionX(unit);

        movement.setDestination(unit, 120, 10);
        mode[0] = 1;
        simulation.tick();
        simulation.tick();

        Assertions.assertEquals(10, unit.getPositionX(), "a cancelled step keeps the position");
        Assertions.assertEquals(fixedX, motion.getFixedPositionX(unit), "a cancelled step keeps the exact position");
        Assertions.assertTrue(motion.getCurrentSpeed(unit) > 0, "a cancelled step keeps its speed");

        mode[0] = 2;
        simulation.tick();

        Assertions.assertEquals(30, unit.getPositionY(), "a moved step reaches the listener's position");
        Assertions.assertEquals(30 << FixedPointUtils.FRACTION_BITS, motion.getFixedPositionY(unit));

        mode[0] = 0;
        runUntilArrived(game, unit);

        Assertions.assertEquals(120, unit.getPositionX());
        Assertions.assertEquals(10, unit.getPositionY());
    }

    @Test
    void units_are_moved_turned_and_sped_up_at_once() {
        Game game = createGame();
        Unit unit = createUnit(game, 50, 50);
        MovementSystem movement = game.getSystem(MovementSystem.KEY);
        MotionState motion = movement.findMotionState();

        movement.setDestination(unit, 100, 60);
        movement.translate(unit, 5, -5);

        Assertions.assertEquals(55, unit.getPositionX());
        Assertions.assertEquals(45, unit.getPositionY());
        Assertions.assertEquals(105, motion.getMovementDestinationX(unit));
        Assertions.assertEquals(55, motion.getMovementDestinationY(unit));
        Assertions.assertEquals(105, motion.getMovementWaypointX(unit));
        Assertions.assertEquals(55, motion.getDirectionTargetY(unit));

        movement.setHeading(unit, motion.getDirectionResolution().get(DIRECTION_LEFT));

        Assertions.assertEquals(DIRECTION_LEFT, motion.getHeading(unit).getStep());
        Assertions.assertEquals(DIRECTION_LEFT, motion.getTargetHeading(unit).getStep());

        movement.setSpeed(unit, TOP_SPEED / 2);

        Assertions.assertEquals(TOP_SPEED / 2, motion.getCurrentSpeed(unit));
        Assertions.assertEquals(TOP_SPEED / 2, motion.getNextSpeed(unit));
    }

    @Test
    void ground_units_follow_their_path_around_a_wall() {
        TerrainGrid terrain = createWalledTerrain(WALL_LENGTH);
        Game game = createPathGame(terrain);
        Simulation simulation = new Simulation(game);
        Unit unit = createUnit(game, TILE_SIZE + TILE_SIZE / 2, TILE_SIZE + TILE_SIZE / 2);
        int destinationX = (WALL_TILE + 2) * TILE_SIZE + TILE_SIZE / 2;
        int lowestY = unit.getPositionY();

        game.getSystem(MovementSystem.KEY).setDestination(unit, destinationX, unit.getPositionY());

        for (int tick = 0; tick < PATH_TICK_LIMIT && !game.getSystem(MovementSystem.KEY).isAtDestination(unit); tick++) {
            simulation.tick();

            lowestY = Math.max(lowestY, unit.getPositionY());

            Assertions.assertTrue(terrain.isPassable(MovementLayer.GROUND,
                                                     unit.getPositionX() / WALK_CELL_SIZE, unit.getPositionY() / WALK_CELL_SIZE));
        }

        Assertions.assertEquals(destinationX, unit.getPositionX());
        Assertions.assertEquals(TILE_SIZE + TILE_SIZE / 2, unit.getPositionY());
        Assertions.assertTrue(lowestY >= WALL_LENGTH * TILE_SIZE);
    }

    @Test
    void ground_units_stop_when_their_destination_cannot_be_reached() {
        Game game = createPathGame(createWalledTerrain(MAP_TILES));
        Simulation simulation = new Simulation(game);
        Unit unit = createUnit(game, TILE_SIZE + TILE_SIZE / 2, TILE_SIZE + TILE_SIZE / 2);

        game.getSystem(MovementSystem.KEY).setDestination(unit, (WALL_TILE + 2) * TILE_SIZE, TILE_SIZE);
        simulation.tick();

        Assertions.assertTrue(game.getSystem(MovementSystem.KEY).isAtDestination(unit));
        Assertions.assertEquals(TILE_SIZE + TILE_SIZE / 2, unit.getPositionX());
    }

    @Test
    void path_failed_listeners_give_a_unit_a_new_destination_that_it_keeps() {
        int reachableX = TILE_SIZE + TILE_SIZE / 2;
        int reachableY = 3 * TILE_SIZE + TILE_SIZE / 2;
        Game game = buildGame(createPathBuilder().addInitializer(created -> created.getEvents().addListener(PathFailedEvent.TYPE, event -> {
            created.getSystem(MovementSystem.KEY).setDestination(event.getUnit(), reachableX, reachableY);
        })), createWalledTerrain(MAP_TILES));
        Simulation simulation = new Simulation(game);
        Unit unit = createUnit(game, TILE_SIZE + TILE_SIZE / 2, TILE_SIZE + TILE_SIZE / 2);
        MovementSystem movement = game.getSystem(MovementSystem.KEY);
        MotionState motion = movement.findMotionState();

        movement.setDestination(unit, (WALL_TILE + 2) * TILE_SIZE, TILE_SIZE);
        simulation.tick();

        Assertions.assertEquals(reachableX, motion.getMovementDestinationX(unit), "the listener's destination is not stopped over");
        Assertions.assertEquals(reachableY, motion.getMovementDestinationY(unit));
        Assertions.assertFalse(movement.isAtDestination(unit));

        runUntilArrived(game, unit);

        Assertions.assertEquals(reachableX, unit.getPositionX());
        Assertions.assertEquals(reachableY, unit.getPositionY());
    }

    @Test
    void collision_default_finds_free_positions_on_walkable_terrain() {
        TerrainGrid terrain = SkirmishScenario.createOpenTerrain(MAP_TILES, MAP_TILES);

        for (int walkY = 0; walkY < terrain.getWalkGrid().getRowCount(); walkY++) {
            for (int walkX = 0; walkX < terrain.getWalkGrid().getColumnCount(); walkX++) {
                terrain.setPassable(MovementLayer.GROUND, walkX, walkY, walkX * WALK_CELL_SIZE >= 2 * TILE_SIZE);
            }
        }

        Game game = createGame(terrain);
        Unit unit = createUnit(game, 3 * TILE_SIZE, 3 * TILE_SIZE);
        MutablePoint position = new MutablePoint();

        Assertions.assertTrue(game.getSystem(CollisionSystem.KEY).findFreePosition(unit, 3 * TILE_SIZE, 40, position));
        Assertions.assertEquals(3 * TILE_SIZE, position.getX());
        Assertions.assertEquals(40, position.getY());
        Assertions.assertTrue(game.getSystem(CollisionSystem.KEY).findFreePosition(unit, 2 * TILE_SIZE, 40, position));
        Assertions.assertTrue(position.getX() - HALF_SIZE >= 2 * TILE_SIZE);
    }
}
