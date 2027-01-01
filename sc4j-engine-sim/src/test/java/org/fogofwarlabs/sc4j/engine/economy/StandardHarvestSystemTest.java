package org.fogofwarlabs.sc4j.engine.economy;

import org.fogofwarlabs.sc4j.engine.collision.UnitBlockingEvent;
import org.fogofwarlabs.sc4j.engine.content.definition.*;
import org.fogofwarlabs.sc4j.engine.content.economy.TypeAmounts;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.content.value.CollisionShape;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventChannel;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitRemovedEvent;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.movement.StandardMovementSystem;
import org.fogofwarlabs.sc4j.engine.order.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.production.StandardProductionSystem;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.spatial.UnitFilter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the gathering trips, rates, drop-offs, searches, events and blocking answers of the {@link StandardHarvestSystem} with the gather and
 * return behaviors.
 */
final class StandardHarvestSystemTest {
    private static final int UNIT_LIMIT = 8;
    private static final int ORDER_LIMIT = 8;
    private static final int GATHER_AMOUNT = 8;
    private static final int GATHER_TIME = 10;
    private static final int WOOD_GATHER_AMOUNT = 5;
    private static final int WOOD_GATHER_TIME = 3;
    private static final int LUMBERJACK_WOOD_AMOUNT = 12;
    private static final int WOOD_PILE = 100;
    private static final int MINE_GOLD = 100;
    private static final int REACH = 4;
    private static final int SEARCH_RANGE = 400;
    private static final int FRAME_LIMIT = 3000;

    private static void updateOrders(@NotNull Game game) {
        Unit unit = game.getPool(Unit.KIND).findFirstUsed();

        while (unit != null) {
            Unit next = game.getPool(Unit.KIND).findNextUsed(unit);

            game.getSystem(OrderSystem.KEY).update(unit);

            unit = next;
        }
    }

    private final @NotNull ResourceKind gold;
    private final @NotNull ResourceKind wood;
    private final @NotNull MotionProfile walker;
    private final @NotNull OrderType idle;
    private final @NotNull OrderType gather;
    private final @NotNull OrderType returnResources;
    private final @NotNull UnitType hall;
    private final @NotNull UnitType mill;
    private final @NotNull UnitType mine;
    private final @NotNull UnitType peasant;
    private final @NotNull UnitType lumberjack;

    StandardHarvestSystemTest() {
        this.gold            = new ResourceKind(ContentId.of("test", "gold"));
        this.wood            = new ResourceKind(ContentId.of("test", "wood"));
        this.walker          = new MotionProfile(ContentId.of("test", "walker"));
        this.idle            = new OrderType(ContentId.of("test", "idle"));
        this.gather          = new OrderType(ContentId.of("test", "gather"));
        this.returnResources = new OrderType(ContentId.of("test", "return"));
        this.hall            = new UnitType(ContentId.of("test", "hall"));
        this.mill            = new UnitType(ContentId.of("test", "mill"));
        this.mine            = new UnitType(ContentId.of("test", "mine"));
        this.peasant         = new UnitType(ContentId.of("test", "peasant"));
        this.lumberjack      = new UnitType(ContentId.of("test", "lumberjack"));
    }

