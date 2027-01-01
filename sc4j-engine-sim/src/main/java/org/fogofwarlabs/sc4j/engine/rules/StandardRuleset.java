package org.fogofwarlabs.sc4j.engine.rules;

import org.fogofwarlabs.sc4j.engine.animation.AnimationServices;
import org.fogofwarlabs.sc4j.engine.animation.effect.*;
import org.fogofwarlabs.sc4j.engine.animation.system.AnimationSystem;
import org.fogofwarlabs.sc4j.engine.animation.system.ProjectileVisualBinding;
import org.fogofwarlabs.sc4j.engine.animation.system.StandardAnimationSystem;
import org.fogofwarlabs.sc4j.engine.animation.system.UnitVisualBinding;
import org.fogofwarlabs.sc4j.engine.cargo.CargoSystem;
import org.fogofwarlabs.sc4j.engine.cargo.LoadBehavior;
import org.fogofwarlabs.sc4j.engine.cargo.UnloadBehavior;
import org.fogofwarlabs.sc4j.engine.collision.CollisionSystem;
import org.fogofwarlabs.sc4j.engine.collision.StandardCollisionSystem;
import org.fogofwarlabs.sc4j.engine.combat.*;
import org.fogofwarlabs.sc4j.engine.computer.ComputerPlayerSystem;
import org.fogofwarlabs.sc4j.engine.computer.StandardComputerController;
import org.fogofwarlabs.sc4j.engine.computer.StandardComputerPlayerSystem;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.economy.*;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.game.system.SystemContext;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.movement.MotionModel;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.movement.StandardMovementSystem;
import org.fogofwarlabs.sc4j.engine.order.*;
import org.fogofwarlabs.sc4j.engine.path.PathfindingSystem;
import org.fogofwarlabs.sc4j.engine.path.StandardPathfindingSystem;
import org.fogofwarlabs.sc4j.engine.production.*;
import org.fogofwarlabs.sc4j.engine.projectile.ProjectileSystem;
import org.fogofwarlabs.sc4j.engine.projectile.StandardProjectileSystem;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementSystem;
import org.fogofwarlabs.sc4j.engine.rules.requirement.declarative.StandardRequirementSystem;
import org.fogofwarlabs.sc4j.engine.spatial.SpatialIndex;
import org.fogofwarlabs.sc4j.engine.spatial.StandardSpatialIndex;
import org.fogofwarlabs.sc4j.engine.trigger.*;
import org.fogofwarlabs.sc4j.engine.visibility.StandardVisibilitySystem;
import org.fogofwarlabs.sc4j.engine.visibility.VisibilitySystem;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

/**
 * Defines a complete engine game on a game definition: the engine default systems in their canonical order with their default numbers, the tick
 * phases, the pool capacities, the engine behaviors of the order types of {@link StandardOrders} and the start resources, configured by
 * {@link StandardRulesetSettings}. Registering a system key again after {@link #define} replaces the system at the same position:
 * {@snippet :
 * StandardRuleset ruleset = new StandardRuleset(new StandardRulesetSettings.Builder(StandardOrders.find(schema, "my-mod")).build());
 *
 * ruleset.define(builder);
 * builder.useSystem(CombatSystem.KEY, context -> new StandardCombatSystem.Builder().setMinimumDamage(FixedPointUtils.ONE / 2).build())
 *        .useSystem(ProjectileSystem.KEY, context -> new MyProjectileSystem());
 *}
 * <p>
 * The systems in registration order, which is also the order in which they listen to the unit lifecycle events: {@link StandardSpatialIndex},
 * {@link StandardPathfindingSystem}, {@link StandardMovementSystem}, {@link StandardCollisionSystem}, {@link StandardVisibilitySystem},
 * {@link StandardEconomySystem}, the {@link StandardRequirementSystem} of the settings' requirements, {@link StandardCombatSystem},
 * {@link StandardProjectileSystem}, {@link StandardRallyPoints} (moves to the rally point), {@link StandardProductionSystem},
 * {@link StandardResearchSystem}, {@link StandardConstructionSystem} (the build order), {@link StandardHarvestSystem},
 * {@link StandardOrderSystem}, {@link StandardTriggerVariables} (the settings' variables, then the map's), {@link StandardTriggerSystem} (the
 * settings' triggers, then the map's, which move the map's regions), {@link StandardComputerPlayerSystem} with
 * {@link StandardComputerController}s and {@link StandardAnimationSystem} (unit and projectile visuals, the engine default sound, movement and
 * weapon effects).
 * <p>
 * The tick phases, in order ({@link #getTickPhases()}): computer players, orders, construction, production, research, movement, collision,
 * projectiles, visibility, triggers, animations.
 * <p>
 * The behaviors ({@link StandardOrders}): guard ({@link GuardBehavior} with the attack order), move ({@link MoveBehavior}), stop
 * ({@link StopBehavior}), attack ({@link AttackBehavior}), attack-move ({@link AttackMoveBehavior}), patrol ({@link PatrolBehavior}), hold position
 * ({@link HoldPositionBehavior}), gather ({@link GatherBehavior} with the return order), return resources ({@link ReturnResourcesBehavior} with
 * the gather order) and build ({@link BuildBehavior}); moves and attack-moves end for a unit that arrives with its group ({@link GroupArrival})
 * when the settings give a group arrival distance. A game that has a cargo system ({@link CargoSystem}, which the ruleset does not register)
 * also gets load ({@link LoadBehavior} with {@link LoadBehavior#DEFAULT_REACH}) and unload ({@link UnloadBehavior} with the settings' arrival
 * distance). The settings' own registrations run after them. The content declares every order named here; without one the creation of a game
 * fails.
 * <p>
 * The commands are the settings' {@link StandardCommands} ({@link #getCommands()}).
 */
