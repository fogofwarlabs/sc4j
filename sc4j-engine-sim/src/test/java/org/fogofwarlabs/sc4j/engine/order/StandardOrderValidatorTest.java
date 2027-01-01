package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.definition.OrderProperties;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.StandardOrder;
import org.fogofwarlabs.sc4j.engine.rules.StandardOrders;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that {@link StandardOrderValidator} checks the target kind, queueability and interruptibility of orders.
 */
final class StandardOrderValidatorTest {
    private static final int MAP_TILES = 20;

    private static final int UNIT_X = 200;
    private static final int UNIT_Y = 200;
    private static final int TARGET_X = 400;
    private static final int TARGET_Y = 300;

    private final @NotNull SkirmishScenario scenario;

    StandardOrderValidatorTest() {
        this.scenario = new SkirmishScenario();
    }

    @Test
    void target_kinds_decide_the_taken_targets_and_what_is_kept() {
        Game game = this.createGame();
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        ActionRequest request = ActionRequest.of(game.getPlayer(0));
        StandardOrders types = StandardOrders.find(game.getContent().getDefinition(), "test");
        OrderType attack = types.getType(StandardOrder.ATTACK);
        OrderType patrol = types.getType(StandardOrder.PATROL);
        OrderType stop = types.getType(StandardOrder.STOP);
        OrderType move = types.getType(StandardOrder.MOVE);
        Unit unit = this.spawnScout(game, game.getPlayer(0));
        Unit other = this.spawnScout(game, game.getPlayer(1));

        Assertions.assertSame(ActionVerdict.INVALID_TARGET,
                              orders.issue(request, unit, attack, OrderTarget.ofPoint(TARGET_X, TARGET_Y), false));
        Assertions.assertSame(ActionVerdict.INVALID_TARGET, orders.issue(request, unit, patrol, OrderTarget.NONE, false));

        Assertions.assertSame(ActionVerdict.ALLOWED, orders.issue(request, unit, patrol, OrderTarget.ofUnit(other), false));
        Assertions.assertNull(orders.findOrderTargetUnit(unit), "a point order drops the unit");
        Assertions.assertEquals(other.getPositionX(), orders.getOrderTargetX(unit));

        Assertions.assertSame(ActionVerdict.ALLOWED, orders.issue(request, unit, stop, OrderTarget.of(TARGET_X, TARGET_Y, other), false));
        Assertions.assertNull(orders.findOrderTargetUnit(unit), "an order without target drops it");
        Assertions.assertEquals(unit.getPositionX(), orders.getOrderTargetX(unit));
        Assertions.assertEquals(unit.getPositionY(), orders.getOrderTargetY(unit));

        Assertions.assertSame(ActionVerdict.ALLOWED, orders.issue(request, unit, move, OrderTarget.of(TARGET_X, TARGET_Y, other), false));
        Assertions.assertSame(other, orders.findOrderTargetUnit(unit));
        Assertions.assertEquals(TARGET_X, orders.getOrderTargetX(unit));
    }

    @Test
    void queueable_and_interruptible_rule_the_queue_and_the_current_order() {
        Game game = this.createGame();
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        ActionRequest request = ActionRequest.of(game.getPlayer(0));
        StandardOrders types = StandardOrders.find(game.getContent().getDefinition(), "test");
        OrderType patrol = types.getType(StandardOrder.PATROL);
        OrderType stop = types.getType(StandardOrder.STOP);
        OrderType move = types.getType(StandardOrder.MOVE);
        TypeTable<OrderType> table = game.getContent().getTable(OrderType.KIND);
        Unit unit = this.spawnScout(game, game.getPlayer(0));

        table.set(OrderProperties.QUEUEABLE, patrol, false);
        table.set(OrderProperties.INTERRUPTIBLE, move, false);

        Assertions.assertSame(ActionVerdict.ALLOWED, orders.issue(request, unit, move, OrderTarget.ofPoint(TARGET_X, TARGET_Y), false));
        Assertions.assertSame(ActionVerdict.BUSY, orders.issue(request, unit, stop, OrderTarget.NONE, false));
        Assertions.assertSame(move, orders.findOrderType(unit));

        Assertions.assertSame(ActionVerdict.NOT_QUEUEABLE, orders.issue(request, unit, patrol, OrderTarget.ofPoint(UNIT_X, UNIT_Y), true));
        Assertions.assertSame(ActionVerdict.ALLOWED, orders.issue(request, unit, stop, OrderTarget.NONE, true));
        Assertions.assertEquals(1, orders.getQueuedOrderCount(unit));
        Assertions.assertSame(ActionVerdict.BUSY, orders.checkOrder(request, unit, patrol, OrderTarget.ofPoint(UNIT_X, UNIT_Y), false));
    }

    private @NotNull Game createGame() {
        GameSetup setup = new GameSetup.Builder(new MapReference("open", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, this.scenario.getWardens()))
                .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, Team.NONE, 1, this.scenario.getRaiders()))
                .build();

        return Game.create(this.scenario.createDefinition(SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES)).build(), setup);
    }

    private @NotNull Unit spawnScout(@NotNull Game game, @NotNull Player owner) {
        Unit unit = SkirmishScenario.spawnUnit(game, owner, this.scenario.getScout(), UNIT_X, UNIT_Y);

        Assertions.assertNotNull(unit);

        return unit;
    }
}