    @Test
    void workers_carry_trips_until_the_containers_are_empty() {
        Game game = this.createGame();
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        Simulation simulation = new Simulation(game);
        Player player = game.getPlayer(0);
        StandardHarvestSystem harvest = (StandardHarvestSystem) game.getSystem(HarvestSystem.KEY);
        Unit hallUnit = this.createUnit(game, 0, this.hall, 100, 100);
        Unit first = this.createUnit(game, 1, this.mine, 220, 100);
        Unit second = this.createUnit(game, 1, this.mine, 100, 220);
        Unit worker = this.createUnit(game, 0, this.peasant, 140, 100);

        harvest.setResources(first, this.gold, 20);
        harvest.setResources(second, this.gold, GATHER_AMOUNT);

        Assertions.assertSame(this.gold, harvest.findResourceKind(first));
        Assertions.assertSame(first, harvest.findResourceContainer(this.gold, 200, 100, SEARCH_RANGE, UnitFilter.ANY));
        Assertions.assertSame(hallUnit, harvest.findDropOff(worker));

        orders.assignOrder(worker, this.gather, OrderTarget.of(first.getPositionX(), first.getPositionY(), first));

        int carriedMaximum = 0;

        for (int tick = 0; tick < FRAME_LIMIT && orders.findOrderType(worker) != this.idle; tick++) {
            simulation.tick();

            carriedMaximum = Math.max(carriedMaximum, harvest.getCarriedAmount(worker));
        }

        Assertions.assertEquals(GATHER_AMOUNT, carriedMaximum);
        Assertions.assertEquals(20 + GATHER_AMOUNT, game.getSystem(EconomySystem.KEY).getAmount(player, this.gold));
        Assertions.assertFalse(game.getPool(Unit.KIND).isAllocated(first.getIndex()));
        Assertions.assertFalse(game.getPool(Unit.KIND).isAllocated(second.getIndex()));
        Assertions.assertSame(this.idle, orders.findOrderType(worker));
        Assertions.assertEquals(0, harvest.getCarriedAmount(worker));
        Assertions.assertNull(harvest.findResourceContainer(null, 100, 100, SEARCH_RANGE, UnitFilter.ANY));
        Assertions.assertEquals(0, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, game.getPlayer(1), this.mine));
    }

    @Test
    void harvesting_workers_pass_each_other_without_a_listener_of_the_game() {
        Game game = this.createGame();
        StandardHarvestSystem harvest = (StandardHarvestSystem) game.getSystem(HarvestSystem.KEY);
        EventChannel<UnitBlockingEvent> blocking = game.getEvents().getChannel(UnitBlockingEvent.TYPE);
        Unit mineUnit = this.createUnit(game, 1, this.mine, 220, 100);
        Unit gathering = this.createUnit(game, 0, this.peasant, 140, 100);
        Unit carrying = this.createUnit(game, 0, this.peasant, 160, 100);
        Unit resting = this.createUnit(game, 0, this.peasant, 180, 100);

        harvest.setResources(mineUnit, this.gold, MINE_GOLD);
        harvest.setGatherTarget(gathering, mineUnit);
        harvest.setCarried(carrying, this.gold, GATHER_AMOUNT);

        Assertions.assertFalse(UnitBlockingEvent.askListeners(blocking, gathering, carrying, true));
        Assertions.assertTrue(UnitBlockingEvent.askListeners(blocking, gathering, resting, true), "a worker that does not harvest blocks");
    }

    @Test
    void trips_take_the_rate_of_the_resource_kind_or_of_the_worker_and_go_to_a_drop_off_that_accepts_the_kind() {
        Game game = this.createGame();
        StandardHarvestSystem harvest = (StandardHarvestSystem) game.getSystem(HarvestSystem.KEY);
        Unit hallUnit = this.createUnit(game, 0, this.hall, 100, 100);
        Unit millUnit = this.createUnit(game, 0, this.mill, 300, 100);
        Unit pile = this.createUnit(game, 1, this.mine, 260, 100);
        Unit mineUnit = this.createUnit(game, 1, this.mine, 260, 160);
        Unit peasantUnit = this.createUnit(game, 0, this.peasant, 240, 100);
        Unit lumberjackUnit = this.createUnit(game, 0, this.lumberjack, 240, 120);

        harvest.setResources(pile, this.wood, WOOD_PILE);
        harvest.setResources(mineUnit, this.gold, MINE_GOLD);

        Assertions.assertEquals(WOOD_GATHER_TIME, this.countTripTicks(harvest, peasantUnit, pile));
        Assertions.assertEquals(WOOD_GATHER_AMOUNT, harvest.getCarriedAmount(peasantUnit));
        Assertions.assertEquals(WOOD_GATHER_TIME, this.countTripTicks(harvest, lumberjackUnit, pile));
        Assertions.assertEquals(LUMBERJACK_WOOD_AMOUNT, harvest.getCarriedAmount(lumberjackUnit));
        Assertions.assertEquals(WOOD_PILE - WOOD_GATHER_AMOUNT - LUMBERJACK_WOOD_AMOUNT, harvest.getResourceAmount(pile));
        Assertions.assertSame(millUnit, harvest.findDropOff(lumberjackUnit));
        Assertions.assertEquals(LUMBERJACK_WOOD_AMOUNT, harvest.deliver(lumberjackUnit, millUnit));
        Assertions.assertEquals(GATHER_TIME, this.countTripTicks(harvest, lumberjackUnit, mineUnit));
        Assertions.assertEquals(GATHER_AMOUNT, harvest.getCarriedAmount(lumberjackUnit));
        Assertions.assertSame(hallUnit, harvest.findDropOff(lumberjackUnit));
    }

    @Test
    void searches_skip_units_off_the_map_and_take_only_what_the_filter_accepts() {
        Game game = this.createGame(null);
        StandardHarvestSystem harvest = (StandardHarvestSystem) game.getSystem(HarvestSystem.KEY);
        Unit hallUnit = this.createUnit(game, 0, this.hall, 100, 100);
        Unit millUnit = this.createUnit(game, 0, this.mill, 300, 100);
        Unit near = this.createUnit(game, 1, this.mine, 220, 100);
        Unit far = this.createUnit(game, 1, this.mine, 100, 260);
        Unit worker = this.createUnit(game, 0, this.peasant, 140, 100);

        harvest.setResources(near, this.gold, MINE_GOLD);
        harvest.setResources(far, this.gold, MINE_GOLD);
        harvest.setCarried(worker, this.wood, WOOD_GATHER_AMOUNT);

        Assertions.assertSame(near, harvest.findResourceContainer(null, 200, 100, SEARCH_RANGE, UnitFilter.ANY));
        Assertions.assertSame(far, harvest.findResourceContainer(null, 200, 100, SEARCH_RANGE, unit -> unit != near));
        Assertions.assertSame(hallUnit, harvest.findDropOff(worker));

        game.getUnitLifecycle().enterContainer(near, null);
        game.getUnitLifecycle().enterContainer(hallUnit, null);

        Assertions.assertSame(far, harvest.findResourceContainer(null, 200, 100, SEARCH_RANGE, UnitFilter.ANY), "a container off the map is skipped");
        Assertions.assertSame(millUnit, harvest.findDropOff(worker), "a drop-off off the map is skipped");
        Assertions.assertFalse(harvest.isInReach(worker, near));

        harvest.setGatherTarget(worker, near);

        Assertions.assertNull(harvest.findGatherTarget(worker), "a container off the map is no gather target");

        game.getUnitLifecycle().exitContainer(near, 220, 100);

        Assertions.assertSame(near, harvest.findGatherTarget(worker));
        Assertions.assertSame(near, harvest.findResourceContainer(null, 200, 100, SEARCH_RANGE, UnitFilter.ANY));

        harvest.setCarried(worker, null, GATHER_AMOUNT);

        Assertions.assertNull(harvest.findCarriedKind(worker));
        Assertions.assertEquals(0, harvest.getCarriedAmount(worker));
    }

    @Test
    void a_trip_publishes_what_the_worker_gathered_and_delivered() {
        List<String> heard = new ArrayList<>();
        Game game = this.createGame(heard);
        StandardHarvestSystem harvest = (StandardHarvestSystem) game.getSystem(HarvestSystem.KEY);
        Unit hallUnit = this.createUnit(game, 0, this.hall, 100, 100);
        Unit mineUnit = this.createUnit(game, 1, this.mine, 140, 100);
        Unit worker = this.createUnit(game, 0, this.peasant, 120, 100);

        harvest.setResources(mineUnit, this.gold, GATHER_AMOUNT);

        Assertions.assertEquals(GATHER_TIME, this.countTripTicks(harvest, worker, mineUnit));

        String gathered = "gathered " + GATHER_AMOUNT + " " + mineUnit.getIndex() + " in game";

        Assertions.assertEquals(List.of(gathered, "removed " + mineUnit.getIndex()), heard, "the emptied container leaves the game after the event");

        heard.clear();

        Assertions.assertEquals(GATHER_AMOUNT, harvest.deliver(worker, hallUnit));
        Assertions.assertEquals(List.of("amount 0 -> " + GATHER_AMOUNT, "delivered " + GATHER_AMOUNT + " " + hallUnit.getIndex()), heard);
        Assertions.assertEquals(0, harvest.deliver(worker, hallUnit), "a worker that carries nothing delivers nothing");
        Assertions.assertEquals(2, heard.size());
    }

    private @NotNull Unit createUnit(@NotNull Game game, int player, @NotNull UnitType type, int x, int y) {
        Unit unit = SkirmishScenario.spawnUnit(game, game.getPlayer(player), type, x, y);

        Assertions.assertNotNull(unit);

        return unit;
    }

    private int countTripTicks(@NotNull StandardHarvestSystem harvest, @NotNull Unit worker, @NotNull Unit container) {
        int ticks = 1;

        while (!harvest.gather(worker, container)) {
            ticks++;

            Assertions.assertTrue(ticks <= FRAME_LIMIT);
        }

        return ticks;
    }

    private @NotNull Game createGame() {
        return this.createGame(null);
    }

    /**
     * Creates a game whose listeners add a line per heard economy, harvest or removal event to a list, if a list is given.
     */
    private @NotNull Game createGame(@Nullable List<String> heard) {
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                .setPoolCapacity(StandardOrderSystem.QUEUED_ORDERS, ORDER_LIMIT)
                .useSystem(MovementSystem.KEY, context -> new StandardMovementSystem(SkirmishScenario.MOTION_MODEL))
                .useSystem(EconomySystem.KEY, context -> new StandardEconomySystem())
                .useSystem(ProductionSystem.KEY, context -> new StandardProductionSystem.Builder(SkirmishScenario.QUEUE_CAPACITY).build())
                .useSystem(HarvestSystem.KEY, context -> new StandardHarvestSystem(REACH))
                .useSystem(OrderSystem.KEY, context -> new StandardOrderSystem(this::registerBehaviors))
                .addTickPhase(StandardHarvestSystemTest::updateOrders)
                .addTickPhase(MovementSystem.KEY);

        if (heard != null) {
            builder.addEventListeners((context, events) -> {
                events.addListener(ResourcesGatheredEvent.TYPE, event -> heard.add(
                        "gathered " + event.getAmount() + " " + event.getContainer().getIndex() + (event.getContainer().isInGame() ? " in game" : "")
                ));
                events.addListener(ResourcesDeliveredEvent.TYPE,
                                   event -> heard.add("delivered " + event.getAmount() + " " + event.getDropOff().getIndex()));
                events.addListener(ResourceAmountChangedEvent.TYPE,
                                   event -> heard.add("amount " + event.getPreviousAmount() + " -> " + event.getAmount()));
                events.addListener(UnitRemovedEvent.TYPE, event -> heard.add("removed " + event.getUnit().getIndex()));
            });
        }

        TypeDefinition<ResourceKind> goldDefinition = new TypeDefinition.Builder<>(ResourceKind.KIND)
                .set(ResourceKindProperties.GATHER_AMOUNT, GATHER_AMOUNT)
                .set(ResourceKindProperties.GATHER_TIME, GATHER_TIME)
                .build();
        TypeDefinition<ResourceKind> woodDefinition = new TypeDefinition.Builder<>(ResourceKind.KIND)
                .set(ResourceKindProperties.GATHER_AMOUNT, WOOD_GATHER_AMOUNT)
                .set(ResourceKindProperties.GATHER_TIME, WOOD_GATHER_TIME)
                .build();

        builder.getContent().register(this.gold, goldDefinition);
        builder.getContent().register(this.wood, woodDefinition);
        builder.getContent().register(this.idle);
        builder.getContent().register(this.gather);
        builder.getContent().register(this.returnResources);
        builder.getContent().register(this.walker, new TypeDefinition.Builder<>(MotionProfile.KIND).set(MotionProperties.TOP_SPEED, 512)
                                                                                                   .set(MotionProperties.ACCELERATION, 64)
                                                                                                   .set(MotionProperties.STOPPING_DISTANCE, 2048)
                                                                                                   .set(MotionProperties.TURN_RATE, 40)
                                                                                                   .build());
        builder.getContent().register(this.hall, this.createBox(16).add(UnitProperties.TAGS, UnitTag.STRUCTURE)
                                                     .add(UnitProperties.TAGS, UnitTag.RESOURCE_DEPOT)
                                                     .set(UnitProperties.HIT_POINTS, 100)
                                                     .build());
        builder.getContent().register(this.mill, this.createBox(16).add(UnitProperties.TAGS, UnitTag.STRUCTURE)
                                                     .add(UnitProperties.TAGS, UnitTag.RESOURCE_DEPOT)
                                                     .add(UnitProperties.ACCEPTED_RESOURCES, this.wood)
                                                     .set(UnitProperties.HIT_POINTS, 100)
                                                     .build());
        builder.getContent().register(this.mine, this.createBox(12).add(UnitProperties.TAGS, UnitTag.RESOURCE_CONTAINER).build());
        builder.getContent().register(this.peasant, this.createBox(4).add(UnitProperties.TAGS, UnitTag.WORKER)
                                                        .set(UnitProperties.MOTION_PROFILE, this.walker)
                                                        .set(UnitProperties.HIT_POINTS, 10)
                                                        .set(UnitProperties.IDLE_ORDER, this.idle)
                                                        .build());
        builder.getContent().register(this.lumberjack, this.createBox(4).add(UnitProperties.TAGS, UnitTag.WORKER)
                                                           .set(UnitProperties.MOTION_PROFILE, this.walker)
                                                           .set(UnitProperties.HIT_POINTS, 10)
                                                           .set(UnitProperties.GATHER_AMOUNTS, TypeAmounts.of(this.wood, LUMBERJACK_WOOD_AMOUNT))
                                                           .set(UnitProperties.IDLE_ORDER, this.idle)
                                                           .build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .addPlayer(new PlayerSlot(1, ControllerKind.NEUTRAL, Team.NONE, 1, null))
                .build();

        return Game.create(builder.build(), setup);
    }

    private @NotNull TypeDefinition.Builder<UnitType> createBox(int extent) {
        return new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.COLLISION, CollisionShape.box(extent));
    }

    private void registerBehaviors(@NotNull Game game, @NotNull OrderRegistry<OrderBehavior<OrderContext>> behaviors) {
        StandardHarvestSystem harvest = (StandardHarvestSystem) game.getSystem(HarvestSystem.KEY);

        behaviors.register(this.gather, new GatherBehavior(harvest, this.returnResources, SEARCH_RANGE));
        behaviors.register(this.returnResources, new ReturnResourcesBehavior(harvest, this.gather));
    }
}
