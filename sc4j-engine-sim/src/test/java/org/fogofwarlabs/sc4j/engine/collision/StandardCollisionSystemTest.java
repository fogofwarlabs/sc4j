package org.fogofwarlabs.sc4j.engine.collision;

import org.fogofwarlabs.sc4j.engine.content.definition.MotionProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.MotionProfile;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.value.CollisionShape;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventListenerFactory;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.movement.StandardMovementSystem;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.spatial.SpatialIndex;
import org.fogofwarlabs.sc4j.engine.spatial.StandardSpatialIndex;
import org.fogofwarlabs.sc4j.engine.spatial.UnitBounds;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the unit separation of the {@link StandardCollisionSystem}: stacked idle units spread and settle, a moving unit pushes an idle unit
 * aside, a unit slides along a building, an immovable unit stays, the listeners of {@link UnitBlockingEvent} decide which units block, and the
 * listeners of {@link UnitPushingEvent} decide which units a push moves.
 */
final class StandardCollisionSystemTest {
    private static final int UNIT_LIMIT = 8;
    private static final int UNIT_EXTENT = 4;
    private static final int BUILDING_EXTENT = 16;
    private static final int SEARCH_DISTANCE = 64;
    private static final int FRAME_LIMIT = 300;
    private static final int STILL_TICKS = 20;
    private static final int TOP_SPEED = 512;
    private static final int SPEED_FRACTION = 256;
    private static final int CROWD_SIZE = 5;

    private final @NotNull MotionProfile walker;
    private final @NotNull UnitType soldier;
    private final @NotNull UnitType tower;

    StandardCollisionSystemTest() {
        this.walker  = new MotionProfile(ContentId.of("test", "walker"));
        this.soldier = new UnitType(ContentId.of("test", "soldier"));
        this.tower   = new UnitType(ContentId.of("test", "tower"));
    }

    @Test
    void stacked_idle_units_spread_until_they_overlap_at_most_the_tolerance_and_then_stand_still() {
        Game game = this.createGame();
        Unit first = this.createUnit(game, this.soldier, 100, 100);
        Unit second = this.createUnit(game, this.soldier, 100, 100);
        Unit third = this.createUnit(game, this.soldier, 101, 100);
        UnitBounds bounds = game.getUnitBounds();

        this.runTicks(game, FRAME_LIMIT);

        Assertions.assertFalse(this.overlapsBeyondTolerance(bounds, first, second));
        Assertions.assertFalse(this.overlapsBeyondTolerance(bounds, first, third));
        Assertions.assertFalse(this.overlapsBeyondTolerance(bounds, second, third));
        Assertions.assertTrue(game.getSystem(MovementSystem.KEY).isAtDestination(first));

        int[] positions = {first.getPositionX(), first.getPositionY(),
                           second.getPositionX(), second.getPositionY(),
                           third.getPositionX(), third.getPositionY()};

        for (int tick = 0; tick < STILL_TICKS; tick++) {
            this.runTicks(game, 1);

            Assertions.assertArrayEquals(positions, new int[]{first.getPositionX(), first.getPositionY(),
                                                              second.getPositionX(), second.getPositionY(),
                                                              third.getPositionX(), third.getPositionY()});
        }
    }

    @Test
    void a_moving_unit_pushes_an_idle_unit_out_of_its_way() {
        Game game = this.createGame();
        Simulation simulation = new Simulation(game);
        Unit mover = this.createUnit(game, this.soldier, 40, 100);
        Unit idle = this.createUnit(game, this.soldier, 100, 100);

        game.getSystem(MovementSystem.KEY).setDestination(mover, 160, 100);

        for (int tick = 0; tick < FRAME_LIMIT && !game.getSystem(MovementSystem.KEY).isAtDestination(mover); tick++) {
            simulation.tick();
        }

        Assertions.assertEquals(160, mover.getPositionX());
        Assertions.assertNotEquals(100, idle.getPositionX());
        Assertions.assertFalse(this.overlaps(game.getUnitBounds(), mover, idle));
    }

