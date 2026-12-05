package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.definition.OrderProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests the engine default order system in an engine-only game: issued orders become current with their target, queued orders follow in
 * order from a bounded pool, a preview of a queued order answers as the pool does, assigned queued orders follow without the validator and their
 * check answers as the pool does, orders keep their content operand through the queue, the state hash and the snapshot, a finished order with an
 * empty queue becomes the idle order of the unit type for every owner, and the update runs the behavior of the current order type.
 */
final class StandardOrderSystemTest {
    private static final int UNIT_LIMIT = 4;
    private static final int ORDER_LIMIT = 2;

    private static final int HUMAN_PLAYER = 0;
    private static final int COMPUTER_PLAYER = 1;

    private final @NotNull OrderType move;
    private final @NotNull OrderType stop;
    private final @NotNull OrderType guard;
    private final @NotNull OrderType unload;
    private final @NotNull UnitType soldier;

    private int moveUpdates;

    StandardOrderSystemTest() {
        this.move    = new OrderType(ContentId.of("test", "move"));
        this.stop    = new OrderType(ContentId.of("test", "stop"));
        this.guard   = new OrderType(ContentId.of("test", "guard"));
        this.unload  = new OrderType(ContentId.of("test", "unload"));
        this.soldier = new UnitType(ContentId.of("test", "soldier"));

        this.moveUpdates = 0;
    }

    @Test
    void issued_orders_replace_the_queue_and_become_current() {
        Game game = this.createGame();
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        ActionRequest request = ActionRequest.of(game.getPlayer(0));
        Unit unit = this.createUnit(game, HUMAN_PLAYER);
        Unit target = this.createUnit(game, COMPUTER_PLAYER);

        Assertions.assertSame(ActionVerdict.ALLOWED, orders.issue(request, unit, this.stop, OrderTarget.ofPoint(1, 2), true));

        Assertions.assertSame(ActionVerdict.ALLOWED, orders.issue(request, unit, this.move, OrderTarget.of(30, 40, target), false));

        Assertions.assertSame(this.move, orders.getOrderType(unit));
        Assertions.assertEquals(30, orders.getOrderTargetX(unit));
        Assertions.assertEquals(40, orders.getOrderTargetY(unit));
        Assertions.assertSame(target, orders.getOrderTargetUnit(unit));
        Assertions.assertEquals(0, orders.getQueuedOrderCount(unit));
        Assertions.assertEquals(ORDER_LIMIT, ((StandardOrderSystem) orders).getFreeOrderCount());
    }

    @Test
    void queued_orders_follow_in_order_until_the_pool_is_empty() {
        Game game = this.createGame();
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        ActionRequest request = ActionRequest.of(game.getPlayer(0));
        Unit unit = this.createUnit(game, HUMAN_PLAYER);

        Assertions.assertSame(ActionVerdict.ALLOWED, orders.issue(request, unit, this.move, OrderTarget.ofPoint(0, 0), false));

        Assertions.assertSame(ActionVerdict.ALLOWED, orders.issue(request, unit, this.stop, OrderTarget.ofPoint(5, 6), true));
        Assertions.assertSame(ActionVerdict.ALLOWED, orders.issue(request, unit, this.move, OrderTarget.ofPoint(7, 8), true));
        Assertions.assertSame(ActionVerdict.QUEUE_FULL, orders.issue(request, unit, this.stop, OrderTarget.ofPoint(9, 10), true));

        orders.finishOrder(unit);

        Assertions.assertSame(this.stop, orders.getOrderType(unit));
        Assertions.assertEquals(5, orders.getOrderTargetX(unit));
        Assertions.assertEquals(6, orders.getOrderTargetY(unit));
        Assertions.assertSame(ActionVerdict.ALLOWED, orders.issue(request, unit, this.stop, OrderTarget.ofPoint(9, 10), true));

        orders.finishOrder(unit);

        Assertions.assertSame(this.move, orders.getOrderType(unit));
        Assertions.assertEquals(7, orders.getOrderTargetX(unit));

        orders.finishOrder(unit);

        Assertions.assertSame(this.stop, orders.getOrderType(unit));
        Assertions.assertEquals(9, orders.getOrderTargetX(unit));
        Assertions.assertEquals(0, orders.getQueuedOrderCount(unit));
        Assertions.assertEquals(ORDER_LIMIT, ((StandardOrderSystem) orders).getFreeOrderCount());
    }

