package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.column.ColumnTable;
import org.fogofwarlabs.sc4j.engine.combat.AttackBehavior;
import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.combat.GuardBehavior;
import org.fogofwarlabs.sc4j.engine.combat.StandardCombatSystem;
import org.fogofwarlabs.sc4j.engine.content.definition.*;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.economy.TypeAmounts;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.economy.StandardEconomySystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.movement.StandardMovementSystem;
import org.fogofwarlabs.sc4j.engine.order.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.combat.TargetFilter;
import org.fogofwarlabs.sc4j.engine.rules.combat.WeaponMount;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementSystem;
import org.fogofwarlabs.sc4j.engine.rules.requirement.declarative.CompletedUnitCondition;
import org.fogofwarlabs.sc4j.engine.rules.requirement.declarative.DeclarativeRequirementSystem;
import org.fogofwarlabs.sc4j.engine.rules.requirement.declarative.DeclarativeRequirements;
import org.fogofwarlabs.sc4j.engine.rules.requirement.declarative.Requirement;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.spatial.SpatialIndex;
import org.fogofwarlabs.sc4j.engine.spatial.StandardSpatialIndex;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

/**
 * Tests the engine default production system in an engine-only game: the queue spends the cost, waits for supply and requirements and creates
 * the unit after its build time, holds the mod's number of entries, cancelling refunds the mod's share and the held supply and keeps the order
 * of the other entries, the supply can be held from the enqueue, a producer that leaves the game gives its held supply back, the wait listener
 * tells a wait at the play step only while its producer stays in the game and the wait of a setup tick at the next play step, a trained unit
 * walks to its producer's rally point, and a trained unit acquires and kills an enemy with the engine combat default.
 */
final class StandardProductionSystemTest {
    private static final int UNIT_LIMIT = 16;
    private static final int ORDER_LIMIT = 16;
    private static final int FRAME_LIMIT = 400;

    private static final @NotNull TargetFilter GROUND_TARGETS = new TargetFilter.Builder().addLayer(MovementLayer.GROUND).build();

    private static final int SOLDIER_COST = 50;
    private static final int SOLDIER_TIME = 10;
    private static final int SOLDIER_SUPPLY = 2;
    private static final int HALL_SUPPLY = 10;

    private static final int SMALL_QUEUE_CAPACITY = 3;
    private static final int LARGE_QUEUE_CAPACITY = 8;

    private static final int HALF_REFUND_PERCENT = 50;
    private static final int PERCENT = 100;
    private static final int GOLD_IN_SOLDIERS = 10;

    private final @NotNull ResourceKind ore;
    private final @NotNull Faction humans;
    private final @NotNull CapacityKind supply;

    private final @NotNull OrderType guard;
    private final @NotNull OrderType attack;
    private final @NotNull OrderType move;

    private final @NotNull MotionProfile walker;
    private final @NotNull WeaponType rifle;

    private final @NotNull UnitType hall;
    private final @NotNull UnitType barracks;
    private final @NotNull UnitType academy;

    private final @NotNull UnitType soldier;
    private final @NotNull UnitType knight;
    private final @NotNull UnitType peasant;

    private final @NotNull List<@NotNull String> slotEvents;

    StandardProductionSystemTest() {
        this.ore    = new ResourceKind(ContentId.of("test", "ore"));
        this.humans = new Faction(ContentId.of("test", "humans"));
        this.supply = new CapacityKind(ContentId.of("test", "supply"));

        this.guard  = new OrderType(ContentId.of("test", "guard"));
        this.attack = new OrderType(ContentId.of("test", "attack"));
        this.move   = new OrderType(ContentId.of("test", "move"));

        this.walker = new MotionProfile(ContentId.of("test", "walker"));
        this.rifle  = new WeaponType(ContentId.of("test", "rifle"));

        this.hall     = new UnitType(ContentId.of("test", "hall"));
        this.barracks = new UnitType(ContentId.of("test", "barracks"));
        this.academy  = new UnitType(ContentId.of("test", "academy"));

        this.soldier = new UnitType(ContentId.of("test", "soldier"));
        this.knight  = new UnitType(ContentId.of("test", "knight"));
        this.peasant = new UnitType(ContentId.of("test", "peasant"));

        this.slotEvents = new ArrayList<>();
    }

