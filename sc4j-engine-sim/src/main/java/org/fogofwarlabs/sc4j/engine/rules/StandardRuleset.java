package org.fogofwarlabs.sc4j.engine.rules;

import org.fogofwarlabs.sc4j.engine.animation.AnimationServices;
import org.fogofwarlabs.sc4j.engine.animation.effect.*;
import org.fogofwarlabs.sc4j.engine.animation.system.AnimationSystem;
import org.fogofwarlabs.sc4j.engine.animation.system.ProjectileVisualBinding;
import org.fogofwarlabs.sc4j.engine.animation.system.StandardAnimationSystem;
import org.fogofwarlabs.sc4j.engine.animation.system.UnitVisualBinding;
import org.fogofwarlabs.sc4j.engine.collision.CollisionSystem;
import org.fogofwarlabs.sc4j.engine.collision.StandardCollisionSystem;
import org.fogofwarlabs.sc4j.engine.combat.*;
import org.fogofwarlabs.sc4j.engine.computer.ComputerPlayerSystem;
import org.fogofwarlabs.sc4j.engine.computer.StandardComputerController;
import org.fogofwarlabs.sc4j.engine.computer.StandardComputerPlayerSystem;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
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
import org.fogofwarlabs.sc4j.engine.rules.requirement.declarative.DeclarativeRequirementSystem;
import org.fogofwarlabs.sc4j.engine.spatial.SpatialIndex;
import org.fogofwarlabs.sc4j.engine.spatial.StandardSpatialIndex;
import org.fogofwarlabs.sc4j.engine.trigger.StandardTriggerSystem;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerSystem;
import org.fogofwarlabs.sc4j.engine.visibility.StandardVisibilitySystem;
import org.fogofwarlabs.sc4j.engine.visibility.VisibilitySystem;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.function.BiConsumer;

/**
 * Defines a complete engine game on a game definition in one call: the standard systems in their canonical order with their default numbers, the
 * tick phases, the hooks, the pool capacities, the engine behaviors of the standard order types and the start resources; the settings give what
 * several parts share ({@link StandardRulesetSettings}). A mod calls it once and then replaces any part by key, since registering a system key
 * again replaces its factory at the same position, and the phases and hooks name keys; the numbers of one standard system are set the same way,
 * with the system's own constructor or builder:
 * {@snippet :
 * StandardRuleset ruleset = new StandardRuleset(new StandardRulesetSettings.Builder(StandardOrders.find(schema, "my-mod")).build());
 *
 * ruleset.define(builder);
 * builder.useSystem(CombatSystem.KEY, context -> new StandardCombatSystem.Builder().setMinimumDamage(FixedPointUtils.ONE / 2).build())
 *        .useSystem(ProjectileSystem.KEY, context -> new MyProjectileSystem());
 *}
 * <p>
 * The systems, in registration order (which is also the order the unit lifecycle listeners hear in), each with its own default numbers:
 * {@link StandardSpatialIndex}, {@link StandardPathfindingSystem}, {@link StandardMovementSystem}, {@link StandardCollisionSystem},
 * {@link StandardVisibilitySystem}, {@link StandardEconomySystem}, the {@link DeclarativeRequirementSystem} of the settings' requirements,
 * {@link StandardCombatSystem}, {@link StandardProjectileSystem}, {@link StandardRallyPoints} (moves to the rally point),
 * {@link StandardProductionSystem}, {@link StandardResearchSystem}, {@link StandardConstructionSystem} (the build order),
 * {@link StandardHarvestSystem}, {@link StandardOrderSystem}, {@link StandardTriggerSystem} (the settings' triggers, then the map's, which move the
 * map's regions), {@link StandardComputerPlayerSystem} with {@link StandardComputerController}s and {@link StandardAnimationSystem} (unit and
 * projectile visuals, the standard sound, movement and weapon effects). The harvest system is the collision system's
 * {@link CollisionSystem#BLOCKING} hook.
 * <p>
 * The tick phases, in order ({@link #getTickPhases()}): computer players, orders, construction, production, research, movement, collision,
 * projectiles, visibility, triggers, animations.
 * <p>
 * The behaviors ({@link StandardOrders}): guard ({@link GuardBehavior} with the attack order), move ({@link MoveBehavior}), stop
 * ({@link StopBehavior}), attack ({@link AttackBehavior}), attack-move ({@link AttackMoveBehavior}), patrol ({@link PatrolBehavior}), hold position
 * ({@link HoldPositionBehavior}), gather ({@link GatherBehavior} with the return order) and return resources ({@link ReturnResourcesBehavior} with
 * the gather order) for a harvest system with gathering trips ({@link HarvestSystem#findTrips()}), and build ({@link BuildBehavior}) for a
 * construction system with build-order steps ({@link ConstructionSystem#findSteps()}); moves and attack-moves end for a unit that arrives with its
 * group ({@link GroupArrival}) when the settings give a group arrival distance. The settings' own registrations run after them.
 * <p>
 * The commands are the settings' {@link StandardCommands}; a mod returns their registry as the commands of its games ({@link #getCommands()}).
 */
