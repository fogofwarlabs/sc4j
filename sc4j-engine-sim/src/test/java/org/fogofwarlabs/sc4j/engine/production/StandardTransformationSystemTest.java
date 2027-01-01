package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventBus;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.SystemContext;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the engine default transformation system and the player actions over it: the type change at the end or, for a unit that becomes a
 * structure, at the start on a free site, the orders of a started unit, costs and refunds, refusals, the remaining time and the transformation
 * events.
 */
final class StandardTransformationSystemTest {
    private static final int FULL_REFUND_PERCENT = 100;
    private static final int HALF_REFUND_PERCENT = 50;
    private static final int PERCENT = 100;

    private static final int ORE = 500;
    private static final int POSITION = 200;
    private static final int OTHER_POSITION = 600;
    private static final int WALL_DISTANCE = 20;
    private static final int SHORTENED_TIME = 2;
    private static final int FOLLOW_TICKS = 16;
    private static final int UNIT_OFFSET = 12;

    private final @NotNull TransformationScenario scenario;

    private final @NotNull List<@NotNull String> events;
    private boolean refusing;

    StandardTransformationSystemTest() {
        this.scenario = new TransformationScenario();

        this.events   = new ArrayList<>();
        this.refusing = false;
    }

    @Test
    void a_transformation_changes_the_type_when_its_time_is_over() {
        Game game = this.createGame(FULL_REFUND_PERCENT);
        Player player = game.getPlayer(0);
        TransformationSystem transformations = game.getSystem(TransformationSystem.KEY);
        Unit tank = this.scenario.createUnit(game, player, this.scenario.getTank(), POSITION, POSITION);

        game.getSystem(EconomySystem.KEY).setAmount(player, this.scenario.getOre(), ORE);

        Assertions.assertSame(ActionVerdict.ALLOWED, transformations.startTransformation(tank, this.scenario.getSiegeTank()));
        Assertions.assertTrue(transformations.isTransforming(tank));
        Assertions.assertTrue(tank.isComplete());
        Assertions.assertSame(this.scenario.getTank(), tank.findType(), "the type changes when the transformation completes");
        Assertions.assertSame(this.scenario.getSiegeTank(), requireRunning(transformations, tank).getTarget());
        Assertions.assertEquals(TransformationScenario.SIEGE_TIME, transformations.getRemainingTime(tank));
        Assertions.assertEquals(ORE - TransformationScenario.SIEGE_COST, game.getSystem(EconomySystem.KEY).getAmount(player, this.scenario.getOre()));

        this.scenario.runTicks(game, TransformationScenario.SIEGE_TIME - 1);

        Assertions.assertSame(this.scenario.getTank(), tank.findType());
        Assertions.assertEquals(1, transformations.getRemainingTime(tank));

        this.scenario.runTicks(game, 1);

        Assertions.assertSame(this.scenario.getSiegeTank(), tank.findType());
        Assertions.assertFalse(transformations.isTransforming(tank));
        Assertions.assertNull(transformations.findRunningTransformation(tank));
        Assertions.assertEquals(List.of("starting test:tank", "started test:tank", "completed test:tank"), this.events);
    }

    @Test
    void a_unit_that_becomes_a_structure_takes_its_type_at_the_start_on_a_free_site() {
        Game game = this.createGame(FULL_REFUND_PERCENT);
        Player player = game.getPlayer(0);
        EconomySystem economy = game.getSystem(EconomySystem.KEY);
        TransformationSystem transformations = game.getSystem(TransformationSystem.KEY);
        UnitType bunker = this.scenario.getBunker();
        Unit tank = this.scenario.createUnit(game, player, this.scenario.getTank(), POSITION, POSITION);
        Unit blockedTank = this.scenario.createUnit(game, player, this.scenario.getTank(), OTHER_POSITION, OTHER_POSITION);

        this.scenario.createUnit(game, game.getPlayer(1), this.scenario.getWall(), OTHER_POSITION + WALL_DISTANCE, OTHER_POSITION);
        economy.setAmount(player, this.scenario.getOre(), ORE);

        Assertions.assertSame(ActionVerdict.ALLOWED, transformations.startTransformation(tank, bunker), "the unit does not block its own site");
        Assertions.assertSame(bunker, tank.findType());
        Assertions.assertTrue(transformations.isTransforming(tank));

        ActionVerdict blocked = transformations.startTransformation(blockedTank, bunker);

        Assertions.assertSame(ActionVerdict.BLOCKED, blocked);
        Assertions.assertSame(this.scenario.getTank(), blockedTank.findType());
        Assertions.assertEquals(ORE - TransformationScenario.BUNKER_COST, economy.getAmount(player, this.scenario.getOre()));

        this.scenario.runTicks(game, TransformationScenario.BUNKER_TIME);

        Assertions.assertSame(bunker, tank.findType());
        Assertions.assertFalse(transformations.isTransforming(tank));
    }

