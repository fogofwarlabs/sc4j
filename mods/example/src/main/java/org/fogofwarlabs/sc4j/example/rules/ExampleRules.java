package org.fogofwarlabs.sc4j.example.rules;

import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.combat.StandardCombatSystem;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.economy.HarvestSystem;
import org.fogofwarlabs.sc4j.engine.economy.StandardHarvestSystem;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.math.FixedPointUtils;
import org.fogofwarlabs.sc4j.engine.movement.MotionModel;
import org.fogofwarlabs.sc4j.engine.production.ConstructionSystem;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.production.StandardConstructionSystem;
import org.fogofwarlabs.sc4j.engine.production.StandardProductionSystem;
import org.fogofwarlabs.sc4j.engine.rules.StandardOrder;
import org.fogofwarlabs.sc4j.engine.rules.StandardRuleset;
import org.fogofwarlabs.sc4j.engine.rules.StandardRulesetSettings;
import org.fogofwarlabs.sc4j.example.content.ExampleContent;
import org.fogofwarlabs.sc4j.example.map.ExampleMaps;
import org.fogofwarlabs.sc4j.example.order.ExampleOrders;
import org.jetbrains.annotations.NotNull;

/**
 * Defines the rules of the example's games with the engine default ruleset ({@link StandardRuleset}): every system is the engine default, the
 * requirements are the declarative requirements of the pack content, the victory is the map's (annihilation on the built-in map) and the
 * computer players are the engine default controller. A player whose participant leaves a network game is defeated
 * ({@link PlayerDepartedEvent}). One definition serves every game of the example: a game is played on the example map its setup names
 * ({@link ExampleMaps}), and each player starts with {@value #START_ORE} ore.
 * <p>
 * The numbers: {@value #UNIT_LIMIT} units, {@value #ORDER_LIMIT} queued orders and {@value #PROJECTILE_LIMIT} projectiles; a queue of
 * {@value #QUEUE_CAPACITY} entries per producer; a building starts its construction with {@value #CONSTRUCTION_START_PERCENT} percent of its hit
 * points; a hit deals at least half a point; a worker gathers, delivers and builds within {@value #REACH} world units; a move ends within
 * {@value #ARRIVAL_DISTANCE} world units, or {@value #GROUP_ARRIVAL_DISTANCE} for a unit that touches its standing group; the computer players
 * decide every {@value #DECISION_INTERVAL} ticks.
 * <p>
 * Motion: {@value #DIRECTION_COUNT} directions per turn; a unit within {@value #BRAKING_CHECK_DISTANCE} world units of its waypoint brakes for a
 * turn that takes longer than {@value #BRAKING_MARGIN_PERCENT} percent of the way left.
 * <p>
 * The example's games run {@value #TICK_MILLIS} milliseconds per tick at normal speed ({@link #TICK_RATE}).
 */
public final class ExampleRules {
    /**
     * The nominal duration of one tick of the example's games, in milliseconds.
     */
    public static final int TICK_MILLIS = 50;
    /**
     * The tick rate of the example's games.
     */
    public static final @NotNull TickRate TICK_RATE = TickRate.ofMillis(TICK_MILLIS);

    /**
     * The number of entries a producer's queue holds.
     */
    public static final int QUEUE_CAPACITY = 5;
    /**
     * The share in percent of its hit points a building starts its construction with.
     */
    public static final int CONSTRUCTION_START_PERCENT = 10;

    /**
     * The number of directions of a full turn of the units and projectiles.
     */
    public static final int DIRECTION_COUNT = 256;
    /**
     * The distance in world units to its waypoint within which a unit brakes for a turn.
     */
    public static final int BRAKING_CHECK_DISTANCE = 32;
    /**
     * The share in percent of the distance covered while turning that the braking before a turn compares with the way left.
     */
    public static final int BRAKING_MARGIN_PERCENT = 150;

    /**
     * The ore every player starts with.
     */
    public static final int START_ORE = 50;
    /**
     * The number of ticks from one decision of a computer player to the next.
     */
    public static final int DECISION_INTERVAL = 8;

