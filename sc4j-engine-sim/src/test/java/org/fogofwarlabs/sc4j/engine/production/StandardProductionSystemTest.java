package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.collision.CollisionSystem;
import org.fogofwarlabs.sc4j.engine.collision.StandardCollisionSystem;
import org.fogofwarlabs.sc4j.engine.combat.AttackBehavior;
import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.combat.GuardBehavior;
import org.fogofwarlabs.sc4j.engine.combat.StandardCombatSystem;
import org.fogofwarlabs.sc4j.engine.content.definition.*;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.economy.TypeAmounts;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.content.value.CollisionShape;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.economy.StandardEconomySystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.event.EventListenerFactory;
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
import org.fogofwarlabs.sc4j.engine.rules.requirement.declarative.DeclarativeRequirements;
import org.fogofwarlabs.sc4j.engine.rules.requirement.declarative.Requirement;
import org.fogofwarlabs.sc4j.engine.rules.requirement.declarative.StandardRequirementSystem;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.spatial.SpatialIndex;
import org.fogofwarlabs.sc4j.engine.spatial.StandardSpatialIndex;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.UnaryOperator;

/**
 * Tests the engine default production system: queue costs, capacity and supply waits, cancel refunds, the wait listener, rally points and
 * trained units in combat.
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

    private static final int GATE_EXTENT = 16;
    private static final int COLLISION_SEARCH_DISTANCE = 64;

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
    private final @NotNull UnitType gate;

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
        this.gate     = new UnitType(ContentId.of("test", "gate"));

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

        Assertions.assertSame(ActionVerdict.ALLOWED, enqueue(game, producer, this.soldier));
        Assertions.assertSame(ActionVerdict.ALLOWED, enqueue(game, producer, this.soldier));
        Assertions.assertSame(this.ore, enqueue(game, producer, this.soldier).findResourceKind());
        Assertions.assertEquals(20, game.getSystem(EconomySystem.KEY).getAmount(player, this.ore));
        Assertions.assertEquals(2, production.getQueueLength(producer));

        this.runTicks(game, SOLDIER_TIME - 1);

        Assertions.assertEquals(1, production.getQueueRemainingTime(producer));
        Assertions.assertEquals(SOLDIER_TIME, production.getQueueTotalTime(producer));
        Assertions.assertEquals(0, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, player, this.soldier));

        this.runTicks(game, 1);

        Assertions.assertEquals(1, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.COMPLETED_UNIT_COUNT, player, this.soldier));
        Assertions.assertEquals(1, production.getQueueLength(producer));
        Assertions.assertEquals(List.of("cleared 0 produced", "moved 1 to 0"), this.slotEvents);

        this.runTicks(game, SOLDIER_TIME);

        Assertions.assertEquals(2, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, player, this.soldier));
        Assertions.assertEquals(2 * SOLDIER_SUPPLY, game.getSystem(EconomySystem.KEY).getCapacityUsed(player, this.supply, this.humans));
        Assertions.assertEquals(0, production.getQueueLength(producer));

        Unit trained = this.findUnit(game, this.soldier);

        Assertions.assertSame(this.guard, orders.findOrderType(trained));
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
        enqueue(game, producer, this.soldier);
        this.runTicks(game, 1);

        Assertions.assertTrue(cancel(game, producer, 0));
        Assertions.assertFalse(cancel(game, producer, 0));
        Assertions.assertEquals(2 * SOLDIER_COST, game.getSystem(EconomySystem.KEY).getAmount(player, this.ore));
        Assertions.assertEquals(0, game.getSystem(EconomySystem.KEY).getCapacityUsed(player, this.supply, this.humans));

        enqueue(game, producer, this.soldier);
        enqueue(game, producer, this.soldier);
        this.slotEvents.clear();

        Assertions.assertTrue(cancel(game, producer, 0));
        Assertions.assertEquals(List.of("cleared 0 cancelled", "moved 1 to 0"), this.slotEvents);
        Assertions.assertEquals(1, production.getQueueLength(producer));
        Assertions.assertSame(this.soldier, production.getQueueEntries(producer).get(0).getType());
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> production.getQueueEntries(producer).get(1).getType());
    }

    @Test
    void the_entries_read_the_type_and_the_target_each_was_queued_with() {
        Game game = this.createGame();
        Player player = game.getPlayer(0);
        ProductionSystem production = game.getSystem(ProductionSystem.KEY);
        ActionRequest request = game.getPlayerActions().getRequest(player);
        Unit producer = this.createBase(game, player);
        Unit academy = SkirmishScenario.spawnUnit(game, player, this.academy, 300, 100);

        Assertions.assertNotNull(academy);

        game.getSystem(EconomySystem.KEY).setAmount(player, this.ore, 3 * SOLDIER_COST);

        Assertions.assertSame(ActionVerdict.ALLOWED, production.enqueue(request.getPreview(), producer, this.soldier, OrderTarget.NONE));
        Assertions.assertTrue(production.getQueueEntries(producer).isEmpty(), "a preview queues nothing");
        Assertions.assertSame(ActionVerdict.ALLOWED, production.enqueue(request, producer, this.soldier, OrderTarget.NONE));
        Assertions.assertSame(ActionVerdict.ALLOWED, production.enqueue(request, producer, this.knight, OrderTarget.of(40, 60, academy, this.hall)));
        Assertions.assertSame(ActionVerdict.ALLOWED, production.enqueue(request, producer, this.soldier, OrderTarget.ofPoint(70, 80)));

        List<QueueEntry> entries = production.getQueueEntries(producer);

        Assertions.assertEquals(3, entries.size());
        Assertions.assertSame(producer, entries.get(1).getProducer());
        Assertions.assertEquals(1, entries.get(1).getSlot());
        Assertions.assertSame(this.knight, entries.get(1).getType());
        Assertions.assertTrue(entries.get(0).getTarget().isNone());
        Assertions.assertSame(academy, entries.get(1).getTarget().findUnit());
        Assertions.assertSame(this.hall, entries.get(1).getTarget().findOperand());
        Assertions.assertEquals(40, entries.get(1).getTarget().getX());
        Assertions.assertTrue(entries.get(2).getTarget().hasPoint());
        Assertions.assertEquals(80, entries.get(2).getTarget().getY());

        Assertions.assertTrue(cancel(game, producer, 0));

        Assertions.assertSame(academy, production.getQueueEntries(producer).getFirst().getTarget().findUnit(), "the payload moves with its entry");
        Assertions.assertEquals(70, production.getQueueEntries(producer).getLast().getTarget().getX());
    }

    @Test
    void moving_an_entry_shifts_the_entries_between_and_restarts_a_started_front_entry() {
        Game game = this.createGame();
        Player player = game.getPlayer(0);
        ProductionSystem production = game.getSystem(ProductionSystem.KEY);
        Unit producer = this.createBase(game, player);

        game.getSystem(EconomySystem.KEY).setAmount(player, this.ore, 3 * SOLDIER_COST);
        game.getContent().getPlayerTable(UnitType.KIND).set(PlayerProperties.UNIT_AVAILABLE, player, this.knight, true);
        SkirmishScenario.spawnUnit(game, player, this.academy, 300, 100);
        enqueue(game, producer, this.soldier);
        enqueue(game, producer, this.soldier);
        enqueue(game, producer, this.knight);
        this.runTicks(game, 1);
        this.slotEvents.clear();

        Assertions.assertTrue(production.isQueueStarted(producer));
        Assertions.assertEquals(SOLDIER_SUPPLY, game.getSystem(EconomySystem.KEY).getCapacityUsed(player, this.supply, this.humans));

        production.moveQueueEntry(production.getQueueEntries(producer).get(2), 0);

        Assertions.assertEquals(List.of("moved 2 to 0", "moved 0 to 1", "moved 1 to 2"), this.slotEvents);
        Assertions.assertEquals(List.of(this.knight, this.soldier, this.soldier),
                                production.getQueueEntries(producer).stream().map(QueueEntry::getType).toList());
        Assertions.assertFalse(production.isQueueStarted(producer), "the started front entry stopped");
        Assertions.assertEquals(0, game.getSystem(EconomySystem.KEY).getCapacityUsed(player, this.supply, this.humans));
        Assertions.assertEquals(0, game.getSystem(EconomySystem.KEY).getAmount(player, this.ore), "a move spends and refunds nothing");
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> production.moveQueueEntry(production.getQueueEntries(producer).getFirst(), 3));

        this.runTicks(game, SOLDIER_TIME);

        Assertions.assertEquals(1, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.COMPLETED_UNIT_COUNT, player, this.knight));
    }

    @Test
    void an_entry_stays_itself_while_queued_and_an_entry_that_left_the_queue_is_refused() {
        Game game = this.createGame();
        Player player = game.getPlayer(0);
        ProductionSystem production = game.getSystem(ProductionSystem.KEY);
        ActionRequest request = game.getPlayerActions().getRequest(player);
        Unit producer = this.createBase(game, player);

        game.getSystem(EconomySystem.KEY).setAmount(player, this.ore, 3 * SOLDIER_COST);
        game.getContent().getPlayerTable(UnitType.KIND).set(PlayerProperties.UNIT_AVAILABLE, player, this.knight, true);
        SkirmishScenario.spawnUnit(game, player, this.academy, 300, 100);
        enqueue(game, producer, this.soldier);
        enqueue(game, producer, this.soldier);
        enqueue(game, producer, this.knight);

        List<QueueEntry> entries = production.getQueueEntries(producer);
        QueueEntry first = entries.get(0);
        QueueEntry knight = entries.get(2);

        Assertions.assertEquals(knight, production.getQueueEntries(producer).get(2), "two reads of one entry are equal");
        Assertions.assertNotEquals(first, entries.get(1));
        Assertions.assertSame(ActionVerdict.ALLOWED, production.cancelTraining(request, first));

        Assertions.assertEquals(1, knight.getSlot(), "a kept entry follows its slot");
        Assertions.assertSame(this.knight, knight.getType());
        Assertions.assertSame(ActionVerdict.INVALID_TARGET, production.cancelTraining(request, first), "a cancelled entry is not in the queue");
        Assertions.assertThrows(IllegalStateException.class, first::getType);
        Assertions.assertThrows(IllegalArgumentException.class, () -> production.moveQueueEntry(first, 0));
        Assertions.assertEquals(SOLDIER_COST, game.getSystem(EconomySystem.KEY).getAmount(player, this.ore), "only the first cancel refunds");

        production.moveQueueEntry(knight, 0);

        Assertions.assertEquals(List.of(this.knight, this.soldier), production.getQueueEntries(producer).stream().map(QueueEntry::getType).toList());
    }

    @Test
    void a_producer_offers_the_types_it_trains_whose_requirement_can_be_met() {
        Game game = this.createGame();
        Player player = game.getPlayer(0);
        ProductionSystem production = game.getSystem(ProductionSystem.KEY);
        Unit producer = this.createBase(game, player);
        Unit hall = this.findUnit(game, this.hall);

        Assertions.assertTrue(production.isOffered(producer, this.soldier));
        Assertions.assertTrue(production.isOffered(producer, this.knight), "the academy can still be built");
        Assertions.assertFalse(production.isOffered(producer, this.peasant), "the barracks does not train it");
        Assertions.assertFalse(production.isOffered(hall, this.soldier), "the hall trains nothing");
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
            Assertions.assertTrue(enqueue(game, producer, this.soldier).isAllowed());
            Assertions.assertEquals(slot + 1, production.getQueueLength(producer));
        }

        Assertions.assertSame(ActionVerdict.QUEUE_FULL, production.checkTraining(producer, this.soldier));
        Assertions.assertSame(ActionVerdict.QUEUE_FULL, enqueue(game, producer, this.soldier));
        Assertions.assertEquals(SMALL_QUEUE_CAPACITY, production.getQueueLength(producer));
        Assertions.assertEquals((GOLD_IN_SOLDIERS - SMALL_QUEUE_CAPACITY) * SOLDIER_COST,
                                game.getSystem(EconomySystem.KEY).getAmount(player, this.ore));
    }

    @Test
    void a_queue_capacity_lies_between_one_and_the_maximum() {
        Game game = this.createGame(SMALL_QUEUE_CAPACITY, UnaryOperator.identity());
        Unit producer = this.createBase(game, game.getPlayer(0));

        Assertions.assertThrows(IllegalArgumentException.class, () -> new StandardProductionSystem.Builder(0));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new StandardProductionSystem.Builder(StandardProductionSystem.MAXIMUM_QUEUE_CAPACITY + 1));
        Assertions.assertEquals(SMALL_QUEUE_CAPACITY, game.getSystem(ProductionSystem.KEY).getQueueCapacity(producer));
    }

    @Test
    void the_production_events_tell_the_added_entry_and_the_produced_unit() {
        List<String> events = new ArrayList<>();
        List<Unit> producedUnits = new ArrayList<>();
        Game game = this.createGame((context, bus) -> {
            bus.addListener(QueueEntryAddedEvent.TYPE, event -> events.add("added " + event.getSlot()));
            bus.addListener(UnitProducedEvent.TYPE, event -> {
                events.add("produced");
                producedUnits.add(event.getProducer());
                producedUnits.add(event.getUnit());
            });
        });
        Player player = game.getPlayer(0);
        ProductionSystem production = game.getSystem(ProductionSystem.KEY);
        Unit producer = this.createBase(game, player);

        game.getSystem(EconomySystem.KEY).setAmount(player, this.ore, 2 * SOLDIER_COST);
        enqueue(game, producer, this.soldier);
        enqueue(game, producer, this.soldier);
        this.runTicks(game, SOLDIER_TIME);

        Assertions.assertEquals(List.of("added 0", "added 1", "produced"), events);
        Assertions.assertEquals(List.of(producer, this.findUnit(game, this.soldier)), producedUnits);
    }

    @Test
    void the_advancing_event_and_the_remaining_time_set_the_progress_of_a_queue() {
        AtomicBoolean holding = new AtomicBoolean(true);
        Game game = this.createGame((context, events) -> events.addListener(ProductionAdvancingEvent.TYPE,
                                                                            event -> event.setCancelled(holding.get())));
        Player player = game.getPlayer(0);
        ProductionSystem production = game.getSystem(ProductionSystem.KEY);
        Unit producer = this.createBase(game, player);

        game.getSystem(EconomySystem.KEY).setAmount(player, this.ore, SOLDIER_COST);
        enqueue(game, producer, this.soldier);
        this.runTicks(game, SOLDIER_TIME);

        Assertions.assertFalse(production.isQueueStarted(producer), "a held queue does not start");

        holding.set(false);
        this.runTicks(game, 1);

        Assertions.assertTrue(production.isQueueStarted(producer));
        Assertions.assertThrows(IllegalArgumentException.class, () -> production.setQueueRemainingTime(producer, -1));

        production.setQueueRemainingTime(producer, 1);

        Assertions.assertEquals(1, production.getQueueRemainingTime(producer));

        this.runTicks(game, 1);

        Assertions.assertEquals(0, production.getQueueLength(producer));
        Assertions.assertEquals(1, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, player, this.soldier));
    }

    @Test
    void a_producer_off_the_map_holds_its_queue() {
        Game game = this.createGame();
        Player player = game.getPlayer(0);
        ProductionSystem production = game.getSystem(ProductionSystem.KEY);
        Unit producer = this.createBase(game, player);

        game.getSystem(EconomySystem.KEY).setAmount(player, this.ore, SOLDIER_COST);
        enqueue(game, producer, this.soldier);
        game.getUnitLifecycle().enterContainer(producer, null);
        this.runTicks(game, 2 * SOLDIER_TIME);

        Assertions.assertFalse(production.isQueueStarted(producer));
        Assertions.assertEquals(1, production.getQueueLength(producer));
        Assertions.assertEquals(0, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, player, this.soldier));
    }

    @Test
    void a_produced_unit_comes_out_around_its_producer() {
        Game game = this.createGame(SkirmishScenario.QUEUE_CAPACITY, UnaryOperator.identity(), (context, events) -> {
        }, definition -> definition.useSystem(CollisionSystem.KEY, context -> new StandardCollisionSystem(COLLISION_SEARCH_DISTANCE)));
        Player player = game.getPlayer(0);
        ProductionSystem production = game.getSystem(ProductionSystem.KEY);

        this.createBase(game, player);

        Unit producer = SkirmishScenario.spawnUnit(game, player, this.gate, 200, 200);

        Assertions.assertNotNull(producer);

        game.getSystem(EconomySystem.KEY).setAmount(player, this.ore, SOLDIER_COST);

        Assertions.assertSame(ActionVerdict.ALLOWED, enqueue(game, producer, this.soldier));

        this.runTicks(game, SOLDIER_TIME);

        Unit trained = this.findUnit(game, this.soldier);
        int distanceX = Math.abs(trained.getPositionX() - producer.getPositionX());
        int distanceY = Math.abs(trained.getPositionY() - producer.getPositionY());

        Assertions.assertTrue(Math.max(distanceX, distanceY) > GATE_EXTENT, "the unit stands outside the producer's outline");
        Assertions.assertTrue(Math.max(distanceX, distanceY) <= GATE_EXTENT + COLLISION_SEARCH_DISTANCE);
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
        enqueue(game, producer, this.soldier);
        enqueue(game, producer, this.knight);
        enqueue(game, producer, this.soldier);
        this.runTicks(game, 1);

        Assertions.assertTrue(production.isQueueStarted(producer));
        Assertions.assertEquals(SOLDIER_SUPPLY, game.getSystem(EconomySystem.KEY).getCapacityUsed(player, this.supply, this.humans));
        Assertions.assertTrue(cancel(game, producer, 1));
        Assertions.assertEquals(SOLDIER_COST * HALF_REFUND_PERCENT / PERCENT, game.getSystem(EconomySystem.KEY).getAmount(player, this.ore));
        Assertions.assertEquals(SOLDIER_SUPPLY, game.getSystem(EconomySystem.KEY).getCapacityUsed(player, this.supply, this.humans),
                                "a waiting entry holds no supply");
        Assertions.assertEquals(List.of(this.soldier, this.soldier),
                                production.getQueueEntries(producer).stream().map(QueueEntry::getType).toList());
        Assertions.assertTrue(production.isQueueStarted(producer), "the started front entry goes on");

        Assertions.assertTrue(cancel(game, producer, 0));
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
            Assertions.assertTrue(enqueue(game, producer, this.soldier).isAllowed());
        }

        Assertions.assertSame(this.supply, enqueue(game, producer, this.soldier).findCapacityKind(), "no supply left");
        Assertions.assertFalse(production.isWaitingForCapacity(producer), "an entry that holds its supply does not wait for it");
        Assertions.assertEquals(SOLDIER_COST, game.getSystem(EconomySystem.KEY).getAmount(player, this.ore));
        Assertions.assertEquals(HALL_SUPPLY, game.getSystem(EconomySystem.KEY).getCapacityUsed(player, this.supply, this.humans));

        Assertions.assertTrue(cancel(game, producer, fitting - 1));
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
        enqueue(game, producer, this.soldier);
        enqueue(game, producer, this.soldier);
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
        List<Unit> waitingProducers = new ArrayList<>();
        List<CapacityKind> waitedCapacities = new ArrayList<>();
        Game game = this.createGame((context, bus) -> bus.addListener(ProductionWaitStartedEvent.TYPE, event -> {
            waitingProducers.add(event.getProducer());
            waitedCapacities.add(event.getVerdict().findCapacityKind());
        }));
        Player player = game.getPlayer(0);
        ProductionSystem production = game.getSystem(ProductionSystem.KEY);
        Unit producer = SkirmishScenario.spawnUnit(game, player, this.barracks, 100, 100);

        Assertions.assertNotNull(producer);

        game.getSystem(EconomySystem.KEY).setAmount(player, this.ore, 10 * SOLDIER_COST);
        game.getContent().getPlayerTable(UnitType.KIND).set(PlayerProperties.UNIT_AVAILABLE, player, this.knight, true);

        Assertions.assertEquals(ActionVerdict.Reason.MISSING_REQUIREMENT, enqueue(game, producer, this.knight).getReason());
        Assertions.assertSame(this.supply, production.checkWaiting(producer, this.soldier).findCapacityKind(), "the entry would wait for supply");
        Assertions.assertSame(ActionVerdict.ALLOWED, enqueue(game, producer, this.soldier));

        this.runTicks(game, 1);

        Assertions.assertEquals(List.of(producer), waitingProducers, "the wait starts in the first tick");
        Assertions.assertEquals(List.of(this.supply), waitedCapacities);

        this.runTicks(game, 2 * SOLDIER_TIME);

        Assertions.assertEquals(List.of(producer), waitingProducers, "a wait starts once");
        Assertions.assertEquals(0, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, player, this.soldier));
        Assertions.assertEquals(0, production.getQueueRemainingTime(producer));
        Assertions.assertTrue(production.isWaitingForCapacity(producer), "the front entry waits for supply");

        SkirmishScenario.spawnUnit(game, player, this.hall, 200, 100);
        SkirmishScenario.spawnUnit(game, player, this.academy, 300, 100);

        Assertions.assertFalse(production.isWaitingForCapacity(producer), "the supply is there");
        Assertions.assertSame(ActionVerdict.ALLOWED, enqueue(game, producer, this.knight));

        this.runTicks(game, 2 * SOLDIER_TIME);

        Assertions.assertEquals(1, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, player, this.soldier));
        Assertions.assertEquals(1, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, player, this.knight));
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
        enqueue(game, producer, this.soldier);
        this.runTicks(game, SOLDIER_TIME);

        Unit trained = this.findUnit(game, this.soldier);

        Assertions.assertSame(this.move, orders.findOrderType(trained));

        this.runTicks(game, FRAME_LIMIT);

        Assertions.assertSame(this.guard, orders.findOrderType(trained));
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
        enqueue(game, producer, this.soldier);

        for (int tick = 0; tick < FRAME_LIMIT && game.getPool(Unit.KIND).isAllocated(victim.getIndex()); tick++) {
            simulation.tick();
        }

        Unit trained = this.findUnit(game, this.soldier);

        Assertions.assertFalse(game.getPool(Unit.KIND).isAllocated(victim.getIndex()));
        Assertions.assertEquals(0, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, enemy, this.peasant));
        Assertions.assertTrue(trained.getPositionX() > producer.getPositionX());

        simulation.tick();

        Assertions.assertSame(this.guard, orders.findOrderType(trained));
    }

    private static @NotNull ActionVerdict enqueue(@NotNull Game game, @NotNull Unit producer, @NotNull UnitType type) {
        Player owner = producer.findOwner();

        Assertions.assertNotNull(owner);

        return game.getSystem(ProductionSystem.KEY).enqueue(game.getPlayerActions().getRequest(owner), producer, type, OrderTarget.NONE);
    }

    private static boolean cancel(@NotNull Game game, @NotNull Unit producer, int slot) {
        ProductionSystem production = game.getSystem(ProductionSystem.KEY);
        List<QueueEntry> entries = production.getQueueEntries(producer);
        Player owner = producer.findOwner();

        Assertions.assertNotNull(owner);

        return slot < entries.size() && production.cancelTraining(game.getPlayerActions().getRequest(owner), entries.get(slot)).isAllowed();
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

        for (Unit unit = units.findFirstUsed(); unit != null; unit = units.findNextUsed(unit)) {
            if (unit.findType() == type) {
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

    private @NotNull Game createGame(@NotNull EventListenerFactory listeners) {
        return this.createGame(SkirmishScenario.QUEUE_CAPACITY, UnaryOperator.identity(), listeners);
    }

    private @NotNull Game createGame(int queueCapacity, @NotNull UnaryOperator<StandardProductionSystem.@NotNull Builder> settings) {
        return this.createGame(queueCapacity, settings, (context, events) -> {
        });
    }

    private @NotNull Game createGame(int queueCapacity, @NotNull UnaryOperator<StandardProductionSystem.@NotNull Builder> settings,
                                     @NotNull EventListenerFactory listeners) {
        return this.createGame(queueCapacity, settings, listeners, UnaryOperator.identity());
    }

    private @NotNull Game createGame(int queueCapacity, @NotNull UnaryOperator<StandardProductionSystem.@NotNull Builder> settings,
                                     @NotNull EventListenerFactory listeners, @NotNull UnaryOperator<GameDefinition.@NotNull Builder> systems) {
        DeclarativeRequirements requirements = new DeclarativeRequirements.Builder()
                .requireBuild(this.knight, Requirement.allOf(new CompletedUnitCondition(this.academy)))
                .build();
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                .setPoolCapacity(StandardOrderSystem.QUEUED_ORDERS, ORDER_LIMIT)
                .useSystem(SpatialIndex.KEY, context -> new StandardSpatialIndex())
                .useSystem(MovementSystem.KEY, context -> new StandardMovementSystem(SkirmishScenario.MOTION_MODEL))
                .useSystem(EconomySystem.KEY, context -> new StandardEconomySystem())
                .useSystem(RequirementSystem.KEY, context -> new StandardRequirementSystem(requirements))
                .useSystem(CombatSystem.KEY, context -> new StandardCombatSystem())
                .useSystem(RallyPoints.KEY, context -> new StandardRallyPoints(this.move))
                .useSystem(ProductionSystem.KEY, context -> settings.apply(new StandardProductionSystem.Builder(queueCapacity)).build())
                .useSystem(OrderSystem.KEY, context -> new StandardOrderSystem(this::registerBehaviors))
                .addEventListeners((context, events) -> {
                    events.addListener(QueueEntryClearedEvent.TYPE,
                                       event -> this.slotEvents.add("cleared " + event.getSlot() + " " + event.getCause()));
                    events.addListener(QueueEntryMovedEvent.TYPE, this::recordSlotMoved);
                })
                .addEventListeners(listeners)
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
        builder.getContent().register(this.barracks, this.createBuilding().set(UnitProperties.TRAINS, List.of(this.soldier, this.knight)).build());
        builder.getContent().register(this.academy, this.createBuilding().build());
        builder.getContent().register(this.gate, this.createBuilding().set(UnitProperties.COLLISION, CollisionShape.box(GATE_EXTENT)).build());
        builder.getContent().register(this.soldier, this.createFighter().build());
        builder.getContent().register(this.knight, this.createFighter().build());
        builder.getContent().register(this.peasant, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.FACTION, this.humans)
                                                                                               .set(UnitProperties.MOTION_PROFILE, this.walker)
                                                                                               .set(UnitProperties.HIT_POINTS, 10)
                                                                                               .build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, Team.NONE, 1, null))
                .build();
        Game game = Game.create(systems.apply(builder).build(), setup);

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

    private void recordSlotMoved(@NotNull QueueEntryMovedEvent event) {
        this.slotEvents.add("moved " + event.getSourceSlot() + " to " + event.getSlot());
    }

    private static void updateOrders(@NotNull Game game) {
        EntityPool<Unit> units = game.getPool(Unit.KIND);

        for (Unit unit = units.findFirstUsed(); unit != null; unit = units.findNextUsed(unit)) {
            game.getSystem(OrderSystem.KEY).update(unit);
        }
    }
}
