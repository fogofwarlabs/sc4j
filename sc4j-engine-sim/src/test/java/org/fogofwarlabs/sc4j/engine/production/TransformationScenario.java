package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.combat.StandardCombatSystem;
import org.fogofwarlabs.sc4j.engine.content.definition.MotionProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.content.value.CollisionShape;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.economy.StandardEconomySystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventListenerFactory;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.movement.StandardMovementSystem;
import org.fogofwarlabs.sc4j.engine.order.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.spatial.SpatialIndex;
import org.fogofwarlabs.sc4j.engine.spatial.StandardSpatialIndex;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;

import java.util.List;
import java.util.function.Supplier;

/**
 * Creates the games of the transformation tests: two players, a tank that turns into a siege tank or a bunker for ore, a siege tank that turns
 * back, a wall that blocks sites, a follow order, and the engine default order, movement and transformation systems.
 */
final class TransformationScenario {
    /**
     * The ore the siege transformation costs.
     */
    static final int SIEGE_COST = 50;
    /**
     * The ticks the siege transformation takes.
     */
    static final int SIEGE_TIME = 10;
    /**
     * The ore the bunker transformation costs.
     */
    static final int BUNKER_COST = 100;
    /**
     * The ticks the bunker transformation takes.
     */
    static final int BUNKER_TIME = 20;
    /**
     * The ticks the transformation from siege back to tank takes.
     */
    static final int UNSIEGE_TIME = 5;

    private static final int UNIT_LIMIT = 8;
    private static final int ORDER_LIMIT = 8;
    private static final int FOLLOW_RANGE = 32;
    private static final int UNIT_EXTENT = 8;
    private static final int STRUCTURE_EXTENT = 16;
    private static final int HIT_POINTS = 100;
    private static final int TOP_SPEED = 512;
    private static final int ACCELERATION = 64;
    private static final int TURN_RATE = 40;

    private final @NotNull ResourceKind ore;
    private final @NotNull MotionProfile walker;
    private final @NotNull OrderType follow;

    private final @NotNull UnitType tank;
    private final @NotNull UnitType siegeTank;
    private final @NotNull UnitType bunker;
    private final @NotNull UnitType wall;

    /**
     * Creates a {@link TransformationScenario} instance.
     */
    TransformationScenario() {
        this.ore    = new ResourceKind(ContentId.of("test", "ore"));
        this.walker = new MotionProfile(ContentId.of("test", "walker"));
        this.follow = new OrderType(ContentId.of("test", "follow"));

        this.tank      = new UnitType(ContentId.of("test", "tank"));
        this.siegeTank = new UnitType(ContentId.of("test", "siege-tank"));
        this.bunker    = new UnitType(ContentId.of("test", "bunker"));
        this.wall      = new UnitType(ContentId.of("test", "wall"));
    }

    /**
     * @return the resource kind of the costs
     */
    @NotNull ResourceKind getOre() {
        return this.ore;
    }

    /**
     * @return the order type that follows its target unit
     */
    @NotNull OrderType getFollow() {
        return this.follow;
    }

    /**
     * @return the mobile unit type that turns into a siege tank or a bunker
     */
    @NotNull UnitType getTank() {
        return this.tank;
    }

    /**
     * @return the mobile unit type that turns back into a tank
     */
    @NotNull UnitType getSiegeTank() {
        return this.siegeTank;
    }

    /**
     * @return the structure type a tank turns into
     */
    @NotNull UnitType getBunker() {
        return this.bunker;
    }

    /**
     * @return the structure type that blocks sites
     */
    @NotNull UnitType getWall() {
        return this.wall;
    }

    /**
     * Creates a game of two players with the transformation system of a refund share.
     *
     * @param refundPercent the share of its cost a cancelled transformation refunds
     * @return the created game
     */
    @NotNull Game createGame(int refundPercent) {
        return this.createGame(refundPercent, (context, events) -> {
        });
    }

    /**
     * Creates a game of two players with the transformation system of a refund share and listeners of the test.
     *
     * @param refundPercent the share of its cost a cancelled transformation refunds
     * @param listeners     the listeners of the test
     * @return the created game
     */
    @NotNull Game createGame(int refundPercent, @NotNull EventListenerFactory listeners) {
        return this.createGame(() -> new StandardTransformationSystem(refundPercent), listeners);
    }

