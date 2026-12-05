package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.collision.CollisionSystem;
import org.fogofwarlabs.sc4j.engine.collision.StandardCollisionSystem;
import org.fogofwarlabs.sc4j.engine.content.definition.MotionProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.MotionProfile;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.value.CollisionShape;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.movement.StandardMovementSystem;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.production.StandardProductionSystem;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.spatial.SpatialIndex;
import org.fogofwarlabs.sc4j.engine.spatial.StandardSpatialIndex;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the group arrival of the move order: a group sent to one point stops around it instead of pushing for the point, and a unit far from
 * the point does not stop at a standing unit of its group.
 */
final class GroupArrivalTest {
    private static final int UNIT_LIMIT = 16;
    private static final int ORDER_LIMIT = 32;
    private static final int GROUP_SIZE = 9;
    private static final int UNIT_EXTENT = 6;
    private static final int ARRIVAL_DISTANCE = 4;
    private static final int GROUP_DISTANCE = 96;
    private static final int SEARCH_DISTANCE = 64;
    private static final int FRAME_LIMIT = 600;
    private static final int START_X = 100;
    private static final int START_Y = 100;
    private static final int SPACING = 16;
    private static final int TARGET_X = 400;
    private static final int TARGET_Y = 300;

    private final @NotNull MotionProfile walker;
    private final @NotNull OrderType idle;
    private final @NotNull OrderType move;
    private final @NotNull UnitType soldier;

    GroupArrivalTest() {
        this.walker  = new MotionProfile(ContentId.of("test", "walker"));
        this.idle    = new OrderType(ContentId.of("test", "idle"));
        this.move    = new OrderType(ContentId.of("test", "move"));
        this.soldier = new UnitType(ContentId.of("test", "soldier"));
    }

    @Test
    void a_group_sent_to_one_point_stops_around_it() {
        Game game = this.createGame();
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        ActionRequest request = ActionRequest.of(game.getPlayer(0));
        Simulation simulation = new Simulation(game);
        List<Unit> group = new ArrayList<>();

        for (int index = 0; index < GROUP_SIZE; index++) {
            group.add(this.createUnit(game, START_X + index % 3 * SPACING, START_Y + index / 3 * SPACING));
        }

        for (Unit unit : group) {
            Assertions.assertSame(ActionVerdict.ALLOWED, orders.issue(request, unit, this.move, OrderTarget.ofPoint(TARGET_X, TARGET_Y), false));
        }

        int tick = 0;

        while (tick < FRAME_LIMIT && group.stream().anyMatch(unit -> orders.getOrderType(unit) != this.idle)) {
            simulation.tick();
            tick++;
        }

        Assertions.assertTrue(tick < FRAME_LIMIT, "every unit of the group arrived");

        for (Unit unit : group) {
            Assertions.assertTrue(Math.abs(unit.getPositionX() - TARGET_X) <= GROUP_DISTANCE &&
                                  Math.abs(unit.getPositionY() - TARGET_Y) <= GROUP_DISTANCE,
                                  "the group stands around the point");
        }
    }

    @Test
    void has_arrived_should_need_a_standing_unit_nearer_to_the_point_within_the_distance() {
        Game game = this.createGame();
        GroupArrival arrival = new GroupArrival(GROUP_DISTANCE);
        Unit standing = this.createUnit(game, TARGET_X, TARGET_Y);
        Unit touching = this.createUnit(game, TARGET_X + 2 * UNIT_EXTENT + 1, TARGET_Y);
        Unit apart = this.createUnit(game, TARGET_X - 4 * UNIT_EXTENT, TARGET_Y);

        Assertions.assertTrue(arrival.hasArrived(game, touching, TARGET_X, TARGET_Y));
        Assertions.assertFalse(arrival.hasArrived(game, standing, TARGET_X, TARGET_Y), "no standing unit is nearer to the point");
        Assertions.assertFalse(arrival.hasArrived(game, apart, TARGET_X, TARGET_Y), "the unit touches no standing unit");
        Assertions.assertFalse(arrival.hasArrived(game, touching, TARGET_X + 2 * GROUP_DISTANCE, TARGET_Y), "the point is beyond the distance");
        Assertions.assertEquals(GROUP_DISTANCE, arrival.getDistance());
    }

    private @NotNull Unit createUnit(@NotNull Game game, int x, int y) {
        Unit unit = SkirmishScenario.spawnUnit(game, game.getPlayer(0), this.soldier, x, y);

        Assertions.assertNotNull(unit);

        return unit;
    }

    private @NotNull Game createGame() {
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                .setPoolCapacity(StandardOrderSystem.QUEUED_ORDERS, ORDER_LIMIT)
                .useSystem(SpatialIndex.KEY, context -> new StandardSpatialIndex())
                .useSystem(MovementSystem.KEY, context -> new StandardMovementSystem(SkirmishScenario.MOTION_MODEL))
                .useSystem(CollisionSystem.KEY, context -> new StandardCollisionSystem(SEARCH_DISTANCE))
                .useSystem(ProductionSystem.KEY, context -> new StandardProductionSystem.Builder(SkirmishScenario.QUEUE_CAPACITY).build())
                .useSystem(OrderSystem.KEY, context -> new StandardOrderSystem(this::registerBehaviors))
                .addTickPhase(GroupArrivalTest::updateOrders)
                .addTickPhase(MovementSystem.KEY)
                .addTickPhase(CollisionSystem.KEY);

        builder.getContent().register(this.idle);
        builder.getContent().register(this.move);
        builder.getContent().register(this.walker,
                                      new TypeDefinition.Builder<>(MotionProfile.KIND).set(MotionProperties.TOP_SPEED, 320)
                                                                                      .set(MotionProperties.ACCELERATION, 64)
                                                                                      .set(MotionProperties.STOPPING_DISTANCE, 1024)
                                                                                      .set(MotionProperties.TURN_RATE, 40)
                                                                                      .build());
        builder.getContent().register(this.soldier,
                                      new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.MOTION_PROFILE, this.walker)
                                                                                 .set(UnitProperties.HIT_POINTS, 10)
                                                                                 .set(UnitProperties.COLLISION, CollisionShape.box(UNIT_EXTENT))
                                                                                 .set(UnitProperties.IDLE_ORDER, this.idle)
                                                                                 .build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", new byte[0])).addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, null))
                                                                                       .build();

        return Game.create(builder.build(), setup);
    }

    private void registerBehaviors(@NotNull Game game, @NotNull OrderRegistry<OrderBehavior<OrderContext>> behaviors) {
        behaviors.register(this.move, new MoveBehavior(ARRIVAL_DISTANCE, new GroupArrival(GROUP_DISTANCE)));
    }

    private static void updateOrders(@NotNull Game game) {
        for (Unit unit = game.getPool(Unit.KIND).getFirstUsed(); unit != null; unit = game.getPool(Unit.KIND).getNextUsed(unit)) {
            game.getSystem(OrderSystem.KEY).update(unit);
        }
    }
}