    @Test
    void units_slide_along_a_building_and_the_building_stays() {
        Game game = this.createGame();
        Simulation simulation = new Simulation(game);
        Unit building = this.createUnit(game, this.tower, 100, 100);
        Unit mover = this.createUnit(game, this.soldier, 40, 104);
        CollisionSystem collision = game.getSystem(CollisionSystem.KEY);

        Assertions.assertFalse(((StandardCollisionSystem) collision).isPushable(building));
        Assertions.assertTrue(((StandardCollisionSystem) collision).isPushable(mover));

        game.getSystem(MovementSystem.KEY).setDestination(mover, 160, 104);

        for (int tick = 0; tick < FRAME_LIMIT && !game.getSystem(MovementSystem.KEY).isAtDestination(mover); tick++) {
            simulation.tick();

            Assertions.assertFalse(this.overlapsDeeply(game.getUnitBounds(), mover, building));
        }

        Assertions.assertEquals(160, mover.getPositionX());
        Assertions.assertEquals(104, mover.getPositionY());
        Assertions.assertEquals(100, building.getPositionX());
        Assertions.assertEquals(100, building.getPositionY());
    }

    @Test
    void squeezed_units_never_move_faster_than_their_top_speed() {
        Game game = this.createGame();
        Simulation simulation = new Simulation(game);
        List<Unit> units = new ArrayList<>();

        this.createUnit(game, this.tower, 100, 100);

        for (int index = 0; index < CROWD_SIZE; index++) {
            units.add(this.createUnit(game, this.soldier, 96 + index, 120));
        }

        Unit eastward = this.createUnit(game, this.soldier, 40, 121);
        Unit westward = this.createUnit(game, this.soldier, 160, 119);

        units.add(eastward);
        units.add(westward);

        game.getSystem(MovementSystem.KEY).setDestination(eastward, 160, 121);
        game.getSystem(MovementSystem.KEY).setDestination(westward, 40, 119);

        int[] previousX = new int[units.size()];
        int[] previousY = new int[units.size()];

        // The motion step moves whole pixels of a fixed point position, so a step may round up by one pixel.
        int bound = TOP_SPEED / SPEED_FRACTION + 1;

        for (int tick = 0; tick < FRAME_LIMIT; tick++) {
            for (int index = 0; index < units.size(); index++) {
                previousX[index] = units.get(index).getPositionX();
                previousY[index] = units.get(index).getPositionY();
            }

            simulation.tick();

            for (int index = 0; index < units.size(); index++) {
                int changeX = units.get(index).getPositionX() - previousX[index];
                int changeY = units.get(index).getPositionY() - previousY[index];

                Assertions.assertTrue(changeX * changeX + changeY * changeY <= bound * bound,
                                      "unit " + index + " moved " + changeX + "," + changeY + " in tick " + tick);
            }
        }

        for (int first = 0; first < units.size(); first++) {
            for (int second = first + 1; second < units.size(); second++) {
                Assertions.assertFalse(this.overlapsDeeply(game.getUnitBounds(), units.get(first), units.get(second)),
                                       "units " + first + " and " + second + " overlap");
            }
        }
    }

    @Test
    void every_other_placed_unit_blocks_without_blocking_listeners() {
        Game game = this.createGame();
        CollisionSystem collision = game.getSystem(CollisionSystem.KEY);
        Unit first = this.createUnit(game, this.soldier, 100, 100);
        Unit second = this.createUnit(game, this.soldier, 120, 100);

        Assertions.assertTrue(collision.isBlocking(first, second));
        Assertions.assertFalse(collision.isBlocking(first, first));
    }