    @Test
    void a_preview_of_a_queued_order_answers_queue_full_when_no_queued_order_is_left() {
        Game game = this.createGame();
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        ActionRequest request = ActionRequest.of(game.getPlayer(0));
        ActionRequest preview = request.getPreview();
        Unit unit = this.createUnit(game, HUMAN_PLAYER);

        Assertions.assertSame(ActionVerdict.ALLOWED, orders.issue(request, unit, this.move, OrderTarget.ofPoint(0, 0), false));
        Assertions.assertSame(ActionVerdict.ALLOWED, orders.issue(request, unit, this.stop, OrderTarget.ofPoint(5, 6), true));
        Assertions.assertSame(ActionVerdict.ALLOWED, orders.issue(preview, unit, this.move, OrderTarget.ofPoint(7, 8), true));
        Assertions.assertSame(ActionVerdict.ALLOWED, orders.issue(request, unit, this.move, OrderTarget.ofPoint(7, 8), true));

        Assertions.assertSame(ActionVerdict.QUEUE_FULL, orders.issue(preview, unit, this.stop, OrderTarget.ofPoint(9, 10), true));
        Assertions.assertSame(ActionVerdict.ALLOWED, orders.issue(preview, unit, this.stop, OrderTarget.ofPoint(9, 10), false),
                              "a replacing order takes no queued order");
        Assertions.assertSame(this.move, orders.getOrderType(unit), "a preview changes nothing");
        Assertions.assertEquals(ORDER_LIMIT, orders.getQueuedOrderCount(unit));
    }

    @Test
    void assigned_queued_orders_follow_the_current_order_without_the_validator() {
        Game game = this.createGame();
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        ActionRequest request = ActionRequest.of(game.getPlayer(0));
        Unit unit = this.createUnit(game, HUMAN_PLAYER);

        orders.assignOrder(unit, this.move, OrderTarget.ofPoint(0, 0));

        Assertions.assertSame(ActionVerdict.NOT_QUEUEABLE, orders.issue(request, unit, this.unload, OrderTarget.ofPoint(5, 6), true));
        Assertions.assertSame(ActionVerdict.ALLOWED, orders.assignOrder(unit, this.unload, OrderTarget.of(5, 6, null, this.soldier), true));
        Assertions.assertSame(ActionVerdict.ALLOWED, orders.assignOrder(unit, this.stop, OrderTarget.ofPoint(7, 8), true));
        Assertions.assertSame(ActionVerdict.QUEUE_FULL, orders.assignOrder(unit, this.stop, OrderTarget.ofPoint(9, 10), true));
        Assertions.assertSame(this.move, orders.getOrderType(unit), "a queued order leaves the current order");
        Assertions.assertEquals(ORDER_LIMIT, orders.getQueuedOrderCount(unit));

        orders.finishOrder(unit);

        Assertions.assertSame(this.unload, orders.getOrderType(unit));
        Assertions.assertEquals(5, orders.getOrderTargetX(unit));
        Assertions.assertEquals(6, orders.getOrderTargetY(unit));
        Assertions.assertSame(this.soldier, orders.findOrderOperand(unit));

        orders.finishOrder(unit);

        Assertions.assertSame(this.stop, orders.getOrderType(unit));
        Assertions.assertEquals(7, orders.getOrderTargetX(unit));
        Assertions.assertSame(ActionVerdict.ALLOWED, orders.assignOrder(unit, this.unload, OrderTarget.ofPoint(9, 10), true));
        Assertions.assertSame(ActionVerdict.ALLOWED, orders.assignOrder(unit, this.move, OrderTarget.ofPoint(1, 2), false));
        Assertions.assertSame(this.move, orders.getOrderType(unit));
        Assertions.assertEquals(0, orders.getQueuedOrderCount(unit), "a replacing order empties the queue");
        Assertions.assertEquals(ORDER_LIMIT, ((StandardOrderSystem) orders).getFreeOrderCount());
    }

