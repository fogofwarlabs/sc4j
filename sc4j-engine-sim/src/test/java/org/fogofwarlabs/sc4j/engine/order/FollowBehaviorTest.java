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
 * Tests the engine default follow behavior over the standard order and movement systems: a follower moves after its target and stops within the
 * follow range, a follow target hook takes a target it uses, and a follow without target ends in the idle order.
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

    private final @NotNull OrderType follow;
    private final @NotNull OrderType guard;
    private final @NotNull OrderType enter;
    private final @NotNull UnitType soldier;
    private final @NotNull UnitType transport;
    private final @NotNull MotionProfile walker;

    FollowBehaviorTest() {
        this.follow    = new OrderType(ContentId.of("test", "follow"));
        this.guard     = new OrderType(ContentId.of("test", "guard"));
        this.enter     = new OrderType(ContentId.of("test", "enter"));
        this.soldier   = new UnitType(ContentId.of("test", "soldier"));
        this.transport = new UnitType(ContentId.of("test", "transport"));
        this.walker    = new MotionProfile(ContentId.of("test", "walker"));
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

        Assertions.assertSame(this.follow, orders.getOrderType(follower));
        Assertions.assertTrue(follower.getPositionX() > 20);
        Assertions.assertTrue(Math.abs(target.getPositionX() - follower.getPositionX()) <= FOLLOW_RANGE);
        Assertions.assertEquals(follower.getPositionX(), game.getSystem(MovementSystem.KEY).getMotionState().getMovementDestinationX(follower));
    }

    @Test
    void a_follow_target_hook_takes_a_target_the_unit_uses() {
        Game game = this.createGame();
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        ActionRequest request = ActionRequest.of(game.getPlayer(0));
        Simulation simulation = new Simulation(game);
        Unit target = this.createUnit(game, this.transport, 200, 40);
        Unit follower = this.createUnit(game, this.soldier, 20, 40);

        Assertions.assertSame(ActionVerdict.ALLOWED, orders.issue(request, follower, this.follow, OrderTarget.ofUnit(target), false));

        simulation.tick();

        Assertions.assertSame(this.enter, orders.getOrderType(follower));
        Assertions.assertSame(target, orders.getOrderTargetUnit(follower));
        Assertions.assertEquals(20, follower.getPositionX());
    }

    @Test
    void a_follow_without_target_ends_in_the_idle_order() {
        Game game = this.createGame();
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        Simulation simulation = new Simulation(game);
        Unit follower = this.createUnit(game, this.soldier, 20, 40);

        orders.assignOrder(follower, this.follow, OrderTarget.NONE);
        simulation.tick();

        Assertions.assertSame(this.guard, orders.getOrderType(follower));
    }

    private @NotNull Unit createUnit(@NotNull Game game, @NotNull UnitType type, int x, int y) {
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit unit = lifecycle.spawn(game.getPlayer(0), type, x, y);

        Assertions.assertNotNull(unit);

        lifecycle.complete(unit);
        game.getSystem(MovementSystem.KEY).getMotionState().setMotionProfile(unit, this.walker);
        game.getSystem(MovementSystem.KEY).recalculateSpeed(unit);

        return unit;
    }

    private @NotNull Game createGame() {
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                .setPoolCapacity(StandardOrderSystem.QUEUED_ORDERS, ORDER_LIMIT)
                .useSystem(MovementSystem.KEY, context -> new StandardMovementSystem(SkirmishScenario.MOTION_MODEL))
                .useSystem(OrderSystem.KEY, context -> new StandardOrderSystem(this::registerBehaviors))
                .addHook(OrderSystem.FOLLOW_TARGET, context -> this.createEnterTransport(context.require(OrderSystem.KEY)))
                .addTickPhase(FollowBehaviorTest::updateOrders)
                .addTickPhase(MovementSystem.KEY);

        builder.getContent().register(this.follow);
        builder.getContent().register(this.guard);
        builder.getContent().register(this.enter);

        TypeDefinition<UnitType> idlesInGuard = new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.IDLE_ORDER, this.guard).build();

        builder.getContent().register(this.soldier, idlesInGuard);
        builder.getContent().register(this.transport, idlesInGuard);
        builder.getContent().register(this.walker,
                                      new TypeDefinition.Builder<>(MotionProfile.KIND).set(MotionProperties.TOP_SPEED, TOP_SPEED)
                                                                                      .set(MotionProperties.ACCELERATION, ACCELERATION)
                                                                                      .set(MotionProperties.STOPPING_DISTANCE, STOPPING_DISTANCE)
                                                                                      .set(MotionProperties.TURN_RATE, TURN_RATE)
                                                                                      .build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", new byte[0])).addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, null))
                                                                                       .build();

        return Game.create(builder.build(), setup);
    }

    private void registerBehaviors(@NotNull Game game, @NotNull OrderRegistry<OrderBehavior<OrderContext>> behaviors) {
        behaviors.register(this.follow, new FollowBehavior(game.getHooks(OrderSystem.FOLLOW_TARGET), FOLLOW_RANGE));
    }

    /**
     * Creates the follow target hook that orders a unit following a transport to enter it.
     */
    private @NotNull FollowTargetHook createEnterTransport(@NotNull OrderSystem orders) {
        return (unit, target) -> {
            if (target.getType() != this.transport) {
                return false;
            }

            orders.assignOrder(unit, this.enter, OrderTarget.ofUnit(target));

            return true;
        };
    }

    private static void updateOrders(@NotNull Game game) {
        EntityPool<Unit> units = game.getPool(Unit.KIND);

        for (Unit unit = units.getFirstUsed(); unit != null; unit = units.getNextUsed(unit)) {
            game.getSystem(OrderSystem.KEY).update(unit);
        }
    }
}