    @Test
    void queued_units_spend_their_cost_and_complete_after_their_build_time() {
        Game game = this.createGame();
        CombatSystem combat = game.getSystem(CombatSystem.KEY);
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        Player player = game.getPlayer(0);
        ProductionSystem production = game.getSystem(ProductionSystem.KEY);
        Unit producer = this.createBase(game, player);

        game.getSystem(EconomySystem.KEY).setAmount(player, this.ore, 2 * SOLDIER_COST + 20);

        Assertions.assertSame(ActionVerdict.ALLOWED, production.enqueueUnit(producer, this.soldier));
        Assertions.assertSame(ActionVerdict.ALLOWED, production.enqueueUnit(producer, this.soldier));
        Assertions.assertSame(this.ore, production.enqueueUnit(producer, this.soldier).getResourceKind());
        Assertions.assertEquals(20, game.getSystem(EconomySystem.KEY).getAmount(player, this.ore));
        Assertions.assertEquals(2, production.getQueueLength(producer));

        this.runTicks(game, SOLDIER_TIME - 1);

        Assertions.assertEquals(1, production.getQueueRemainingTime(producer));
        Assertions.assertEquals(SOLDIER_TIME, production.getQueueTotalTime(producer));
        Assertions.assertEquals(0, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, player, this.soldier));

        this.runTicks(game, 1);

