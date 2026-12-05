package org.fogofwarlabs.sc4j.engine.movement;

import org.fogofwarlabs.sc4j.engine.content.type.MotionProfile;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityAllocator;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.math.FixedPointUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the general motion model: its directions and direction vectors follow the declared direction count, the neutral model brakes a moving
 * object to a halt on its destination where the instant stop control stops it at once, and positions beyond sixteen bits move.
 */
final class MotionModelTest {
    private static final int DIRECTION_COUNT = 64;
    private static final int QUARTER_TURN = DIRECTION_COUNT / 4;

    private static final int TOP_SPEED = 512;
    private static final int ACCELERATION = 128;
    private static final int TURN_RATE = DIRECTION_COUNT;

    private static final int FRAME_LIMIT = 400;
    private static final int FAR_POSITION = 1_000_000;
    private static final int TRAVEL = 100;
    private static final int ARRIVAL_SPEED = 3 * ACCELERATION;
    private static final int PROJECTILE_CAPACITY = 2;

    /**
     * Reads the motion profile values of a projectile from the test constants: no stopping distance of its own and no accelerating turn.
     */
    private static final @NotNull MotionProfileSource PROPERTIES = new MotionProfileSource() {
        @Override
        public int getTopSpeed(@NotNull MotionState motion, @NotNull Entity object) {
            return TOP_SPEED;
        }

        @Override
        public int getAcceleration(@NotNull MotionState motion, @NotNull Entity object) {
            return ACCELERATION;
        }

        @Override
        public int getStoppingDistance(@NotNull MotionState motion, @NotNull Entity object) {
            return TOP_SPEED * TOP_SPEED / (2 * ACCELERATION);
        }

        @Override
        public boolean isAcceleratingTurn(@NotNull MotionState motion, @NotNull Entity object) {
            return false;
        }
    };

    /**
     * Owns the projectile pool of the test game: declares the motion columns of the projectiles and allocates the moved objects.
     */
    private static final class Movers implements GameSystem {
        private static final @NotNull SystemKey<Movers> KEY = SystemKey.of("test.movers", Movers.class);

        private final @NotNull DirectionResolution directions;

        private @Nullable EntityAllocator<Projectile> projectiles;
        private @Nullable MotionState motion;

        private Movers(@NotNull DirectionResolution directions) {
            this.directions = directions;

            this.projectiles = null;
            this.motion      = null;
        }

        private @NotNull MotionState getMotionState() {
            MotionState attachedMotion = this.motion;

            Assertions.assertNotNull(attachedMotion);

            return attachedMotion;
        }

        @Override
        public void declareColumns(@NotNull ColumnRegistrar registrar) {
            MotionState.declareColumns(registrar, Projectile.KIND);
        }

        @Override
        public void attach(@NotNull Game game) {
            EntityAllocator<Projectile> allocator = game.claimAllocator(Projectile.KIND);

            this.projectiles = allocator;
            this.motion      = new MotionState(allocator.getPool(), game.getContentDefinition().getTypes(MotionProfile.KIND), this.directions);
        }

        private @NotNull Projectile allocate() {
            EntityAllocator<Projectile> allocator = this.projectiles;

            Assertions.assertNotNull(allocator);

            Projectile object = allocator.allocate();

            Assertions.assertNotNull(object);

            return object;
        }
    }