    @Test
    void a_check_of_an_assigned_queued_order_answers_queue_full_when_no_queued_order_is_left() {
        Game game = this.createGame();
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        Unit unit = this.createUnit(game, HUMAN_PLAYER);

        orders.assignOrder(unit, this.move, OrderTarget.ofPoint(0, 0));

        Assertions.assertSame(ActionVerdict.ALLOWED, orders.checkAssignment(unit, this.unload, OrderTarget.ofPoint(5, 6), true),
                              "the validator is not run");
        Assertions.assertSame(ActionVerdict.ALLOWED, orders.assignOrder(unit, this.stop, OrderTarget.ofPoint(5, 6), true));
        Assertions.assertSame(ActionVerdict.ALLOWED, orders.assignOrder(unit, this.stop, OrderTarget.ofPoint(7, 8), true));

        Assertions.assertSame(ActionVerdict.QUEUE_FULL, orders.checkAssignment(unit, this.stop, OrderTarget.ofPoint(9, 10), true));
        Assertions.assertSame(ActionVerdict.ALLOWED, orders.checkAssignment(unit, this.stop, OrderTarget.ofPoint(9, 10), false),
                              "a replacing order takes no queued order");
        Assertions.assertSame(this.move, orders.getOrderType(unit), "a check changes nothing");
        Assertions.assertEquals(ORDER_LIMIT, orders.getQueuedOrderCount(unit));
    }

    @Test
    void orders_keep_their_operand_through_the_queue_the_hash_and_the_snapshot() throws IOException {
        Game game = this.createGame();
        Game other = this.createGame();
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        OrderSystem otherOrders = other.getSystem(OrderSystem.KEY);
        ActionRequest request = ActionRequest.of(game.getPlayer(0));
        ActionRequest otherRequest = ActionRequest.of(other.getPlayer(0));
        Unit unit = this.createUnit(game, HUMAN_PLAYER);
        Unit otherUnit = this.createUnit(other, HUMAN_PLAYER);
        OrderTarget soldierTarget = OrderTarget.of(1, 2, null, this.soldier);
        OrderTarget guardTarget = OrderTarget.of(1, 2, null, this.guard);
        OrderTarget queuedTarget = OrderTarget.of(5, 6, null, this.guard);
        OrderTarget unregisteredTarget = OrderTarget.of(1, 2, null, new UnitType(ContentId.of("test", "unregistered")));

        Assertions.assertSame(ActionVerdict.ALLOWED, orders.issue(request, unit, this.move, soldierTarget, false));
        Assertions.assertSame(ActionVerdict.ALLOWED, orders.issue(request, unit, this.stop, queuedTarget, true));
        Assertions.assertSame(ActionVerdict.ALLOWED, otherOrders.issue(otherRequest, otherUnit, this.move, guardTarget, false));
        Assertions.assertSame(ActionVerdict.ALLOWED, otherOrders.issue(otherRequest, otherUnit, this.stop, queuedTarget, true));

        Assertions.assertSame(this.soldier, orders.findOrderOperand(unit));
        Assertions.assertNotEquals(game.computeStateHash(), other.computeStateHash(), "the hash covers the operand");
        Assertions.assertThrows(IllegalArgumentException.class, () -> orders.issue(request, unit, this.stop, unregisteredTarget, false));
        Assertions.assertSame(this.move, orders.getOrderType(unit), "a refused operand changes nothing");

        StateSnapshot snapshot = StateSnapshot.capture(game);

        orders.finishOrder(unit);

        Assertions.assertSame(this.stop, orders.getOrderType(unit));
        Assertions.assertSame(this.guard, orders.findOrderOperand(unit), "a queued order brings its operand");

        orders.finishOrder(unit);

        Assertions.assertSame(this.guard, orders.getOrderType(unit));
        Assertions.assertNull(orders.findOrderOperand(unit), "the idle order has no operand");

        snapshot.restore(game);

        Assertions.assertSame(this.soldier, orders.findOrderOperand(unit));

        orders.finishOrder(unit);

        Assertions.assertSame(this.guard, orders.findOrderOperand(unit), "the snapshot keeps the operand of a queued order");

        orders.assignOrder(unit, this.move, OrderTarget.ofOperand(this.soldier));

        Assertions.assertSame(this.soldier, orders.findOrderOperand(unit), "an assigned order keeps its operand");
    }