public class StandardRuleset {
    /**
     * The keys of the tick phases in their canonical order.
     */
    private static final @NotNull List<@NotNull SystemKey<?>> TICK_PHASES = List.of(
            ComputerPlayerSystem.KEY, OrderSystem.KEY, ConstructionSystem.KEY, ProductionSystem.KEY, ResearchSystem.KEY, MovementSystem.KEY,
            CollisionSystem.KEY, ProjectileSystem.KEY, VisibilitySystem.KEY, TriggerSystem.KEY, AnimationSystem.KEY
    );

    /**
     * @return the keys of the tick phases the ruleset lists, in their canonical order
     */
    public static @NotNull List<@NotNull SystemKey<?>> getTickPhases() {
        return TICK_PHASES;
    }

    private final @NotNull StandardRulesetSettings settings;

    /**
     * Creates a {@link StandardRuleset} instance.
     *
     * @param settings the settings
     */
    public StandardRuleset(@NotNull StandardRulesetSettings settings) {
        this.settings = settings;
    }

    /**
     * @return the settings
     */
    public @NotNull StandardRulesetSettings getSettings() {
        return this.settings;
    }

    /**
     * @return the command stream of the ruleset's games
     */
    public @NotNull StandardCommands getCommands() {
        return this.settings.getCommands();
    }


    /**
     * Defines the ruleset's games on an open game definition: the pool capacities, the systems, the tick phases and the initializer of the start
     * resources. Content, maps and the tick rate are not set.
     *
     * @param builder the open game definition builder
     * @throws IllegalStateException if the builder is closed
     */
    public void define(GameDefinition.@NotNull Builder builder) {
        StandardRulesetSettings ownSettings = this.settings;
        StandardOrders orders = ownSettings.getOrders();
        MotionModel motionModel = ownSettings.getMotionModel();

        builder.setPoolCapacity(Unit.KIND, ownSettings.getUnitCapacity())
               .setPoolCapacity(StandardOrderSystem.QUEUED_ORDERS, ownSettings.getQueuedOrderCapacity())
               .setPoolCapacity(Projectile.KIND, ownSettings.getProjectileCapacity());

        builder.useSystem(SpatialIndex.KEY, context -> new StandardSpatialIndex())
               .useSystem(PathfindingSystem.KEY, context -> new StandardPathfindingSystem())
               .useSystem(MovementSystem.KEY, context -> new StandardMovementSystem(motionModel))
               .useSystem(CollisionSystem.KEY, context -> new StandardCollisionSystem(StandardCollisionSystem.DEFAULT_SEARCH_DISTANCE))
               .useSystem(VisibilitySystem.KEY, context -> new StandardVisibilitySystem())
               .useSystem(EconomySystem.KEY, context -> new StandardEconomySystem())
               .useSystem(RequirementSystem.KEY, context -> new StandardRequirementSystem(ownSettings.getRequirements()))
               .useSystem(CombatSystem.KEY, context -> new StandardCombatSystem())
               .useSystem(ProjectileSystem.KEY, context -> new StandardProjectileSystem(
                       StandardProjectileSystem.DEFAULT_MAXIMUM_FLIGHT_TIME, motionModel
               ))
               .useSystem(RallyPoints.KEY, context -> new StandardRallyPoints(orders.getType(StandardOrder.MOVE)))
               .useSystem(ProductionSystem.KEY, context -> new StandardProductionSystem.Builder(
                       StandardProductionSystem.DEFAULT_QUEUE_CAPACITY
               ).build())
               .useSystem(ResearchSystem.KEY, context -> new StandardResearchSystem())
               .useSystem(ConstructionSystem.KEY, context -> new StandardConstructionSystem.Builder()
                       .setBuildOrder(orders.getType(StandardOrder.BUILD))
                       .build())
               .useSystem(HarvestSystem.KEY, context -> new StandardHarvestSystem(StandardHarvestSystem.DEFAULT_REACH))
               .useSystem(OrderSystem.KEY, context -> new StandardOrderSystem(this::registerBehaviors))
               .useSystem(TriggerVariables.KEY, this::createVariables)
               .useSystem(TriggerSystem.KEY, this::createTriggers)
               .useSystem(ComputerPlayerSystem.KEY, context -> new StandardComputerPlayerSystem(
                       StandardComputerController.createFactory(ownSettings.getComputerSettings()), ownSettings.getDecisionInterval()
               ))
               .useSystem(AnimationSystem.KEY, context -> this.createAnimations());

        for (SystemKey<?> key : TICK_PHASES) {
            builder.addTickPhase(key);
        }

        builder.addInitializer(this::prepare);
    }

