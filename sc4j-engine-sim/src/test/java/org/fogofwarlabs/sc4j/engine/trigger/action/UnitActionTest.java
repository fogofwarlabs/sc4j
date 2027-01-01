package org.fogofwarlabs.sc4j.engine.trigger.action;

import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitRemovedEvent;
import org.fogofwarlabs.sc4j.engine.map.RectangleRegion;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.trigger.PlayerSelector;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerContext;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerTestContext;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerUnitFilter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests that a {@link UnitAction} works on each unit its filter names up to its limit, whatever the action does to the units, and that the
 * engine actions remove, kill, give and order them.
 */
final class UnitActionTest {
    private static final int MAP_TILES = 24;
    private static final int UNIT_SPACING = 64;

    /**
     * An action of a mod that records the units it is applied to and counts only spearmen.
     */
    private static final class RecordAction extends UnitAction {
        private final @NotNull List<@NotNull Unit> applied;
        private final @NotNull Unit counted;

        private RecordAction(int limit, @NotNull Unit counted) {
            super(createFilter(PlayerSelector.CURRENT), limit);

            this.applied = new ArrayList<>();
            this.counted = counted;
        }

        @Override
        protected boolean apply(@NotNull TriggerContext context, @NotNull Unit unit) {
            this.applied.add(unit);

            return unit.findType() == this.counted.findType();
        }
    }

    /**
     * An action of a mod that records the units it is applied to and removes a pair of them together.
     */
    private static final class RemovePairAction extends UnitAction {
        private final @NotNull List<@NotNull Unit> applied;
        private final @NotNull Unit first;
        private final @NotNull Unit second;

        private RemovePairAction(@NotNull Unit first, @NotNull Unit second) {
            super(createFilter(PlayerSelector.CURRENT), ALL_UNITS);

            this.applied = new ArrayList<>();
            this.first   = first;
            this.second  = second;
        }

        @Override
        protected boolean apply(@NotNull TriggerContext context, @NotNull Unit unit) {
            this.applied.add(unit);

            if (unit == this.first) {
                context.getGame().getUnitLifecycle().remove(this.first, RemovalCause.REMOVED);
                context.getGame().getUnitLifecycle().remove(this.second, RemovalCause.REMOVED);
            }

            return true;
        }
    }

    private static @NotNull GameSetup createSetup() {
        return new GameSetup.Builder(new MapReference("open", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, Team.NONE, 1, null))
                .addPlayer(new PlayerSlot(2, ControllerKind.HUMAN, Team.NONE, 2, null))
                .build();
    }

    private static @NotNull TriggerUnitFilter createFilter(@NotNull PlayerSelector player) {
        return new TriggerUnitFilter(player, null, null, null);
    }


    private final @NotNull SkirmishScenario scenario;

    private final @NotNull List<@NotNull RemovalCause> removals;
    private final @NotNull List<@NotNull Integer> hitPoints;

    private @Nullable Game game;
    private @Nullable Unit victim;
    private int respawns;

    UnitActionTest() {
        this.scenario = new SkirmishScenario();

        this.removals  = new ArrayList<>();
        this.hitPoints = new ArrayList<>();

        this.game     = null;
        this.victim   = null;
        this.respawns = 0;
    }