    @Test
    void a_started_unit_loses_its_orders_and_stays_where_it_is() {
        Game game = this.createGame(FULL_REFUND_PERCENT);
        Player player = game.getPlayer(0);
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        TransformationSystem transformations = game.getSystem(TransformationSystem.KEY);
        Unit tank = this.scenario.createUnit(game, player, this.scenario.getTank(), POSITION, POSITION);
        Unit target = this.scenario.createUnit(game, game.getPlayer(1), this.scenario.getSiegeTank(), OTHER_POSITION, OTHER_POSITION);

        game.getSystem(EconomySystem.KEY).setAmount(player, this.scenario.getOre(), ORE);
        orders.assignOrder(tank, this.scenario.getFollow(), OrderTarget.ofUnit(target));
        this.scenario.runTicks(game, FOLLOW_TICKS);

        int x = tank.getPositionX();
        int y = tank.getPositionY();

        Assertions.assertNotEquals(POSITION, x, "the tank follows its target");
        Assertions.assertSame(ActionVerdict.ALLOWED, transformations.startTransformation(tank, this.scenario.getSiegeTank()));
        Assertions.assertNull(orders.findOrderType(tank), "the follow order ends");

        this.scenario.runTicks(game, TransformationScenario.SIEGE_TIME);

        Assertions.assertSame(this.scenario.getSiegeTank(), tank.findType());
        Assertions.assertEquals(x, tank.getPositionX(), "the tank stays where it started the transformation");
        Assertions.assertEquals(y, tank.getPositionY());
    }

    @Test
    void a_subclass_sets_the_position_on_the_site_and_the_orders_of_a_started_unit() {
        Game game = this.scenario.createGame(OffsetTransformationSystem::new, this::addListeners);
        Player player = game.getPlayer(0);
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        TransformationSystem transformations = game.getSystem(TransformationSystem.KEY);
        Unit tank = this.scenario.createUnit(game, player, this.scenario.getTank(), POSITION, POSITION);
        Unit target = this.scenario.createUnit(game, game.getPlayer(1), this.scenario.getSiegeTank(), OTHER_POSITION, OTHER_POSITION);

        this.scenario.createUnit(game, game.getPlayer(1), this.scenario.getWall(), POSITION - WALL_DISTANCE - WALL_DISTANCE, POSITION);
        game.getSystem(EconomySystem.KEY).setAmount(player, this.scenario.getOre(), ORE);
        orders.assignOrder(tank, this.scenario.getFollow(), OrderTarget.ofUnit(target));

        ActionVerdict started = transformations.startTransformation(tank, this.scenario.getBunker());

        Assertions.assertSame(ActionVerdict.ALLOWED, started, "the site is checked at its center, not at the position of the unit");
        Assertions.assertEquals(POSITION - UNIT_OFFSET, tank.getPositionX());
        Assertions.assertEquals(POSITION, tank.getPositionY());
        Assertions.assertSame(this.scenario.getFollow(), orders.findOrderType(tank), "the subclass keeps the orders");
    }

    @Test
    void a_subclass_checks_the_requirement_of_a_transformation() {
        Game game = this.scenario.createGame(GuardedTransformationSystem::new, this::addListeners);
        Player player = game.getPlayer(0);
        EconomySystem economy = game.getSystem(EconomySystem.KEY);
        TransformationSystem transformations = game.getSystem(TransformationSystem.KEY);
        Unit tank = this.scenario.createUnit(game, player, this.scenario.getTank(), POSITION, POSITION);

        economy.setAmount(player, this.scenario.getOre(), ORE);

        Assertions.assertSame(ActionVerdict.NOT_COMPLETE, transformations.startTransformation(tank, this.scenario.getBunker()));
        Assertions.assertFalse(transformations.isTransforming(tank));
        Assertions.assertEquals(ORE, economy.getAmount(player, this.scenario.getOre()));
        Assertions.assertSame(ActionVerdict.ALLOWED, transformations.startTransformation(tank, this.scenario.getSiegeTank()));
    }