    @Test
    void finished_orders_return_to_the_idle_order_of_the_unit_type_for_every_owner() {
        Game game = this.createGame();
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        ActionRequest request = ActionRequest.of(game.getPlayer(0));
        Unit human = this.createUnit(game, HUMAN_PLAYER);
        Unit computer = this.createUnit(game, COMPUTER_PLAYER);

        human.setPosition(11, 12);
        Assertions.assertSame(ActionVerdict.ALLOWED, orders.issue(request, human, this.move, OrderTarget.of(50, 50, computer), false));
        orders.finishOrder(human);
        orders.finishOrder(computer);

        Assertions.assertSame(this.guard, orders.getOrderType(human));
        Assertions.assertEquals(11, orders.getOrderTargetX(human));
        Assertions.assertEquals(12, orders.getOrderTargetY(human));
        Assertions.assertNull(orders.getOrderTargetUnit(human));
        Assertions.assertSame(this.guard, orders.getOrderType(computer));
    }

    @Test
    void the_update_runs_the_behavior_of_the_current_order_type() {
        Game game = this.createGame();
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        ActionRequest request = ActionRequest.of(game.getPlayer(0));
        Unit unit = this.createUnit(game, HUMAN_PLAYER);

        orders.update(unit);

        Assertions.assertSame(ActionVerdict.ALLOWED, orders.issue(request, unit, this.stop, OrderTarget.ofPoint(0, 0), false));

        orders.update(unit);

        Assertions.assertEquals(0, this.moveUpdates);

        Assertions.assertSame(ActionVerdict.ALLOWED, orders.issue(request, unit, this.move, OrderTarget.ofPoint(0, 0), false));

        orders.update(unit);
        orders.update(unit);

        Assertions.assertEquals(2, this.moveUpdates);
        Assertions.assertSame(this.stop, orders.getOrderType(unit));
    }

    private @NotNull Unit createUnit(@NotNull Game game, int playerIndex) {
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit unit = lifecycle.spawn(game.getPlayer(playerIndex), this.soldier, 0, 0);

        Assertions.assertNotNull(unit);

        lifecycle.complete(unit);

        return unit;
    }

    private @NotNull Game createGame() {
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                .setPoolCapacity(StandardOrderSystem.QUEUED_ORDERS, ORDER_LIMIT)
                .useSystem(OrderSystem.KEY, context -> new StandardOrderSystem(this::registerBehaviors));

        builder.getContent().register(this.move);
        builder.getContent().register(this.stop);
        builder.getContent().register(this.guard);
        builder.getContent().register(this.unload, new TypeDefinition.Builder<>(OrderType.KIND).set(OrderProperties.QUEUEABLE, false).build());
        builder.getContent().register(this.soldier, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.IDLE_ORDER, this.guard).build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", new byte[0]))
                .addPlayer(new PlayerSlot(HUMAN_PLAYER, ControllerKind.HUMAN, 0, 0, null))
                .addPlayer(new PlayerSlot(COMPUTER_PLAYER, ControllerKind.COMPUTER, 1, 1, null))
                .build();

        return Game.create(builder.build(), setup);
    }

    private void registerBehaviors(@NotNull Game game, @NotNull OrderRegistry<OrderBehavior<OrderContext>> behaviors) {
        behaviors.register(this.move, (context, unit) -> {
            this.moveUpdates++;

            if (this.moveUpdates == 2) {
                context.getGame().getSystem(OrderSystem.KEY).assignOrder(unit, this.stop, OrderTarget.ofPoint(0, 0));
            }
        });
    }
}