        Assertions.assertEquals(1, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.COMPLETED_UNIT_COUNT, player, this.soldier));
        Assertions.assertEquals(1, production.getQueueLength(producer));
        Assertions.assertEquals(List.of("cleared 0", "moved 1 to 0"), this.slotEvents);

        this.runTicks(game, SOLDIER_TIME);

        Assertions.assertEquals(2, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, player, this.soldier));
        Assertions.assertEquals(2 * SOLDIER_SUPPLY, game.getSystem(EconomySystem.KEY).getCapacityUsed(player, this.supply, this.humans));
        Assertions.assertEquals(0, production.getQueueLength(producer));

        Unit trained = this.findUnit(game, this.soldier);

        Assertions.assertSame(this.guard, orders.getOrderType(trained));
        Assertions.assertEquals(producer.getPositionX(), trained.getPositionX());
        Assertions.assertTrue(combat.getHitPoints(trained) > 0);
    }

    @Test
    void cancel_refunds_the_entry_and_moves_the_later_entries_up() {
        Game game = this.createGame();
        Player player = game.getPlayer(0);
        ProductionSystem production = game.getSystem(ProductionSystem.KEY);
        Unit producer = this.createBase(game, player);

        game.getSystem(EconomySystem.KEY).setAmount(player, this.ore, 2 * SOLDIER_COST);
        game.getContent().getPlayerTable(UnitType.KIND).set(PlayerProperties.UNIT_AVAILABLE, player, this.knight, true);
        production.enqueueUnit(producer, this.soldier);
        this.runTicks(game, 1);

        Assertions.assertTrue(production.cancel(producer, 0));
        Assertions.assertFalse(production.cancel(producer, 0));
        Assertions.assertEquals(2 * SOLDIER_COST, game.getSystem(EconomySystem.KEY).getAmount(player, this.ore));
        Assertions.assertEquals(0, game.getSystem(EconomySystem.KEY).getCapacityUsed(player, this.supply, this.humans));

        production.enqueueUnit(producer, this.soldier);
        production.enqueueUnit(producer, this.soldier);
        this.slotEvents.clear();

        Assertions.assertTrue(production.cancel(producer, 0));
        Assertions.assertEquals(List.of("moved 1 to 0"), this.slotEvents);
        Assertions.assertEquals(1, production.getQueueLength(producer));
        Assertions.assertSame(this.soldier, production.getQueuedType(producer, 0));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> production.getQueuedType(producer, 1));
    }

    @Test
    void a_full_queue_refuses_the_next_entry_and_takes_nothing() {
        Game game = this.createGame(SMALL_QUEUE_CAPACITY, UnaryOperator.identity());
        Player player = game.getPlayer(0);
        ProductionSystem production = game.getSystem(ProductionSystem.KEY);
        Unit producer = this.createBase(game, player);

        game.getSystem(EconomySystem.KEY).setAmount(player, this.ore, GOLD_IN_SOLDIERS * SOLDIER_COST);

        Assertions.assertEquals(SMALL_QUEUE_CAPACITY, production.getQueueCapacity(producer));

        for (int slot = 0; slot < SMALL_QUEUE_CAPACITY; slot++) {
            Assertions.assertTrue(production.enqueueUnit(producer, this.soldier).isAllowed());
            Assertions.assertEquals(slot + 1, production.getQueueLength(producer));
        }

        Assertions.assertSame(ActionVerdict.QUEUE_FULL, production.checkTraining(producer, this.soldier));
        Assertions.assertSame(ActionVerdict.QUEUE_FULL, production.enqueueUnit(producer, this.soldier));
        Assertions.assertEquals(SMALL_QUEUE_CAPACITY, production.getQueueLength(producer));
        Assertions.assertEquals((GOLD_IN_SOLDIERS - SMALL_QUEUE_CAPACITY) * SOLDIER_COST,
                                game.getSystem(EconomySystem.KEY).getAmount(player, this.ore));
    }

    @Test
    void a_queue_capacity_declares_its_entry_columns() {
        ColumnTable columns = this.createGame(SMALL_QUEUE_CAPACITY, UnaryOperator.identity()).getPool(Unit.KIND).getColumns();

        Assertions.assertThrows(IllegalArgumentException.class, () -> new StandardProductionSystem.Builder(0));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new StandardProductionSystem.Builder(StandardProductionSystem.MAXIMUM_QUEUE_CAPACITY + 1));
        Assertions.assertTrue(columns.contains(StandardProductionSystem.QUEUE_LENGTH));
        Assertions.assertTrue(columns.contains(StandardProductionSystem.QUEUE_ENTRIES.get(SMALL_QUEUE_CAPACITY - 1)));
        Assertions.assertFalse(columns.contains(StandardProductionSystem.QUEUE_ENTRIES.get(SMALL_QUEUE_CAPACITY)));
    }

    @Test
    void cancel_refunds_the_mod_share_and_keeps_the_order_of_the_other_entries() {
        Game game = this.createGame(SkirmishScenario.QUEUE_CAPACITY, settings -> settings.setQueueRefundPercent(HALF_REFUND_PERCENT));
        Player player = game.getPlayer(0);
        ProductionSystem production = game.getSystem(ProductionSystem.KEY);
        Unit producer = this.createBase(game, player);

        game.getSystem(EconomySystem.KEY).setAmount(player, this.ore, 3 * SOLDIER_COST);
        game.getContent().getPlayerTable(UnitType.KIND).set(PlayerProperties.UNIT_AVAILABLE, player, this.knight, true);
        SkirmishScenario.spawnUnit(game, player, this.academy, 300, 100);
        production.enqueueUnit(producer, this.soldier);
        production.enqueueUnit(producer, this.knight);
        production.enqueueUnit(producer, this.soldier);
        this.runTicks(game, 1);

        Assertions.assertTrue(production.isQueueStarted(producer));
        Assertions.assertEquals(SOLDIER_SUPPLY, game.getSystem(EconomySystem.KEY).getCapacityUsed(player, this.supply, this.humans));
        Assertions.assertTrue(production.cancel(producer, 1));
        Assertions.assertEquals(SOLDIER_COST * HALF_REFUND_PERCENT / PERCENT, game.getSystem(EconomySystem.KEY).getAmount(player, this.ore));
        Assertions.assertEquals(SOLDIER_SUPPLY, game.getSystem(EconomySystem.KEY).getCapacityUsed(player, this.supply, this.humans),
                                "a waiting entry holds no supply");
        Assertions.assertEquals(List.of(this.soldier, this.soldier),
                                List.of(production.getQueuedType(producer, 0), production.getQueuedType(producer, 1)));
        Assertions.assertTrue(production.isQueueStarted(producer), "the started front entry goes on");

        Assertions.assertTrue(production.cancel(producer, 0));
        Assertions.assertEquals(0, game.getSystem(EconomySystem.KEY).getCapacityUsed(player, this.supply, this.humans),
                                "the started entry gives its supply back");
        Assertions.assertEquals(SOLDIER_COST, game.getSystem(EconomySystem.KEY).getAmount(player, this.ore));
        Assertions.assertFalse(production.isQueueStarted(producer));
        Assertions.assertEquals(1, production.getQueueLength(producer));
    }

    @Test
    void supply_held_when_queued_is_taken_at_the_enqueue_and_given_back_by_a_cancel() {
        Game game = this.createGame(LARGE_QUEUE_CAPACITY, settings -> settings.setCapacityHeldWhenQueued(true));
        Player player = game.getPlayer(0);
        ProductionSystem production = game.getSystem(ProductionSystem.KEY);
        Unit producer = this.createBase(game, player);
        int fitting = HALL_SUPPLY / SOLDIER_SUPPLY;

        game.getSystem(EconomySystem.KEY).setAmount(player, this.ore, (fitting + 1) * SOLDIER_COST);

        for (int slot = 0; slot < fitting; slot++) {
            Assertions.assertSame(ActionVerdict.ALLOWED, production.checkWaiting(producer, this.soldier),
                                  "an entry that holds its supply never waits");
            Assertions.assertTrue(production.enqueueUnit(producer, this.soldier).isAllowed());
        }

        Assertions.assertSame(this.supply, production.enqueueUnit(producer, this.soldier).getCapacityKind(), "no supply left");
        Assertions.assertFalse(production.isWaitingForCapacity(producer), "an entry that holds its supply does not wait for it");
        Assertions.assertEquals(SOLDIER_COST, game.getSystem(EconomySystem.KEY).getAmount(player, this.ore));
        Assertions.assertEquals(HALL_SUPPLY, game.getSystem(EconomySystem.KEY).getCapacityUsed(player, this.supply, this.humans));

        Assertions.assertTrue(production.cancel(producer, fitting - 1));
        Assertions.assertEquals(HALL_SUPPLY - SOLDIER_SUPPLY, game.getSystem(EconomySystem.KEY).getCapacityUsed(player, this.supply, this.humans));

        this.runTicks(game, SOLDIER_TIME);

        Assertions.assertEquals(1, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, player, this.soldier));
        Assertions.assertEquals(HALL_SUPPLY - SOLDIER_SUPPLY, game.getSystem(EconomySystem.KEY).getCapacityUsed(player, this.supply, this.humans),
                                "a made unit keeps the supply its entry held");
    }

    @Test
    void a_producer_that_leaves_the_game_gives_back_the_supply_its_entries_hold() {
        Game game = this.createGame();
        Player player = game.getPlayer(0);
        ProductionSystem production = game.getSystem(ProductionSystem.KEY);
        Unit producer = this.createBase(game, player);

        game.getSystem(EconomySystem.KEY).setAmount(player, this.ore, 2 * SOLDIER_COST);
        production.enqueueUnit(producer, this.soldier);
        production.enqueueUnit(producer, this.soldier);
        this.runTicks(game, 1);

        Assertions.assertEquals(SOLDIER_SUPPLY, game.getSystem(EconomySystem.KEY).getCapacityUsed(player, this.supply, this.humans));

        game.getUnitLifecycle().remove(producer, RemovalCause.DEATH);

        Assertions.assertEquals(0, game.getSystem(EconomySystem.KEY).getCapacityUsed(player, this.supply, this.humans));
        Assertions.assertEquals(0, game.getSystem(EconomySystem.KEY).getAmount(player, this.ore), "the spent cost is lost");

        this.runTicks(game, 2 * SOLDIER_TIME);

        Assertions.assertEquals(0, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, player, this.soldier));
    }

    @Test
    void requirements_and_supply_hold_production_back() {
        Game game = this.createGame();
        Player player = game.getPlayer(0);
        ProductionSystem production = game.getSystem(ProductionSystem.KEY);
        Unit producer = SkirmishScenario.spawnUnit(game, player, this.barracks, 100, 100);

        Assertions.assertNotNull(producer);

        game.getSystem(EconomySystem.KEY).setAmount(player, this.ore, 10 * SOLDIER_COST);
        game.getContent().getPlayerTable(UnitType.KIND).set(PlayerProperties.UNIT_AVAILABLE, player, this.knight, true);

        Assertions.assertEquals(ActionVerdict.Reason.MISSING_REQUIREMENT, production.enqueueUnit(producer, this.knight).getReason());
        Assertions.assertSame(this.supply, production.checkWaiting(producer, this.soldier).getCapacityKind(), "the entry would wait for supply");
        Assertions.assertSame(ActionVerdict.ALLOWED, production.enqueueUnit(producer, this.soldier));

        this.runTicks(game, 1);

        Assertions.assertEquals(1, production.getWaitStarts().getCount(), "the wait starts in the first tick");
        Assertions.assertSame(producer, production.getWaitStarts().getProducer(0));
        Assertions.assertSame(this.supply, production.getWaitStarts().getVerdict(0).getCapacityKind());

        production.getWaitStarts().clear();
        this.runTicks(game, 2 * SOLDIER_TIME);

        Assertions.assertEquals(0, production.getWaitStarts().getCount(), "a wait starts once");
        Assertions.assertEquals(0, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, player, this.soldier));
        Assertions.assertEquals(0, production.getQueueRemainingTime(producer));
        Assertions.assertTrue(production.isWaitingForCapacity(producer), "the front entry waits for supply");

        SkirmishScenario.spawnUnit(game, player, this.hall, 200, 100);
        SkirmishScenario.spawnUnit(game, player, this.academy, 300, 100);

        Assertions.assertFalse(production.isWaitingForCapacity(producer), "the supply is there");
        Assertions.assertSame(ActionVerdict.ALLOWED, production.enqueueUnit(producer, this.knight));

        this.runTicks(game, 2 * SOLDIER_TIME);

        Assertions.assertEquals(1, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, player, this.soldier));
        Assertions.assertEquals(1, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, player, this.knight));
    }

    @Test
    void the_wait_listener_tells_a_wait_at_the_play_step_while_its_producer_stays_in_the_game() {
        Game game = this.createGame();
        Simulation simulation = new Simulation(game);
        Player player = game.getPlayer(0);
        ProductionSystem production = game.getSystem(ProductionSystem.KEY);
        Unit staying = SkirmishScenario.spawnUnit(game, player, this.barracks, 100, 100);
        Unit leaving = SkirmishScenario.spawnUnit(game, player, this.barracks, 200, 100);
        List<Unit> told = new ArrayList<>();

        Assertions.assertNotNull(staying);
        Assertions.assertNotNull(leaving);

        simulation.addTickListener(new ProductionWaitListener(simulation.getEffects(), (producer, verdict) -> told.add(producer)));
        game.getSystem(EconomySystem.KEY).setAmount(player, this.ore, 2 * SOLDIER_COST);

        Assertions.assertSame(ActionVerdict.ALLOWED, production.enqueueUnit(staying, this.soldier));
        Assertions.assertSame(ActionVerdict.ALLOWED, production.enqueueUnit(leaving, this.soldier));

        simulation.tick();

        Assertions.assertEquals(List.of(), told, "the tick only submits the waits");

        game.getUnitLifecycle().remove(leaving, RemovalCause.REMOVED);

        int played = simulation.getEffects().play();

        Assertions.assertEquals(2, played, "both waits play");
        Assertions.assertEquals(List.of(staying), told, "a producer that left the game before the play step is not told");
    }

    @Test
    void the_wait_listener_tells_a_wait_of_a_setup_tick_at_the_next_play_step() {
        Game game = this.createGame();
        Simulation simulation = new Simulation(game);
        ProductionWaits waits = game.getSystem(ProductionSystem.KEY).getWaitStarts();
        Unit producer = SkirmishScenario.spawnUnit(game, game.getPlayer(0), this.barracks, 100, 100);
        List<Unit> told = new ArrayList<>();

        Assertions.assertNotNull(producer);

        simulation.addTickListener(new ProductionWaitListener(simulation.getEffects(), (unit, verdict) -> told.add(unit)));

        // The standard production system runs in running ticks only: the wait recorded here stands for one that the setup tick started.
        waits.record(simulation.getTick(), producer, ActionVerdict.ofMissingCapacity(this.supply));
        simulation.setupTick();

        Assertions.assertEquals(List.of(), told, "the setup tick only submits the wait");
        Assertions.assertEquals(0, waits.getCount(), "the listener drops the wait");
        Assertions.assertEquals(0, simulation.getEffects().getPendingCount(), "the wait of a setup tick is final");
        Assertions.assertEquals(1, simulation.getEffects().play());
        Assertions.assertEquals(List.of(producer), told);
    }

    @Test
    void trained_units_walk_to_the_rally_point_of_their_producer() {
        Game game = this.createGame();
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        Player player = game.getPlayer(0);
        ProductionSystem production = game.getSystem(ProductionSystem.KEY);
        RallyPoints rallyPoints = game.getSystem(RallyPoints.KEY);
        Unit producer = this.createBase(game, player);
        MutablePoint point = new MutablePoint();

        Assertions.assertFalse(rallyPoints.getRallyPoint(producer, point));
        Assertions.assertSame(ActionVerdict.ALLOWED, rallyPoints.setRallyPoint(producer, 100, 220));
        Assertions.assertTrue(rallyPoints.getRallyPoint(producer, point));
        Assertions.assertEquals(220, point.getY());

        game.getSystem(EconomySystem.KEY).setAmount(player, this.ore, SOLDIER_COST);
        production.enqueueUnit(producer, this.soldier);
        this.runTicks(game, SOLDIER_TIME);

        Unit trained = this.findUnit(game, this.soldier);

        Assertions.assertSame(this.move, orders.getOrderType(trained));

        this.runTicks(game, FRAME_LIMIT);

        Assertions.assertSame(this.guard, orders.getOrderType(trained));
        Assertions.assertEquals(220, trained.getPositionY());

        rallyPoints.clearRallyPoint(producer);

        Assertions.assertFalse(rallyPoints.getRallyPoint(producer, point));
    }

    @Test
    void a_trained_soldier_acquires_and_kills_an_enemy() {
        Game game = this.createGame();
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        Simulation simulation = new Simulation(game);
        Player player = game.getPlayer(0);
        Player enemy = game.getPlayer(1);
        ProductionSystem production = game.getSystem(ProductionSystem.KEY);
        Unit producer = this.createBase(game, player);
        Unit victim = SkirmishScenario.spawnUnit(game, enemy, this.peasant, 160, 100);

        Assertions.assertNotNull(victim);

        game.getSystem(EconomySystem.KEY).setAmount(player, this.ore, SOLDIER_COST);
        production.enqueueUnit(producer, this.soldier);

        for (int tick = 0; tick < FRAME_LIMIT && game.getPool(Unit.KIND).isAllocated(victim.getIndex()); tick++) {
            simulation.tick();
        }

        Unit trained = this.findUnit(game, this.soldier);

        Assertions.assertFalse(game.getPool(Unit.KIND).isAllocated(victim.getIndex()));
        Assertions.assertEquals(0, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, enemy, this.peasant));
        Assertions.assertTrue(trained.getPositionX() > producer.getPositionX());

        simulation.tick();

        Assertions.assertSame(this.guard, orders.getOrderType(trained));
    }

    private @NotNull Unit createBase(@NotNull Game game, @NotNull Player player) {
        Assertions.assertNotNull(SkirmishScenario.spawnUnit(game, player, this.hall, 40, 100));

        Unit producer = SkirmishScenario.spawnUnit(game, player, this.barracks, 100, 100);

        Assertions.assertNotNull(producer);
        Assertions.assertEquals(HALL_SUPPLY, game.getSystem(EconomySystem.KEY).getCapacityProvided(player, this.supply, this.humans));

        return producer;
    }

    private @NotNull Unit findUnit(@NotNull Game game, @NotNull UnitType type) {
        EntityPool<Unit> units = game.getPool(Unit.KIND);

        for (Unit unit = units.getFirstUsed(); unit != null; unit = units.getNextUsed(unit)) {
            if (unit.getType() == type) {
                return unit;
            }
        }

        return Assertions.fail("No unit of " + type);
    }

    private void runTicks(@NotNull Game game, int count) {
        Simulation simulation = new Simulation(game);

        for (int tick = 0; tick < count; tick++) {
            simulation.tick();
        }
    }

    private @NotNull Game createGame() {
        return this.createGame(SkirmishScenario.QUEUE_CAPACITY, UnaryOperator.identity());
    }

    private @NotNull Game createGame(int queueCapacity, @NotNull UnaryOperator<StandardProductionSystem.@NotNull Builder> settings) {
        DeclarativeRequirements requirements = new DeclarativeRequirements.Builder()
                .requireBuild(this.knight, Requirement.allOf(new CompletedUnitCondition(this.academy)))
                .build();
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                .setPoolCapacity(StandardOrderSystem.QUEUED_ORDERS, ORDER_LIMIT)
                .useSystem(SpatialIndex.KEY, context -> new StandardSpatialIndex())
                .useSystem(MovementSystem.KEY, context -> new StandardMovementSystem(SkirmishScenario.MOTION_MODEL))
                .useSystem(EconomySystem.KEY, context -> new StandardEconomySystem())
                .useSystem(RequirementSystem.KEY, context -> new DeclarativeRequirementSystem(requirements))
                .useSystem(CombatSystem.KEY, context -> new StandardCombatSystem())
                .useSystem(RallyPoints.KEY, context -> new StandardRallyPoints(this.move))
                .useSystem(ProductionSystem.KEY, context -> settings.apply(new StandardProductionSystem.Builder(queueCapacity)).build())
                .useSystem(OrderSystem.KEY, context -> new StandardOrderSystem(this::registerBehaviors))
                .addHook(ProductionSystem.QUEUE_SLOT_CLEARED, context -> (producer, slot) -> this.slotEvents.add("cleared " + slot))
                .addHook(ProductionSystem.QUEUE_SLOT_MOVED, context -> this::recordSlotMoved)
                .addTickPhase(StandardProductionSystemTest::updateOrders)
                .addTickPhase(ProductionSystem.KEY)
                .addTickPhase(MovementSystem.KEY);

        builder.getContent().register(this.ore);
        builder.getContent().register(this.humans);
        builder.getContent().register(this.supply,
                                      new TypeDefinition.Builder<>(CapacityKind.KIND).set(CapacityKindProperties.PER_FACTION, true).build());
        builder.getContent().register(this.guard);
        builder.getContent().register(this.attack);
        builder.getContent().register(this.move);
        builder.getContent().register(this.walker, new TypeDefinition.Builder<>(MotionProfile.KIND).set(MotionProperties.TOP_SPEED, 512)
                                                                                                   .set(MotionProperties.ACCELERATION, 64)
                                                                                                   .set(MotionProperties.STOPPING_DISTANCE, 2048)
                                                                                                   .set(MotionProperties.TURN_RATE, 40)
                                                                                                   .build());
        builder.getContent().register(this.rifle, new TypeDefinition.Builder<>(WeaponType.KIND).set(WeaponProperties.DAMAGE, 6)
                                                                                               .set(WeaponProperties.DAMAGE_FACTOR, 1)
                                                                                               .set(WeaponProperties.COOLDOWN, 15)
                                                                                               .set(WeaponProperties.MAXIMUM_RANGE, 32)
                                                                                               .set(WeaponProperties.TARGETS, GROUND_TARGETS)
                                                                                               .build());
        builder.getContent().register(this.hall, this.createBuilding().set(UnitProperties.CAPACITY_PROVIDED, TypeAmounts.of(this.supply, HALL_SUPPLY))
                                                     .build());
        builder.getContent().register(this.barracks, this.createBuilding().build());
        builder.getContent().register(this.academy, this.createBuilding().build());
        builder.getContent().register(this.soldier, this.createFighter().build());
        builder.getContent().register(this.knight, this.createFighter().build());
        builder.getContent().register(this.peasant, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.FACTION, this.humans)
                                                                                               .set(UnitProperties.MOTION_PROFILE, this.walker)
                                                                                               .set(UnitProperties.HIT_POINTS, 10)
                                                                                               .build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", new byte[0])).addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, null))
                                                                                       .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, 1, 1, null))
                                                                                       .build();
        Game game = Game.create(builder.build(), setup);

        for (int index = 0; index < game.getPlayerCount(); index++) {
            game.getContent().getPlayerTable(UnitType.KIND).set(PlayerProperties.UNIT_AVAILABLE, game.getPlayer(index), this.soldier, true);
        }

        return game;
    }

    private @NotNull TypeDefinition.Builder<UnitType> createBuilding() {
        return new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.FACTION, this.humans)
                                                          .set(UnitProperties.HIT_POINTS, 100)
                                                          .add(UnitProperties.TAGS, UnitTag.STRUCTURE);
    }

    private @NotNull TypeDefinition.Builder<UnitType> createFighter() {
        return new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.FACTION, this.humans)
                                                          .set(UnitProperties.MOTION_PROFILE, this.walker)
                                                          .set(UnitProperties.HIT_POINTS, 20)
                                                          .set(UnitProperties.WEAPONS, List.of(WeaponMount.of(this.rifle)))
                                                          .set(UnitProperties.TARGET_ACQUISITION_RANGE, 96)
                                                          .set(UnitProperties.COST, ResourceCost.of(this.ore, SOLDIER_COST))
                                                          .set(UnitProperties.BUILD_TIME, SOLDIER_TIME)
                                                          .set(UnitProperties.CAPACITY_USED, TypeAmounts.of(this.supply, SOLDIER_SUPPLY))
                                                          .set(UnitProperties.IDLE_ORDER, this.guard);
    }

    private void registerBehaviors(@NotNull Game game, @NotNull OrderRegistry<OrderBehavior<OrderContext>> behaviors) {
        CombatSystem combat = game.getSystem(CombatSystem.KEY);

        behaviors.register(this.guard, new GuardBehavior(combat, this.attack));
        behaviors.register(this.attack, new AttackBehavior(combat));
        behaviors.register(this.move, new MoveBehavior(0));
    }

    private void recordSlotMoved(@NotNull Unit producer, int slot, int sourceSlot) {
        this.slotEvents.add("moved " + sourceSlot + " to " + slot);
    }

    private static void updateOrders(@NotNull Game game) {
        EntityPool<Unit> units = game.getPool(Unit.KIND);

        for (Unit unit = units.getFirstUsed(); unit != null; unit = units.getNextUsed(unit)) {
            game.getSystem(OrderSystem.KEY).update(unit);
        }
    }
}
