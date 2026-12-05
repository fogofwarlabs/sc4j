package org.fogofwarlabs.sc4j.engine.economy;

import org.fogofwarlabs.sc4j.engine.content.definition.*;
import org.fogofwarlabs.sc4j.engine.content.economy.TypeAmounts;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.content.value.CollisionShape;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.movement.StandardMovementSystem;
import org.fogofwarlabs.sc4j.engine.order.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.production.StandardProductionSystem;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the engine default harvest system with the gather and return behaviors in an engine-only game: a worker carries trips from a container
 * to the drop-off until the container is empty and leaves the game, then takes the next container near it, and idles when none is left; a trip
 * takes the gather time and amount of the resource kind unless the worker type names its own amount, and a drop-off may accept only some kinds.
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
        Unit unit = game.getPool(Unit.KIND).getFirstUsed();

        while (unit != null) {
            Unit next = game.getPool(Unit.KIND).getNextUsed(unit);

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

        Assertions.assertSame(harvest, harvest.findTrips(), "the standard system carries out the trips");

        harvest.setResources(first, this.gold, 20);
        harvest.setResources(second, this.gold, GATHER_AMOUNT);

        Assertions.assertSame(this.gold, harvest.getResourceKind(first));
        Assertions.assertSame(first, harvest.findResourceContainer(this.gold, 200, 100, SEARCH_RANGE));
        Assertions.assertSame(hallUnit, harvest.findDropOff(worker));

        orders.assignOrder(worker, this.gather, OrderTarget.of(first.getPositionX(), first.getPositionY(), first));

        int carriedMaximum = 0;

        for (int tick = 0; tick < FRAME_LIMIT && orders.getOrderType(worker) != this.idle; tick++) {
            simulation.tick();

            carriedMaximum = Math.max(carriedMaximum, harvest.getCarriedAmount(worker));
        }

        Assertions.assertEquals(GATHER_AMOUNT, carriedMaximum);
        Assertions.assertEquals(20 + GATHER_AMOUNT, game.getSystem(EconomySystem.KEY).getAmount(player, this.gold));
        Assertions.assertFalse(game.getPool(Unit.KIND).isAllocated(first.getIndex()));
        Assertions.assertFalse(game.getPool(Unit.KIND).isAllocated(second.getIndex()));
        Assertions.assertSame(this.idle, orders.getOrderType(worker));
        Assertions.assertEquals(0, harvest.getCarriedAmount(worker));
        Assertions.assertNull(harvest.findResourceContainer(null, 100, 100, SEARCH_RANGE));
        Assertions.assertEquals(0, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, game.getPlayer(1), this.mine));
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
        Assertions.assertEquals(LUMBERJACK_WOOD_AMOUNT, harvest.deliver(lumberjackUnit));
        Assertions.assertEquals(GATHER_TIME, this.countTripTicks(harvest, lumberjackUnit, mineUnit));
        Assertions.assertEquals(GATHER_AMOUNT, harvest.getCarriedAmount(lumberjackUnit));
        Assertions.assertSame(hallUnit, harvest.findDropOff(lumberjackUnit));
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

        builder.getContent().register(this.gold, new TypeDefinition.Builder<>(ResourceKind.KIND).set(ResourceKindProperties.GATHER_AMOUNT, GATHER_AMOUNT)
                                                                                                .set(ResourceKindProperties.GATHER_TIME, GATHER_TIME)
                                                                                                .build());
        builder.getContent().register(this.wood, new TypeDefinition.Builder<>(ResourceKind.KIND).set(ResourceKindProperties.GATHER_AMOUNT, WOOD_GATHER_AMOUNT)
                                                                                                .set(ResourceKindProperties.GATHER_TIME, WOOD_GATHER_TIME)
                                                                                                .build());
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

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, null))
                .addPlayer(new PlayerSlot(1, ControllerKind.NEUTRAL, 1, 1, null))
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