    @Test
    void a_cancel_turns_the_unit_back_and_refunds_its_share_of_the_cost() {
        Game game = this.createGame(HALF_REFUND_PERCENT);
        Player player = game.getPlayer(0);
        EconomySystem economy = game.getSystem(EconomySystem.KEY);
        TransformationSystem transformations = game.getSystem(TransformationSystem.KEY);
        Unit tank = this.scenario.createUnit(game, player, this.scenario.getTank(), POSITION, POSITION);

        economy.setAmount(player, this.scenario.getOre(), ORE);
        transformations.startTransformation(tank, this.scenario.getBunker());
        this.events.clear();

        Assertions.assertTrue(transformations.cancelTransformation(tank));
        Assertions.assertSame(this.scenario.getTank(), tank.findType());
        Assertions.assertFalse(transformations.isTransforming(tank));
        Assertions.assertEquals(ORE - TransformationScenario.BUNKER_COST + TransformationScenario.BUNKER_COST * HALF_REFUND_PERCENT / PERCENT,
                                economy.getAmount(player, this.scenario.getOre()));
        Assertions.assertFalse(transformations.cancelTransformation(tank));
        Assertions.assertEquals(List.of("cancelled test:tank"), this.events);
    }

    @Test
    void the_check_refuses_busy_units_unknown_targets_missing_resources_and_listener_refusals() {
        Game game = this.createGame(FULL_REFUND_PERCENT);
        Player player = game.getPlayer(0);
        EconomySystem economy = game.getSystem(EconomySystem.KEY);
        TransformationSystem transformations = game.getSystem(TransformationSystem.KEY);
        Unit tank = this.scenario.createUnit(game, player, this.scenario.getTank(), POSITION, POSITION);
        ActionVerdict poor = transformations.checkTransformation(tank, this.scenario.getSiegeTank());

        Assertions.assertSame(ActionVerdict.Reason.MISSING_RESOURCE, poor.getReason());
        Assertions.assertSame(ActionVerdict.INVALID_TARGET, transformations.checkTransformation(tank, this.scenario.getWall()));

        economy.setAmount(player, this.scenario.getOre(), ORE);
        this.refusing = true;

        Assertions.assertSame(ActionVerdict.BUSY, transformations.startTransformation(tank, this.scenario.getSiegeTank()), "a listener refuses");
        Assertions.assertFalse(transformations.isTransforming(tank));
        Assertions.assertEquals(ORE, economy.getAmount(player, this.scenario.getOre()));

        this.refusing = false;

        Assertions.assertSame(ActionVerdict.ALLOWED, transformations.startTransformation(tank, this.scenario.getSiegeTank()));
        Assertions.assertSame(ActionVerdict.BUSY, transformations.checkTransformation(tank, this.scenario.getBunker()));
    }

    @Test
    void the_remaining_time_changes_and_a_removed_unit_loses_its_transformation() {
        Game game = this.createGame(FULL_REFUND_PERCENT);
        Player player = game.getPlayer(0);
        TransformationSystem transformations = game.getSystem(TransformationSystem.KEY);
        Unit tank = this.scenario.createUnit(game, player, this.scenario.getTank(), POSITION, POSITION);
        Unit other = this.scenario.createUnit(game, player, this.scenario.getTank(), OTHER_POSITION, OTHER_POSITION);

        game.getSystem(EconomySystem.KEY).setAmount(player, this.scenario.getOre(), ORE);
        transformations.startTransformation(tank, this.scenario.getSiegeTank());
        transformations.startTransformation(other, this.scenario.getSiegeTank());
        transformations.setRemainingTime(tank, SHORTENED_TIME);

        Assertions.assertThrows(IllegalArgumentException.class, () -> transformations.setRemainingTime(tank, -1));

        this.scenario.runTicks(game, SHORTENED_TIME);

        Assertions.assertSame(this.scenario.getSiegeTank(), tank.findType());

        game.getUnitLifecycle().remove(other, RemovalCause.REMOVED);

        Assertions.assertFalse(transformations.isTransforming(other));
        Assertions.assertEquals(0, transformations.getRemainingTime(other));
    }