    @Test
    void blocking_listeners_decide_in_registration_order_whether_another_unit_blocks() {
        List<String> answers = new ArrayList<>();
        Game game = this.createGame((context, events) -> {
            events.addListener(UnitBlockingEvent.TYPE, event -> {
                answers.add("first " + event.getOtherUnit().getIndex() + " " + event.isBlocking());
                event.setBlocking(false);
            });
            events.addListener(UnitBlockingEvent.TYPE, event -> {
                answers.add("second " + event.getOtherUnit().getIndex() + " " + event.isBlocking());
                event.setBlocking(event.getOtherUnit().findType() == this.tower);
            });
        });
        CollisionSystem collision = game.getSystem(CollisionSystem.KEY);
        Unit mover = this.createUnit(game, this.soldier, 100, 100);
        Unit soldier = this.createUnit(game, this.soldier, 120, 100);
        Unit building = this.createUnit(game, this.tower, 160, 100);

        Assertions.assertFalse(collision.isBlocking(mover, soldier));
        Assertions.assertTrue(collision.isBlocking(mover, building));
        Assertions.assertFalse(collision.isBlocking(mover, mover));
        Assertions.assertEquals(List.of("first 2 true", "second 2 false", "first 3 true", "second 3 false"), answers);
    }

    @Test
    void push_listeners_hear_the_rule_answer_and_keep_a_pair_overlapping() {
        List<PushKind> answers = new ArrayList<>();
        Game game = this.createGame((context, events) -> events.addListener(UnitPushingEvent.TYPE, event -> {
            answers.add(event.getPush());
            event.setPush(PushKind.NONE);
        }));
        Unit first = this.createUnit(game, this.soldier, 100, 100);
        Unit second = this.createUnit(game, this.soldier, 100, 100);

        this.runTicks(game, STILL_TICKS);

        Assertions.assertEquals(PushKind.BOTH, answers.getFirst(), "two idle units share the push");
        Assertions.assertEquals(100, first.getPositionX());
        Assertions.assertEquals(100, second.getPositionX());
        Assertions.assertEquals(100, first.getPositionY());
        Assertions.assertEquals(100, second.getPositionY());
    }

    @Test
    void a_push_answered_for_one_unit_moves_only_that_unit() {
        Game game = this.createGame((context, events) -> events.addListener(UnitPushingEvent.TYPE, event -> event.setPush(PushKind.UNIT)));
        Unit first = this.createUnit(game, this.soldier, 100, 100);
        Unit second = this.createUnit(game, this.soldier, 100, 100);

        this.runTicks(game, FRAME_LIMIT);

        Assertions.assertEquals(100, second.getPositionX());
        Assertions.assertEquals(100, second.getPositionY());
        Assertions.assertFalse(this.overlapsBeyondTolerance(game.getUnitBounds(), first, second));
    }

    @Test
    void an_immovable_unit_is_not_pushed() {
        Game game = this.createGame();
        Unit first = this.createUnit(game, this.soldier, 100, 100);
        Unit second = this.createUnit(game, this.soldier, 100, 100);

        game.getSystem(MovementSystem.KEY).setImmovable(first, true);
        this.runTicks(game, FRAME_LIMIT);

        Assertions.assertEquals(100, first.getPositionX());
        Assertions.assertEquals(100, first.getPositionY());
        Assertions.assertFalse(this.overlapsBeyondTolerance(game.getUnitBounds(), first, second));
    }

    @Test
    void get_gap_should_measure_the_space_between_the_bounds() {
        Game game = this.createGame();
        Unit first = this.createUnit(game, this.soldier, 100, 100);
        Unit second = this.createUnit(game, this.tower, 100 + UNIT_EXTENT + BUILDING_EXTENT + 11, 100);
        UnitBounds bounds = game.getUnitBounds();

        Assertions.assertEquals(2 * UNIT_EXTENT + 1, bounds.getWidth(first));
        Assertions.assertEquals(2 * BUILDING_EXTENT + 1, bounds.getHeight(second));
        Assertions.assertEquals(10, bounds.getGap(first, second));
        Assertions.assertEquals(10, bounds.getGap(second, first));
    }

    private boolean overlaps(@NotNull UnitBounds bounds, @NotNull Unit first, @NotNull Unit second) {
        return bounds.getLeft(first) <= bounds.getRight(second) && bounds.getLeft(second) <= bounds.getRight(first) &&
               bounds.getTop(first) <= bounds.getBottom(second) && bounds.getTop(second) <= bounds.getBottom(first);
    }