    /**
     * The size of the unit pool.
     */
    private static final int UNIT_LIMIT = 400;
    /**
     * The size of the order pool.
     */
    private static final int ORDER_LIMIT = 800;
    /**
     * The size of the projectile pool.
     */
    private static final int PROJECTILE_LIMIT = 200;

    /**
     * The gap in world units within which a worker gathers, delivers and builds.
     */
    private static final int REACH = 6;
    /**
     * The distance in world units at which a move ends.
     */
    private static final int ARRIVAL_DISTANCE = 24;
    /**
     * The distance in world units from the target point within which a unit that touches its standing group arrives.
     */
    private static final int GROUP_ARRIVAL_DISTANCE = 96;

    /**
     * The smallest damage of a hit, half a point.
     */
    private static final int MINIMUM_DAMAGE = FixedPointUtils.ONE / 2;

    private final @NotNull ExampleContent content;
    private final @NotNull ExampleMaps maps;

    private final @NotNull StandardRuleset ruleset;

    /**
     * Creates an {@link ExampleRules} instance over the example's content and maps.
     *
     * @param content the example's content
     * @param maps    the example's maps, which the game setups name
     */
    public ExampleRules(@NotNull ExampleContent content, @NotNull ExampleMaps maps) {
        ExampleOrders orders = content.getOrders();
        MotionModel motionModel = new MotionModel.Builder(DIRECTION_COUNT).setBrakingCheckDistance(BRAKING_CHECK_DISTANCE)
                                                                          .setBrakingMarginPercent(BRAKING_MARGIN_PERCENT)
                                                                          .build();
        StandardRulesetSettings settings = new StandardRulesetSettings.Builder(orders.getStandardOrders())
                .setCommands(orders.getStandardCommands())
                .setPoolCapacities(UNIT_LIMIT, ORDER_LIMIT, PROJECTILE_LIMIT)
                .setMotionModel(motionModel)
                .setRequirements(content.getRequirements())
                .setBuildReach(REACH)
                .setArrival(ARRIVAL_DISTANCE, GROUP_ARRIVAL_DISTANCE)
                .setDecisionInterval(DECISION_INTERVAL)
                .setStartResources(ResourceCost.of(content.getOre(), START_ORE))
                .build();

        this.content = content;
        this.maps    = maps;

        this.ruleset = new StandardRuleset(settings);
    }

    /**
     * Defines the example's games on an open game definition: the tick rate, the maps, the engine default ruleset, the content, the example's
     * numbers of the combat, production, construction and harvest systems ({@link GameDefinition.Builder#useSystem}), the production pause
     * ({@link ProductionPause}) and the defeat of a player whose participant leaves.
     *
     * @param builder the open game definition builder of the example's games
     */
    public void define(GameDefinition.@NotNull Builder builder) {
        builder.setTickRate(TICK_RATE)
               .setMaps(this.maps);

        this.ruleset.define(builder);
        this.content.register(builder.getContent());

        builder.useSystem(CombatSystem.KEY, context -> new StandardCombatSystem.Builder().setMinimumDamage(MINIMUM_DAMAGE).build())
               .useSystem(ProductionSystem.KEY, context -> new StandardProductionSystem.Builder(QUEUE_CAPACITY).build())
               .useSystem(ConstructionSystem.KEY, context -> new StandardConstructionSystem.Builder()
                       .setBuildOrder(this.content.getOrders().getStandardOrders().getType(StandardOrder.BUILD))
                       .setConstructionStartPercent(CONSTRUCTION_START_PERCENT)
                       .build())
               .useSystem(HarvestSystem.KEY, context -> new StandardHarvestSystem(REACH))
               .useSystem(ProductionPause.KEY, context -> new ProductionPause())
               .addInitializer(ExampleRules::addDepartureListener);
    }

    /**
     * Decides a defeat for the player of every departure the game hears ({@link PlayerDepartedEvent}); a decided player keeps its outcome.
     */
    private static void addDepartureListener(@NotNull Game game) {
        GameOutcome outcome = game.getOutcome();

        game.getEvents().addListener(PlayerDepartedEvent.TYPE, event -> outcome.decide(event.getPlayer(), PlayerOutcome.DEFEAT));
    }
}