    @Test
    void a_mod_action_should_be_applied_in_pool_order_until_the_counted_units_reach_the_limit() {
        Game game = this.createGame();
        Unit spearman = this.spawn(game, 0, 0);
        Unit archer = SkirmishScenario.spawnUnit(game, game.getPlayer(0), this.scenario.getArcher(), 3 * UNIT_SPACING, 3 * UNIT_SPACING);
        Unit second = this.spawn(game, 0, 1);
        RecordAction action = new RecordAction(2, spearman);
        List<Unit> units = new ArrayList<>();

        this.spawn(game, 1, 2);
        this.spawn(game, 0, 3);

        for (Unit unit = game.getPool(Unit.KIND).findFirstUsed(); unit != null; unit = game.getPool(Unit.KIND).findNextUsed(unit)) {
            if (unit.findOwner() == game.getPlayer(0)) {
                units.add(unit);
            }
        }

        Assertions.assertTrue(new TriggerTestContext(game, game.getPlayer(0)).execute(action));
        Assertions.assertEquals(units.subList(0, action.applied.size()), action.applied);
        Assertions.assertEquals(2, action.applied.stream().filter(unit -> unit.findType() == spearman.findType()).count());
        Assertions.assertSame(this.scenario.getArcher(), archer != null ? archer.findType() : null);
        Assertions.assertTrue(second.isInGame());
        Assertions.assertEquals(2, action.getLimit());
    }

    @Test
    void remove_and_kill_should_take_the_units_out_with_their_cause() {
        Game game = this.createGame();
        TriggerTestContext context = new TriggerTestContext(game, game.getPlayer(0));
        Unit removed = this.spawn(game, 0, 0);
        Unit killed = this.spawn(game, 1, 1);
        Unit bystander = this.spawn(game, 2, 2);

        Assertions.assertTrue(context.execute(new RemoveUnitsAction(createFilter(PlayerSelector.CURRENT), RemovalCause.REMOVED,
                                                                    UnitAction.ALL_UNITS)));
        Assertions.assertEquals(List.of(RemovalCause.REMOVED), this.removals);

        Assertions.assertTrue(context.execute(new RemoveUnitsAction(createFilter(PlayerSelector.ENEMIES), RemovalCause.DEATH, 1)));
        Assertions.assertEquals(List.of(RemovalCause.REMOVED, RemovalCause.DEATH), this.removals);
        Assertions.assertFalse(removed.isInGame());
        Assertions.assertTrue(killed.isInGame() != bystander.isInGame(), "the limit of one unit");
    }

    @Test
    void a_killed_unit_should_have_no_hit_points_when_its_death_is_announced() {
        Game game = this.createGame();

        this.spawn(game, 0, 0);

        new TriggerTestContext(game, game.getPlayer(0)).execute(new RemoveUnitsAction(createFilter(PlayerSelector.CURRENT), RemovalCause.DEATH,
                                                                                      UnitAction.ALL_UNITS));

        Assertions.assertEquals(List.of(0), this.hitPoints);
    }

    @Test
    void the_walk_should_go_on_when_the_removal_of_a_unit_takes_another_with_it() {
        Game game = this.createGame();
        List<Unit> units = new ArrayList<>();

        for (int index = 0; index < 4; index++) {
            units.add(this.spawn(game, 0, index));
        }

        Unit first = game.getPool(Unit.KIND).findFirstUsed();

        Assertions.assertNotNull(first);

        this.victim = game.getPool(Unit.KIND).findNextUsed(first);

        new TriggerTestContext(game, game.getPlayer(0)).execute(new RemoveUnitsAction(createFilter(PlayerSelector.CURRENT), RemovalCause.REMOVED,
                                                                                      UnitAction.ALL_UNITS));

        Assertions.assertTrue(units.stream().noneMatch(Unit::isInGame));
        Assertions.assertEquals(4, this.removals.size());
    }

    @Test
    void the_walk_should_reach_each_unit_once_when_a_unit_leaves_with_the_one_after_it() {
        Game game = this.createGame();
        List<Unit> units = new ArrayList<>();

        for (int index = 0; index < 4; index++) {
            units.add(this.spawn(game, 0, index));
        }

        RemovePairAction action = new RemovePairAction(units.get(1), units.get(2));

        new TriggerTestContext(game, game.getPlayer(0)).execute(action);

        Assertions.assertEquals(List.of(units.get(0), units.get(1), units.get(3)), action.applied);
    }