    @Test
    void player_actions_check_the_owner_and_previews_and_refuse_a_game_without_transformations() {
        Game game = this.createGame(FULL_REFUND_PERCENT);
        Player player = game.getPlayer(0);
        PlayerActions actions = game.getPlayerActions();
        ActionRequest request = actions.getRequest(player);
        TransformationSystem transformations = game.getSystem(TransformationSystem.KEY);
        Unit tank = this.scenario.createUnit(game, player, this.scenario.getTank(), POSITION, POSITION);

        game.getSystem(EconomySystem.KEY).setAmount(player, this.scenario.getOre(), ORE);

        Assertions.assertEquals(2, actions.getTransformationOffers(tank).size());
        Assertions.assertSame(ActionVerdict.NOT_OWNED, actions.transform(actions.getRequest(game.getPlayer(1)), tank, this.scenario.getSiegeTank()));
        Assertions.assertSame(ActionVerdict.ALLOWED, actions.checkTransformation(request, tank, this.scenario.getSiegeTank()));
        Assertions.assertSame(ActionVerdict.ALLOWED, actions.transform(request.getPreview(), tank, this.scenario.getSiegeTank()));
        Assertions.assertFalse(transformations.isTransforming(tank), "a preview changes nothing");
        Assertions.assertEquals(List.of("starting test:tank", "starting test:tank"), this.events, "previews ask the listeners");
        Assertions.assertSame(ActionVerdict.INVALID_TARGET, actions.cancelTransformation(request.getPreview(), tank));
        Assertions.assertSame(ActionVerdict.ALLOWED, actions.transform(request, tank, this.scenario.getSiegeTank()));
        Assertions.assertSame(ActionVerdict.ALLOWED, actions.cancelTransformation(request, tank));

        Game plainGame = this.scenario.createGameWithoutTransformations();
        PlayerActions plainActions = plainGame.getPlayerActions();
        ActionRequest plainRequest = plainActions.getRequest(plainGame.getPlayer(0));
        Unit plainTank = this.scenario.createUnit(plainGame, plainGame.getPlayer(0), this.scenario.getTank(), POSITION, POSITION);

        Assertions.assertSame(ActionVerdict.UNSUPPORTED, plainActions.checkTransformation(plainRequest, plainTank, this.scenario.getSiegeTank()));
        Assertions.assertSame(ActionVerdict.UNSUPPORTED, plainActions.transform(plainRequest, plainTank, this.scenario.getSiegeTank()));
        Assertions.assertSame(ActionVerdict.UNSUPPORTED, plainActions.cancelTransformation(plainRequest, plainTank));
    }

    private static @NotNull Transformation requireRunning(@NotNull TransformationSystem transformations, @NotNull Unit unit) {
        Transformation running = transformations.findRunningTransformation(unit);

        Assertions.assertNotNull(running);

        return running;
    }

    private @NotNull Game createGame(int refundPercent) {
        return this.scenario.createGame(refundPercent, this::addListeners);
    }

    private void addListeners(@NotNull SystemContext context, @NotNull EventBus events) {
        events.addListener(TransformationStartingEvent.TYPE, event -> {
            this.events.add("starting " + event.getPreviousType());

            if (this.refusing) {
                event.setRefusal(ActionVerdict.BUSY);
            }
        });
        events.addListener(TransformationStartedEvent.TYPE, event -> this.events.add("started " + event.getPreviousType()));
        events.addListener(TransformationCompletedEvent.TYPE, event -> this.events.add("completed " + event.getPreviousType()));
        events.addListener(TransformationCancelledEvent.TYPE, event -> this.events.add("cancelled " + event.getPreviousType()));
    }

    /**
     * A transformation system that puts a unit beside the center of its site and keeps its orders.
     */
    private static final class OffsetTransformationSystem extends StandardTransformationSystem {
        @Override
        protected void findUnitPosition(@NotNull Unit unit, @NotNull Transformation transformation, int siteX, int siteY,
                                        @NotNull MutablePoint position) {
            position.set(siteX - UNIT_OFFSET, siteY);
        }

        @Override
        protected void releaseOrders(@NotNull Unit unit, @NotNull Transformation transformation) {
        }
    }

    /**
     * A transformation system that refuses the transformations that take the time of the bunker and has the default requirement for the others.
     */
    private static final class GuardedTransformationSystem extends StandardTransformationSystem {
        @Override
        protected @NotNull ActionVerdict checkRequirement(@NotNull Unit unit, @NotNull Player owner, @NotNull Transformation transformation) {
            return transformation.getTime() == TransformationScenario.BUNKER_TIME ? ActionVerdict.NOT_COMPLETE
                                                                                  : super.checkRequirement(unit, owner, transformation);
        }
    }
}