public final class StandardRuleset {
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
     * @return the command stream of the ruleset's games, the settings' commands
     */
    public @NotNull StandardCommands getCommands() {
        return this.settings.getCommands();
    }


    /**
     * Defines the ruleset's games on an open game definition: the pool capacities, the systems, the hook, the tick phases and the initializer of
     * the start resources, as the class description says. The mod registers its content, maps and tick rate itself, before or after.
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
               .useSystem(RequirementSystem.KEY, context -> new DeclarativeRequirementSystem(ownSettings.getRequirements()))
               .useSystem(CombatSystem.KEY, context -> new StandardCombatSystem())
               .useSystem(ProjectileSystem.KEY, context -> new StandardProjectileSystem(StandardProjectileSystem.DEFAULT_MAXIMUM_FLIGHT_TIME, motionModel))
               .useSystem(RallyPoints.KEY, context -> new StandardRallyPoints(orders.getMove()))
               .useSystem(ProductionSystem.KEY, context -> new StandardProductionSystem.Builder(StandardProductionSystem.DEFAULT_QUEUE_CAPACITY).build())
               .useSystem(ResearchSystem.KEY, context -> new StandardResearchSystem())
               .useSystem(ConstructionSystem.KEY, context -> new StandardConstructionSystem.Builder().setBuildOrder(orders.getBuild()).build())
               .useSystem(HarvestSystem.KEY, context -> new StandardHarvestSystem(StandardHarvestSystem.DEFAULT_REACH))
               .useSystem(OrderSystem.KEY, context -> new StandardOrderSystem(this::registerBehaviors))
               .useSystem(TriggerSystem.KEY, this::createTriggers)
               .useSystem(ComputerPlayerSystem.KEY, context -> new StandardComputerPlayerSystem(
                       StandardComputerController.createFactory(ownSettings.getComputerSettings()), ownSettings.getDecisionInterval()
               ))
               .useSystem(AnimationSystem.KEY, context -> this.createAnimations());

        builder.addHook(CollisionSystem.BLOCKING, HarvestSystem.KEY);

        for (SystemKey<?> key : TICK_PHASES) {
            builder.addTickPhase(key);
        }

        builder.addInitializer(this::prepare);
    }

    /**
     * Registers the engine behavior of every standard order type, then the settings' registrations.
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

        behaviors.register(orders.getGuard(), new GuardBehavior(combat, orders.getAttack()));
        behaviors.register(orders.getMove(), new MoveBehavior(arrivalDistance, groupArrival));
        behaviors.register(orders.getStop(), new StopBehavior());
        behaviors.register(orders.getAttack(), new AttackBehavior(combat));
        behaviors.register(orders.getAttackMove(), new AttackMoveBehavior(combat, arrivalDistance, groupArrival));
        behaviors.register(orders.getPatrol(), new PatrolBehavior(game, combat, arrivalDistance));
        behaviors.register(orders.getHoldPosition(), new HoldPositionBehavior(combat));

        if (harvest.findTrips() != null) {
            behaviors.register(orders.getGather(), new GatherBehavior(harvest, orders.getReturnResources(), this.settings.getResourceSearchRange()));
            behaviors.register(orders.getReturnResources(), new ReturnResourcesBehavior(harvest, orders.getGather()));
        }

        if (construction.findSteps() != null) {
            behaviors.register(orders.getBuild(), new BuildBehavior(construction, this.settings.getBuildReach(), this.settings.isBuilderStaying()));
        }

        for (BiConsumer<Game, OrderRegistry<OrderBehavior<OrderContext>>> registration : this.settings.getBehaviors()) {
            registration.accept(game, behaviors);
        }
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
     * Sets the start resources of every player of a created game, before its map is put into it.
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