    /**
     * Creates a game of two players with a transformation system and listeners of the test.
     *
     * @param transformations creates the transformation system
     * @param listeners       the listeners of the test
     * @return the created game
     */
    @NotNull Game createGame(@NotNull Supplier<@NotNull StandardTransformationSystem> transformations, @NotNull EventListenerFactory listeners) {
        GameDefinition.Builder builder = this.createDefinition()
                                             .useSystem(TransformationSystem.KEY, context -> transformations.get())
                                             .addEventListeners(listeners)
                                             .addTickPhase(TransformationSystem.KEY);

        return Game.create(builder.build(), this.createSetup());
    }

    /**
     * Creates a game of two players with the same content and no transformation system.
     *
     * @return the created game
     */
    @NotNull Game createGameWithoutTransformations() {
        return Game.create(this.createDefinition().build(), this.createSetup());
    }

    /**
     * Spawns a complete unit of a player.
     *
     * @param game   the game
     * @param player the player
     * @param type   the unit type
     * @param x      the x coordinate
     * @param y      the y coordinate
     * @return the unit
     */
    @NotNull Unit createUnit(@NotNull Game game, @NotNull Player player, @NotNull UnitType type, int x, int y) {
        Unit unit = SkirmishScenario.spawnUnit(game, player, type, x, y);

        Assertions.assertNotNull(unit);

        return unit;
    }

    /**
     * Runs ticks of a game.
     *
     * @param game  the game
     * @param count the number of ticks
     */
    void runTicks(@NotNull Game game, int count) {
        Simulation simulation = new Simulation(game);

        for (int tick = 0; tick < count; tick++) {
            simulation.tick();
        }
    }

    private @NotNull GameDefinition.Builder createDefinition() {
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                .setPoolCapacity(StandardOrderSystem.QUEUED_ORDERS, ORDER_LIMIT)
                .useSystem(SpatialIndex.KEY, context -> new StandardSpatialIndex())
                .useSystem(MovementSystem.KEY, context -> new StandardMovementSystem(SkirmishScenario.MOTION_MODEL))
                .useSystem(EconomySystem.KEY, context -> new StandardEconomySystem())
                .useSystem(CombatSystem.KEY, context -> new StandardCombatSystem())
                .useSystem(ConstructionSystem.KEY, context -> new StandardConstructionSystem.Builder().build())
                .useSystem(OrderSystem.KEY, context -> new StandardOrderSystem(this::registerBehaviors))
                .addTickPhase(OrderSystem.KEY)
                .addTickPhase(MovementSystem.KEY);

        List<Transformation> tankTransformations = List.of(Transformation.of(this.siegeTank, SIEGE_TIME, ResourceCost.of(this.ore, SIEGE_COST)),
                                                           Transformation.of(this.bunker, BUNKER_TIME, ResourceCost.of(this.ore, BUNKER_COST)));
        List<Transformation> siegeTankTransformations = List.of(Transformation.of(this.tank, UNSIEGE_TIME, ResourceCost.NONE));

        builder.getContent().register(this.ore);
        builder.getContent().register(this.follow);
        builder.getContent().register(this.walker, new TypeDefinition.Builder<>(MotionProfile.KIND).set(MotionProperties.TOP_SPEED, TOP_SPEED)
                                                                                                   .set(MotionProperties.ACCELERATION, ACCELERATION)
                                                                                                   .set(MotionProperties.TURN_RATE, TURN_RATE)
                                                                                                   .build());
        builder.getContent().register(this.tank, this.createUnitType(UNIT_EXTENT).set(UnitProperties.MOTION_PROFILE, this.walker)
                                                     .set(UnitProperties.TRANSFORMATIONS, tankTransformations)
                                                     .build());
        builder.getContent().register(this.siegeTank, this.createUnitType(UNIT_EXTENT).set(UnitProperties.TRANSFORMATIONS, siegeTankTransformations)
                                                          .build());
        builder.getContent().register(this.bunker, this.createUnitType(STRUCTURE_EXTENT).add(UnitProperties.TAGS, UnitTag.STRUCTURE).build());
        builder.getContent().register(this.wall, this.createUnitType(STRUCTURE_EXTENT).add(UnitProperties.TAGS, UnitTag.STRUCTURE).build());

        return builder;
    }

    private void registerBehaviors(@NotNull Game game, @NotNull OrderRegistry<OrderBehavior<OrderContext>> behaviors) {
        behaviors.register(this.follow, new FollowBehavior(FOLLOW_RANGE));
    }

    private @NotNull TypeDefinition.Builder<UnitType> createUnitType(int extent) {
        return new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.COLLISION, CollisionShape.box(extent))
                                                          .set(UnitProperties.HIT_POINTS, HIT_POINTS);
    }

    private @NotNull GameSetup createSetup() {
        return new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, Team.NONE, 1, null))
                .build();
    }
}