    /**
     * Registers the engine behaviors of the order types of {@link StandardOrders}, the load and unload behaviors only in a game with a cargo
     * system, then the settings' registrations.
     *
     * @param game      the game
     * @param behaviors the behavior registry of the game's order system
     */
    private void registerBehaviors(@NotNull Game game, @NotNull OrderRegistry<OrderBehavior<OrderContext>> behaviors) {
        StandardOrders orders = this.settings.getOrders();
        CombatSystem combat = game.getSystem(CombatSystem.KEY);
        HarvestSystem harvest = game.getSystem(HarvestSystem.KEY);
        ConstructionSystem construction = game.getSystem(ConstructionSystem.KEY);
        int arrivalDistance = this.settings.getArrivalDistance();
        int groupArrivalDistance = this.settings.getGroupArrivalDistance();
        GroupArrival groupArrival = groupArrivalDistance > 0 ? new GroupArrival(groupArrivalDistance) : null;

        OrderType attack = orders.getType(StandardOrder.ATTACK);
        OrderType gather = orders.getType(StandardOrder.GATHER);
        OrderType returnResources = orders.getType(StandardOrder.RETURN_RESOURCES);

        behaviors.register(orders.getType(StandardOrder.GUARD), new GuardBehavior(combat, attack));
        behaviors.register(orders.getType(StandardOrder.MOVE), new MoveBehavior(arrivalDistance, groupArrival));
        behaviors.register(orders.getType(StandardOrder.STOP), new StopBehavior());
        behaviors.register(attack, new AttackBehavior(combat));
        behaviors.register(orders.getType(StandardOrder.ATTACK_MOVE), new AttackMoveBehavior(combat, arrivalDistance, groupArrival));
        behaviors.register(orders.getType(StandardOrder.PATROL), new PatrolBehavior(game, combat, arrivalDistance));
        behaviors.register(orders.getType(StandardOrder.HOLD_POSITION), new HoldPositionBehavior(combat));
        behaviors.register(gather, new GatherBehavior(harvest, returnResources, this.settings.getResourceSearchRange()));
        behaviors.register(returnResources, new ReturnResourcesBehavior(harvest, gather));
        behaviors.register(orders.getType(StandardOrder.BUILD),
                           new BuildBehavior(construction, this.settings.getBuildReach(), this.settings.isBuilderStaying()));

        CargoSystem cargo = game.findSystem(CargoSystem.KEY);

        if (cargo != null) {
            behaviors.register(orders.getType(StandardOrder.LOAD), new LoadBehavior(cargo, LoadBehavior.DEFAULT_REACH));
            behaviors.register(orders.getType(StandardOrder.UNLOAD), new UnloadBehavior(cargo, arrivalDistance));
        }

        for (BiConsumer<Game, OrderRegistry<OrderBehavior<OrderContext>>> registration : this.settings.getBehaviors()) {
            registration.accept(game, behaviors);
        }
    }

    private @NotNull StandardTriggerVariables createVariables(@NotNull SystemContext context) {
        MapModel map = context.findMap();
        List<TriggerVariable> variables = new ArrayList<>(this.settings.getVariables());

        if (map != null) {
            variables.addAll(this.settings.getMapVariables().apply(map));
        }

        return new StandardTriggerVariables(variables);
    }

    private @NotNull StandardTriggerSystem createTriggers(@NotNull SystemContext context) {
        MapModel map = context.findMap();
        StandardTriggerSystem.Builder triggers = new StandardTriggerSystem.Builder().setInterval(this.settings.getTriggerInterval())
                                                                                    .setTimerCount(this.settings.getTimerCount())
                                                                                    .addTriggers(this.settings.getTriggers());

        if (map != null) {
            triggers.addTriggers(this.settings.getMapTriggers().apply(map)).setMovableRegions(this.settings.getMapRegions().apply(map));
        }

        return triggers.build();
    }

    private @NotNull StandardAnimationSystem createAnimations() {
        MotionModel motionModel = this.settings.getMotionModel();
        AnimationServices services = new AnimationServices.Builder().add(SoundEffects.class, new StandardSoundEffects())
                                                                    .add(MovementEffects.class, new StandardMovementEffects(motionModel))
                                                                    .add(WeaponEffects.class, new StandardWeaponEffects())
                                                                    .build();

        return new StandardAnimationSystem.Builder().addBinding(new UnitVisualBinding())
                                                    .addBinding(new ProjectileVisualBinding())
                                                    .setServices(services)
                                                    .build();
    }

    /**
     * Sets the start resources of every player of a created game.
     */
    private void prepare(@NotNull Game game) {
        ResourceCost startResources = this.settings.getStartResources();
        EconomySystem economy = game.getSystem(EconomySystem.KEY);

        for (int index = 0; index < game.getPlayerCount(); index++) {
            for (int resource = 0; resource < startResources.getCount(); resource++) {
                economy.setAmount(game.getPlayer(index), startResources.getKind(resource), startResources.getAmount(resource));
            }
        }
    }
}