    @Test
    void the_walk_should_end_when_each_removed_unit_is_replaced_by_a_new_one() {
        Game game = this.createGame();
        TriggerTestContext context = new TriggerTestContext(game, game.getPlayer(0));

        this.spawn(game, 0, 0);
        this.spawn(game, 0, 1);

        this.respawns = 10;

        context.execute(new RemoveUnitsAction(createFilter(PlayerSelector.CURRENT), RemovalCause.DEATH, UnitAction.ALL_UNITS));

        Assertions.assertEquals(2, this.removals.size());
        Assertions.assertEquals(2, createFilter(PlayerSelector.CURRENT).count(context));
    }

    @Test
    void give_should_count_only_the_units_that_change_their_owner() {
        Game game = this.createGame();
        TriggerTestContext context = new TriggerTestContext(game, game.getPlayer(0));

        for (int index = 0; index < 4; index++) {
            this.spawn(game, index % 2, index);
        }

        context.execute(new GiveUnitsAction(createFilter(PlayerSelector.ALL), PlayerSelector.CURRENT, 1));

        Assertions.assertEquals(3, createFilter(PlayerSelector.CURRENT).count(context));

        context.execute(new GiveUnitsAction(createFilter(PlayerSelector.ALL), PlayerSelector.ofSlot(6), UnitAction.ALL_UNITS));

        Assertions.assertEquals(3, createFilter(PlayerSelector.CURRENT).count(context), "nobody receives units of a slot without a player");
    }

    @Test
    void order_should_aim_the_units_at_the_center_of_the_destination() {
        Game game = this.createGame();
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        TriggerTestContext context = new TriggerTestContext(game, game.getPlayer(0));
        RectangleRegion gate = new RectangleRegion("gate", 200, 300, 299, 399);
        OrderType move = this.scenario.getMove();
        Unit first = this.spawn(game, 0, 0);
        Unit other = this.spawn(game, 1, 1);
        Unit held = this.spawn(game, 0, 2);

        game.getUnitLifecycle().enterContainer(held, null);

        Assertions.assertTrue(context.execute(new OrderUnitsAction(createFilter(PlayerSelector.CURRENT), move, gate, UnitAction.ALL_UNITS)));
        Assertions.assertSame(move, orders.findOrderType(first));
        Assertions.assertEquals(gate.getCenterX(), orders.getOrderTargetX(first));
        Assertions.assertEquals(gate.getCenterY(), orders.getOrderTargetY(first));
        Assertions.assertNotSame(move, orders.findOrderType(other));
        Assertions.assertNotSame(move, orders.findOrderType(held), "a unit off the map takes no order");
    }

    private @NotNull Unit spawn(@NotNull Game game, int player, int place) {
        Unit unit = SkirmishScenario.spawnUnit(game, game.getPlayer(player), this.scenario.getSpearman(), (place + 1) * UNIT_SPACING, UNIT_SPACING);

        Assertions.assertNotNull(unit);

        return unit;
    }

    /**
     * Records why and with which hit points a unit left the game, removes the chosen unit with it and replaces it while respawns are left.
     */
    private void recordRemoval(@NotNull UnitRemovedEvent event) {
        Game current = this.game;
        Unit other = this.victim;

        Assertions.assertNotNull(current);

        this.removals.add(event.getCause());
        this.hitPoints.add(current.getSystem(CombatSystem.KEY).getHitPoints(event.getUnit()));
        this.victim = null;

        if (other != null) {
            current.getUnitLifecycle().remove(other, RemovalCause.REMOVED);
        }

        if (this.respawns > 0) {
            this.respawns--;
            this.spawn(current, 0, this.respawns + 2);
        }
    }

    private @NotNull Game createGame() {
        Game created = Game.create(this.scenario.createDefinition(SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES))
                                                .addEventListeners((context, events) -> events.addListener(UnitRemovedEvent.TYPE,
                                                                                                           this::recordRemoval))
                                                .build(), createSetup());

        this.game = created;

        return created;
    }
}