    @Test
    void directions_follow_the_direction_count() {
        MotionModel model = new MotionModel.Builder(DIRECTION_COUNT).build();

        Assertions.assertEquals(0, model.calculateDirection(0, -5));
        Assertions.assertEquals(QUARTER_TURN, model.calculateDirection(5, 0));
        Assertions.assertEquals(QUARTER_TURN * 2, model.calculateDirection(0, 5));
        Assertions.assertEquals(QUARTER_TURN * 3, model.calculateDirection(-5, 0));
        Assertions.assertEquals(QUARTER_TURN / 2, model.calculateDirection(7, -7));
        Assertions.assertEquals(QUARTER_TURN * 3 + QUARTER_TURN / 2, model.calculateDirection(-7, -7));
        Assertions.assertEquals(DIRECTION_COUNT, model.getDirectionResolution().getStepCount());
        Assertions.assertEquals(QUARTER_TURN * 3, model.getDirectionResolution().normalize(-QUARTER_TURN));

        Assertions.assertEquals(0, model.getVectorX(QUARTER_TURN * 2, TOP_SPEED));
        Assertions.assertEquals(TOP_SPEED, model.getVectorY(QUARTER_TURN * 2, TOP_SPEED));
        Assertions.assertEquals(-TOP_SPEED, model.getVectorX(QUARTER_TURN * 3, TOP_SPEED));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new MotionModel.Builder(DIRECTION_COUNT + 2));
    }

    @Test
    void the_neutral_model_brakes_to_a_halt_on_the_destination() {
        MotionModel model = new MotionModel.Builder(DIRECTION_COUNT).build();
        Game game = createGame(model);
        MotionState motion = game.getSystem(Movers.KEY).getMotionState();
        Projectile object = createObject(game, 0);

        int ticks = moveTo(model, motion, object, TRAVEL);

        Assertions.assertEquals(TRAVEL, object.getPositionX());
        Assertions.assertEquals(0, motion.getCurrentSpeed(object));
        Assertions.assertTrue(ticks < FRAME_LIMIT);
    }

    @Test
    void the_instant_stop_control_stops_at_once_at_the_destination() {
        MotionModel model = new MotionModel.Builder(DIRECTION_COUNT).build();
        Game game = createGame(model);
        MotionState motion = game.getSystem(Movers.KEY).getMotionState();
        Projectile braking = createArrivedObject(game);
        Projectile stopping = createArrivedObject(game);

        motion.setMovementControl(stopping, MovementControl.INSTANT_STOP);
        model.updateSpeed(motion, braking, PROPERTIES);
        model.updateSpeed(motion, stopping, PROPERTIES);

        Assertions.assertEquals(ARRIVAL_SPEED - ACCELERATION, motion.getCurrentSpeed(braking));
        Assertions.assertEquals(0, motion.getCurrentSpeed(stopping));
    }

    @Test
    void update_speed_should_decelerate_at_the_destination_when_the_exact_position_lies_off_it() {
        MotionModel model = new MotionModel.Builder(DIRECTION_COUNT).build();
        Game game = createGame(model);
        MotionState motion = game.getSystem(Movers.KEY).getMotionState();
        Projectile object = createArrivedObject(game);

        motion.setFixedPositionX(object, (TRAVEL << FixedPointUtils.FRACTION_BITS) + 1);
        motion.setCurrentSpeed(object, 0);
        motion.setNextSpeed(object, 0);
        model.updateSpeed(motion, object, PROPERTIES);

        Assertions.assertEquals(0, motion.getCurrentSpeed(object), "an object at rest on its destination stays at rest");

        motion.setCurrentSpeed(object, ARRIVAL_SPEED);
        motion.setNextSpeed(object, ARRIVAL_SPEED);
        model.updateSpeed(motion, object, PROPERTIES);

        Assertions.assertEquals(ARRIVAL_SPEED - ACCELERATION, motion.getCurrentSpeed(object));
    }

    @Test
    void positions_beyond_sixteen_bits_move() {
        MotionModel model = new MotionModel.Builder(DIRECTION_COUNT).build();
        Game game = createGame(model);
        MotionState motion = game.getSystem(Movers.KEY).getMotionState();
        Projectile object = createObject(game, FAR_POSITION);

        moveTo(model, motion, object, FAR_POSITION + TRAVEL);

        Assertions.assertEquals(FAR_POSITION + TRAVEL, object.getPositionX());
        Assertions.assertEquals(FAR_POSITION + TRAVEL, motion.getMovementDestinationX(object));
    }

    /**
     * Creates a game whose projectiles are moved by the test, with the direction resolution of a motion model.
     */
    private static @NotNull Game createGame(@NotNull MotionModel model) {
        GameDefinition definition = new GameDefinition.Builder().setPoolCapacity(Projectile.KIND, PROJECTILE_CAPACITY)
                                                                .setPoolCapacity(Unit.KIND, 1)
                                                                .useSystem(Movers.KEY, context -> new Movers(model.getDirectionResolution()))
                                                                .build();

        return Game.create(definition, new GameSetup.Builder(new MapReference("empty", new byte[0])).build());
    }

    private static @NotNull Projectile createObject(@NotNull Game game, int positionX) {
        MotionState motion = game.getSystem(Movers.KEY).getMotionState();
        Direction east = motion.getDirectionResolution().get(QUARTER_TURN);
        Projectile object = game.getSystem(Movers.KEY).allocate();

        object.setPosition(positionX, 0);
        motion.setFixedPositionX(object, positionX << FixedPointUtils.FRACTION_BITS);
        motion.setFixedPositionY(object, 0);
        motion.setTopSpeed(object, TOP_SPEED);
        motion.setAcceleration(object, ACCELERATION);
        motion.setTurnRate(object, TURN_RATE);
        motion.setHeading(object, east);
        motion.setTargetHeading(object, east);
        motion.setMovementDirection(object, east);

        return object;
    }

    private static @NotNull Projectile createArrivedObject(@NotNull Game game) {
        MotionState motion = game.getSystem(Movers.KEY).getMotionState();
        Projectile object = createObject(game, TRAVEL);

        motion.setMovementDestinationX(object, TRAVEL);
        motion.setMovementWaypointX(object, TRAVEL);
        motion.setCurrentSpeed(object, ARRIVAL_SPEED);
        motion.setNextSpeed(object, ARRIVAL_SPEED);

        return object;
    }

    /**
     * Moves an object to a point on its row until it stands there at rest, and returns the number of ticks it took.
     */
    private static int moveTo(@NotNull MotionModel model, @NotNull MotionState motion, @NotNull Projectile object, int x) {
        StandardMotionStep step = new StandardMotionStep();
        int tick = 0;

        motion.setMovementDestinationX(object, x);
        motion.setMovementDestinationY(object, 0);
        motion.setMovementWaypointX(object, x);
        motion.setMovementWaypointY(object, 0);
        motion.setDirectionTargetX(object, x);
        motion.setDirectionTargetY(object, 0);
        motion.setMovementFlags(object, MovementFlags.of(MovementFlag.ORDERED));

        while (tick < FRAME_LIMIT && !(model.isAtMovementDestination(motion, object) && motion.getCurrentSpeed(object) == 0)) {
            model.update(step, motion, object, PROPERTIES);
            step.commit(motion, object);
            model.updateFacing(motion, object, PROPERTIES);
            tick++;
        }

        return tick;
    }
}