    /**
     * Checks whether two units overlap by more than the idle overlap tolerance on both axes.
     */
    private boolean overlapsBeyondTolerance(@NotNull UnitBounds bounds, @NotNull Unit first, @NotNull Unit second) {
        int overlapX = Math.min(bounds.getRight(first), bounds.getRight(second)) - Math.max(bounds.getLeft(first), bounds.getLeft(second)) + 1;
        int overlapY = Math.min(bounds.getBottom(first), bounds.getBottom(second)) - Math.max(bounds.getTop(first), bounds.getTop(second)) + 1;

        return overlapX > StandardCollisionSystem.IDLE_OVERLAP_TOLERANCE && overlapY > StandardCollisionSystem.IDLE_OVERLAP_TOLERANCE;
    }

    /**
     * Checks whether two units overlap by more than the push distance of one tick on both axes.
     */
    private boolean overlapsDeeply(@NotNull UnitBounds bounds, @NotNull Unit first, @NotNull Unit second) {
        int overlapX = Math.min(bounds.getRight(first), bounds.getRight(second)) - Math.max(bounds.getLeft(first), bounds.getLeft(second)) + 1;
        int overlapY = Math.min(bounds.getBottom(first), bounds.getBottom(second)) - Math.max(bounds.getTop(first), bounds.getTop(second)) + 1;

        return overlapX > 2 * StandardCollisionSystem.DEFAULT_PUSH_DISTANCE && overlapY > 2 * StandardCollisionSystem.DEFAULT_PUSH_DISTANCE;
    }

    private void runTicks(@NotNull Game game, int count) {
        Simulation simulation = new Simulation(game);

        for (int tick = 0; tick < count; tick++) {
            simulation.tick();
        }
    }

    private @NotNull Unit createUnit(@NotNull Game game, @NotNull UnitType type, int x, int y) {
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit unit = lifecycle.spawn(game.getPlayer(0), type, x, y);

        Assertions.assertNotNull(unit);

        lifecycle.complete(unit);

        return unit;
    }

    private @NotNull Game createGame() {
        return this.createGame((context, events) -> {
        });
    }

    private @NotNull Game createGame(@NotNull EventListenerFactory listeners) {
        CollisionShape unitShape = CollisionShape.box(UNIT_EXTENT);
        CollisionShape buildingShape = CollisionShape.box(BUILDING_EXTENT);
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                .useSystem(SpatialIndex.KEY, context -> new StandardSpatialIndex())
                .useSystem(MovementSystem.KEY, context -> new StandardMovementSystem(SkirmishScenario.MOTION_MODEL))
                .useSystem(CollisionSystem.KEY, context -> new StandardCollisionSystem(SEARCH_DISTANCE))
                .addEventListeners(listeners)
                .addTickPhase(MovementSystem.KEY)
                .addTickPhase(CollisionSystem.KEY);

        builder.getContent().register(this.walker, new TypeDefinition.Builder<>(MotionProfile.KIND).set(MotionProperties.TOP_SPEED, TOP_SPEED)
                                                                                                   .set(MotionProperties.ACCELERATION, 64)
                                                                                                   .set(MotionProperties.STOPPING_DISTANCE, 2048)
                                                                                                   .set(MotionProperties.TURN_RATE, 40)
                                                                                                   .build());
        builder.getContent().register(this.soldier, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.MOTION_PROFILE, this.walker)
                                                                                               .set(UnitProperties.COLLISION, unitShape)
                                                                                               .build());
        builder.getContent().register(this.tower, new TypeDefinition.Builder<>(UnitType.KIND).add(UnitProperties.TAGS, UnitTag.STRUCTURE)
                                                                                             .set(UnitProperties.COLLISION, buildingShape)
                                                                                             .build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .build();

        return Game.create(builder.build(), setup);
    }
}
