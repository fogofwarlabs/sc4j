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
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests the issue, queue, assignment, finish, operand, snapshot, update and event rules of {@link StandardOrderSystem}.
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

    private final @NotNull List<@NotNull String> heard;

    private int moveUpdates;
    private int moveStarts;
    private int stopStarts;
    private boolean stopEnding;

    StandardOrderSystemTest() {
        this.move    = new OrderType(ContentId.of("test", "move"));
        this.stop    = new OrderType(ContentId.of("test", "stop"));
        this.guard   = new OrderType(ContentId.of("test", "guard"));
        this.unload  = new OrderType(ContentId.of("test", "unload"));
        this.soldier = new UnitType(ContentId.of("test", "soldier"));

        this.heard = new ArrayList<>();

        this.moveUpdates = 0;
        this.moveStarts  = 0;
        this.stopStarts  = 0;
        this.stopEnding  = false;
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

        Assertions.assertSame(this.move, orders.findOrderType(unit));
        Assertions.assertEquals(30, orders.getOrderTargetX(unit));
        Assertions.assertEquals(40, orders.getOrderTargetY(unit));
        Assertions.assertSame(target, orders.findOrderTargetUnit(unit));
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

        Assertions.assertSame(this.stop, orders.findOrderType(unit));
        Assertions.assertEquals(5, orders.getOrderTargetX(unit));
        Assertions.assertEquals(6, orders.getOrderTargetY(unit));
        Assertions.assertSame(ActionVerdict.ALLOWED, orders.issue(request, unit, this.stop, OrderTarget.ofPoint(9, 10), true));

        orders.finishOrder(unit);

        Assertions.assertSame(this.move, orders.findOrderType(unit));
        Assertions.assertEquals(7, orders.getOrderTargetX(unit));

        orders.finishOrder(unit);

        Assertions.assertSame(this.stop, orders.findOrderType(unit));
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
        Assertions.assertSame(this.move, orders.findOrderType(unit), "a preview changes nothing");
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
        Assertions.assertSame(this.move, orders.findOrderType(unit), "a queued order leaves the current order");
        Assertions.assertEquals(ORDER_LIMIT, orders.getQueuedOrderCount(unit));

        orders.finishOrder(unit);

        Assertions.assertSame(this.unload, orders.findOrderType(unit));
        Assertions.assertEquals(5, orders.getOrderTargetX(unit));
        Assertions.assertEquals(6, orders.getOrderTargetY(unit));
        Assertions.assertSame(this.soldier, orders.findOrderOperand(unit));

        orders.finishOrder(unit);

        Assertions.assertSame(this.stop, orders.findOrderType(unit));
        Assertions.assertEquals(7, orders.getOrderTargetX(unit));
        Assertions.assertSame(ActionVerdict.ALLOWED, orders.assignOrder(unit, this.unload, OrderTarget.ofPoint(9, 10), true));
        Assertions.assertSame(ActionVerdict.ALLOWED, orders.assignOrder(unit, this.move, OrderTarget.ofPoint(1, 2), false));
        Assertions.assertSame(this.move, orders.findOrderType(unit));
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
        Assertions.assertSame(this.move, orders.findOrderType(unit), "a check changes nothing");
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
        Assertions.assertSame(this.move, orders.findOrderType(unit), "a refused operand changes nothing");

        StateSnapshot snapshot = StateSnapshot.capture(game);

        orders.finishOrder(unit);

        Assertions.assertSame(this.stop, orders.findOrderType(unit));
        Assertions.assertSame(this.guard, orders.findOrderOperand(unit), "a queued order brings its operand");

        orders.finishOrder(unit);

        Assertions.assertSame(this.guard, orders.findOrderType(unit));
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

        Assertions.assertSame(this.guard, orders.findOrderType(human));
        Assertions.assertEquals(11, orders.getOrderTargetX(human));
        Assertions.assertEquals(12, orders.getOrderTargetY(human));
        Assertions.assertNull(orders.findOrderTargetUnit(human));
        Assertions.assertSame(this.guard, orders.findOrderType(computer));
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
        Assertions.assertSame(this.stop, orders.findOrderType(unit));
    }

    @Test
    void issuing_listeners_change_or_refuse_an_order_and_every_outcome_is_announced() {
        Game game = this.createGame(this::listen);
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        ActionRequest request = ActionRequest.of(game.getPlayer(0));
        Unit unit = this.createUnit(game, HUMAN_PLAYER);

        Assertions.assertSame(ActionVerdict.ALLOWED, orders.issue(request, unit, this.stop, OrderTarget.ofPoint(1, 2), false));
        Assertions.assertSame(this.move, orders.findOrderType(unit), "a listener changes the order type");
        Assertions.assertEquals(3, orders.getOrderTargetX(unit), "a listener changes the target");

        Assertions.assertSame(ActionVerdict.BUSY, orders.issue(request, unit, this.move, OrderTarget.ofPoint(99, 0), false));
        Assertions.assertEquals(3, orders.getOrderTargetX(unit), "a refused order changes nothing");

        Assertions.assertSame(ActionVerdict.NOT_QUEUEABLE, orders.issue(request, unit, this.unload, OrderTarget.ofPoint(5, 5), true));
        Assertions.assertSame(ActionVerdict.ALLOWED, orders.issue(request.getPreview(), unit, this.move, OrderTarget.ofPoint(99, 0), false),
                              "a preview asks no listener");

        Assertions.assertSame(ActionVerdict.ALLOWED, orders.issue(request, unit, this.move, OrderTarget.ofPoint(5, 6), true));
        Assertions.assertSame(ActionVerdict.ALLOWED, orders.assignOrder(unit, this.move, OrderTarget.ofPoint(7, 8), true));
        Assertions.assertSame(ActionVerdict.QUEUE_FULL, orders.assignOrder(unit, this.move, OrderTarget.ofPoint(9, 10), true));

        Assertions.assertEquals(List.of("issuing stop 1", "issued move 3 false",
                                        "issuing move 99", "refused move 99 BUSY",
                                        "refused unload 5 NOT_QUEUEABLE",
                                        "issuing move 5", "issued move 5 true",
                                        "issued move 7 true",
                                        "refused move 9 QUEUE_FULL"), this.heard);
    }

    @Test
    void a_replacing_order_is_announced_once_it_started_and_a_listener_may_replace_it() {
        Game game = this.createGame(created -> created.getEvents().addListener(OrderIssuedEvent.TYPE, event -> this.onOrderIssued(created, event)));
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        Unit unit = this.createUnit(game, HUMAN_PLAYER);

        orders.assignOrder(unit, this.move, OrderTarget.ofPoint(1, 2));

        Assertions.assertSame(this.stop, orders.findOrderType(unit), "the listener's order replaces the announced one");
        Assertions.assertEquals(1, this.moveStarts, "the announced order starts once");
        Assertions.assertEquals(1, this.stopStarts, "the listener's order starts once");
        Assertions.assertEquals(List.of("issued move 1 1", "issued stop 7 1"), this.heard);
    }

    @Test
    void every_order_that_becomes_current_is_announced_before_it_starts() {
        Game game = this.createGame(created -> created.getEvents().addListener(OrderStartedEvent.TYPE, this::onOrderStarted));
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        Unit unit = this.createUnit(game, HUMAN_PLAYER);

        this.heard.clear();

        orders.assignOrder(unit, this.move, OrderTarget.ofPoint(1, 2));
        orders.assignOrder(unit, this.move, OrderTarget.ofPoint(3, 4), true);

        Assertions.assertEquals(List.of("started move 0"), this.heard, "a queued order waits for its turn");

        orders.finishOrder(unit);
        orders.finishOrder(unit);

        Assertions.assertEquals(List.of("started move 0", "started move 1", "started guard 2"), this.heard);
    }

    @Test
    void an_order_that_ends_in_its_own_start_is_announced_before_the_order_that_follows_it() {
        Game game = this.createGame(created -> created.getEvents().addListener(OrderStartedEvent.TYPE, this::onOrderStarted));
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        Unit unit = this.createUnit(game, HUMAN_PLAYER);

        this.heard.clear();
        this.stopEnding = true;

        orders.assignOrder(unit, this.stop, OrderTarget.ofPoint(1, 2));

        Assertions.assertSame(this.guard, orders.findOrderType(unit));
        Assertions.assertEquals(List.of("started stop 0", "started guard 0"), this.heard);
    }

    @Test
    void an_order_a_listener_replaces_when_it_is_announced_does_not_start() {
        Game game = this.createGame(created -> created.getEvents().addListener(OrderStartedEvent.TYPE, event -> {
            if (event.getOrderType() == this.move) {
                created.getSystem(OrderSystem.KEY).assignOrder(event.getUnit(), this.stop, OrderTarget.ofPoint(7, 8));
            }
        }));
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        Unit unit = this.createUnit(game, HUMAN_PLAYER);

        orders.assignOrder(unit, this.move, OrderTarget.ofPoint(1, 2));

        Assertions.assertSame(this.stop, orders.findOrderType(unit));
        Assertions.assertEquals(0, this.moveStarts, "the replaced order does not start");
        Assertions.assertEquals(1, this.stopStarts, "the listener's order starts once");
    }

    @Test
    void queued_orders_are_read_first_to_last_with_their_targets() {
        Game game = this.createGame();
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        ActionRequest request = ActionRequest.of(game.getPlayer(0));
        Unit unit = this.createUnit(game, HUMAN_PLAYER);
        Unit target = this.createUnit(game, COMPUTER_PLAYER);

        Assertions.assertTrue(orders.getQueuedOrders(unit).isEmpty());
        Assertions.assertSame(ActionVerdict.ALLOWED, orders.issue(request, unit, this.move, OrderTarget.ofPoint(0, 0), false));
        Assertions.assertSame(ActionVerdict.ALLOWED, orders.issue(request, unit, this.stop, OrderTarget.of(5, 6, null, this.guard), true));
        Assertions.assertSame(ActionVerdict.ALLOWED, orders.issue(request, unit, this.move, OrderTarget.of(7, 8, target), true));

        List<QueuedOrder> queued = orders.getQueuedOrders(unit);

        Assertions.assertEquals(2, queued.size());
        Assertions.assertSame(this.stop, queued.get(0).getType());
        Assertions.assertEquals(5, queued.get(0).getTargetX());
        Assertions.assertEquals(6, queued.get(0).getTargetY());
        Assertions.assertNull(queued.get(0).findTargetUnit());
        Assertions.assertSame(this.guard, queued.get(0).findOperand());
        Assertions.assertSame(this.move, queued.get(1).getType());
        Assertions.assertSame(target, queued.get(1).findTargetUnit());
        Assertions.assertNull(queued.get(1).findOperand());
        Assertions.assertThrows(UnsupportedOperationException.class, () -> queued.remove(0));
        Assertions.assertTrue(new NoOrders().getQueuedOrders(unit).isEmpty());
    }

    @Test
    void a_unit_off_the_map_runs_no_order() {
        Game game = this.createGame();
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        ActionRequest request = ActionRequest.of(game.getPlayer(0));
        Unit unit = this.createUnit(game, HUMAN_PLAYER);

        Assertions.assertSame(ActionVerdict.ALLOWED, orders.issue(request, unit, this.move, OrderTarget.ofPoint(0, 0), false));

        game.getUnitLifecycle().enterContainer(unit, null);
        orders.update(unit);

        Assertions.assertEquals(0, this.moveUpdates);

        game.getUnitLifecycle().exitContainer(unit, 0, 0);
        orders.update(unit);

        Assertions.assertEquals(1, this.moveUpdates);
    }

    private @NotNull Unit createUnit(@NotNull Game game, int playerIndex) {
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit unit = lifecycle.spawn(game.getPlayer(playerIndex), this.soldier, 0, 0);

        Assertions.assertNotNull(unit);

        lifecycle.complete(unit);

        return unit;
    }

    private @NotNull Game createGame() {
        return this.createGame(null);
    }

    private @NotNull Game createGame(@Nullable GameInitializer initializer) {
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                .setPoolCapacity(StandardOrderSystem.QUEUED_ORDERS, ORDER_LIMIT)
                .useSystem(OrderSystem.KEY, context -> new StandardOrderSystem(this::registerBehaviors));

        builder.getContent().register(this.move);
        builder.getContent().register(this.stop);
        builder.getContent().register(this.guard);
        builder.getContent().register(this.unload, new TypeDefinition.Builder<>(OrderType.KIND).set(OrderProperties.QUEUEABLE, false).build());
        builder.getContent().register(this.soldier, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.IDLE_ORDER, this.guard).build());

        if (initializer != null) {
            builder.addInitializer(initializer);
        }

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(HUMAN_PLAYER, ControllerKind.HUMAN, Team.of(0), 0, null))
                .addPlayer(new PlayerSlot(COMPUTER_PLAYER, ControllerKind.COMPUTER, Team.of(1), 1, null))
                .build();

        return Game.create(builder.build(), setup);
    }

    private void listen(@NotNull Game game) {
        game.getEvents().addListener(OrderIssuingEvent.TYPE, this::onOrderIssuing);
        game.getEvents().addListener(OrderIssuedEvent.TYPE, event -> this.heard.add("issued " + event.getOrderType().getId().getName() + " " +
                                                                                    event.getTarget().getX() + " " + event.isQueued()));
        game.getEvents().addListener(OrderRefusedEvent.TYPE, event -> this.heard.add("refused " + event.getOrderType().getId().getName() + " " +
                                                                                     event.getTarget().getX() + " " +
                                                                                     event.getRefusal().getReason()));
    }

    private void onOrderIssuing(@NotNull OrderIssuingEvent event) {
        this.heard.add("issuing " + event.getOrderType().getId().getName() + " " + event.getTarget().getX());

        if (event.getTarget().getX() == 99) {
            event.setRefusal(ActionVerdict.BUSY);
        } else if (event.getOrderType() == this.stop) {
            event.setOrderType(this.move);
            event.setTarget(OrderTarget.ofPoint(3, 4));
        }
    }

    private void onOrderIssued(@NotNull Game game, @NotNull OrderIssuedEvent event) {
        this.heard.add("issued " + event.getOrderType().getId().getName() + " " + event.getTarget().getX() + " " + this.moveStarts);

        if (event.getOrderType() == this.move) {
            game.getSystem(OrderSystem.KEY).assignOrder(event.getUnit(), this.stop, OrderTarget.ofPoint(7, 8));
        }
    }

    private void onOrderStarted(@NotNull OrderStartedEvent event) {
        this.heard.add("started " + event.getOrderType().getId().getName() + " " + this.moveStarts);
    }

    private void registerBehaviors(@NotNull Game game, @NotNull OrderRegistry<OrderBehavior<OrderContext>> behaviors) {
        behaviors.register(this.move, new OrderBehavior<>() {
            @Override
            public void start(@NotNull OrderContext context, @NotNull Unit unit) {
                StandardOrderSystemTest.this.moveStarts++;
            }

            @Override
            public void update(@NotNull OrderContext context, @NotNull Unit unit) {
                StandardOrderSystemTest.this.moveUpdates++;

                if (StandardOrderSystemTest.this.moveUpdates == 2) {
                    context.getGame().getSystem(OrderSystem.KEY).assignOrder(unit, StandardOrderSystemTest.this.stop, OrderTarget.ofPoint(0, 0));
                }
            }
        });
        behaviors.register(this.stop, new OrderBehavior<>() {
            @Override
            public void start(@NotNull OrderContext context, @NotNull Unit unit) {
                StandardOrderSystemTest.this.stopStarts++;

                if (StandardOrderSystemTest.this.stopEnding) {
                    context.getGame().getSystem(OrderSystem.KEY).finishOrder(unit);
                }
            }

            @Override
            public void update(@NotNull OrderContext context, @NotNull Unit unit) {
            }
        });
    }
}
