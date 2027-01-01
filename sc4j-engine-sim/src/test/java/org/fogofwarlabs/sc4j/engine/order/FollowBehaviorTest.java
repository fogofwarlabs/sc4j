package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.definition.MotionProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.MotionProfile;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.movement.StandardMovementSystem;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that {@link FollowBehavior} moves after its target, stops within the follow range and ends without a target.
 */
final class FollowBehaviorTest {
    private static final int UNIT_LIMIT = 4;
    private static final int ORDER_LIMIT = 4;
    private static final int FOLLOW_RANGE = 16;
    private static final int FRAME_LIMIT = 200;

    private static final int TOP_SPEED = 512;
    private static final int ACCELERATION = 64;
    private static final int STOPPING_DISTANCE = 2048;
    private static final int TURN_RATE = 40;

    private static void updateOrders(@NotNull Game game) {
        EntityPool<Unit> units = game.getPool(Unit.KIND);

        for (Unit unit = units.findFirstUsed(); unit != null; unit = units.findNextUsed(unit)) {
            game.getSystem(OrderSystem.KEY).update(unit);
        }
    }

    private final @NotNull OrderType follow;
    private final @NotNull OrderType guard;
    private final @NotNull UnitType soldier;
    private final @NotNull MotionProfile walker;

    FollowBehaviorTest() {
        this.follow  = new OrderType(ContentId.of("test", "follow"));
        this.guard   = new OrderType(ContentId.of("test", "guard"));
        this.soldier = new UnitType(ContentId.of("test", "soldier"));
        this.walker  = new MotionProfile(ContentId.of("test", "walker"));
    }

    @Test
    void followers_move_after_their_target_and_stop_in_range() {
        Game game = this.createGame();
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        ActionRequest request = ActionRequest.of(game.getPlayer(0));
        Simulation simulation = new Simulation(game);
        Unit target = this.createUnit(game, this.soldier, 200, 40);
        Unit follower = this.createUnit(game, this.soldier, 20, 40);

        Assertions.assertSame(ActionVerdict.ALLOWED, orders.issue(request, follower, this.follow, OrderTarget.ofUnit(target), false));

        for (int tick = 0; tick < FRAME_LIMIT; tick++) {
            simulation.tick();
        }

        Assertions.assertSame(this.follow, orders.findOrderType(follower));
        Assertions.assertTrue(follower.getPositionX() > 20);
        Assertions.assertTrue(Math.abs(target.getPositionX() - follower.getPositionX()) <= FOLLOW_RANGE);
        Assertions.assertEquals(follower.getPositionX(), game.getSystem(MovementSystem.KEY).findMotionState().getMovementDestinationX(follower));
    }

    @Test
    void a_follow_without_target_ends_in_the_idle_order() {
        Game game = this.createGame();
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        Simulation simulation = new Simulation(game);
        Unit follower = this.createUnit(game, this.soldier, 20, 40);

        orders.assignOrder(follower, this.follow, OrderTarget.NONE);
        simulation.tick();

        Assertions.assertSame(this.guard, orders.findOrderType(follower));
    }

    private @NotNull Unit createUnit(@NotNull Game game, @NotNull UnitType type, int x, int y) {
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit unit = lifecycle.spawn(game.getPlayer(0), type, x, y);

        Assertions.assertNotNull(unit);

        lifecycle.complete(unit);
        game.getSystem(MovementSystem.KEY).findMotionState().setMotionProfile(unit, this.walker);
        game.getSystem(MovementSystem.KEY).recalculateSpeed(unit);

        return unit;
    }

    private @NotNull Game createGame() {
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                .setPoolCapacity(StandardOrderSystem.QUEUED_ORDERS, ORDER_LIMIT)
                .useSystem(MovementSystem.KEY, context -> new StandardMovementSystem(SkirmishScenario.MOTION_MODEL))
                .useSystem(OrderSystem.KEY, context -> new StandardOrderSystem(this::registerBehaviors))
                .addTickPhase(FollowBehaviorTest::updateOrders)
                .addTickPhase(MovementSystem.KEY);

        builder.getContent().register(this.follow);
        builder.getContent().register(this.guard);

        TypeDefinition<UnitType> idlesInGuard = new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.IDLE_ORDER, this.guard).build();

        builder.getContent().register(this.soldier, idlesInGuard);
        builder.getContent().register(this.walker,
                                      new TypeDefinition.Builder<>(MotionProfile.KIND).set(MotionProperties.TOP_SPEED, TOP_SPEED)
                                                                                      .set(MotionProperties.ACCELERATION, ACCELERATION)
                                                                                      .set(MotionProperties.STOPPING_DISTANCE, STOPPING_DISTANCE)
                                                                                      .set(MotionProperties.TURN_RATE, TURN_RATE)
                                                                                      .build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .build();

        return Game.create(builder.build(), setup);
    }

    private void registerBehaviors(@NotNull Game game, @NotNull OrderRegistry<OrderBehavior<OrderContext>> behaviors) {
        behaviors.register(this.follow, new FollowBehavior(FOLLOW_RANGE));
    }
}
