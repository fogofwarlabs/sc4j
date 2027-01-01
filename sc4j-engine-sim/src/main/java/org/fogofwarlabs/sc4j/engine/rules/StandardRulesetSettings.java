package org.fogofwarlabs.sc4j.engine.rules;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.computer.ComputerSettings;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.WorldRegion;
import org.fogofwarlabs.sc4j.engine.map.format.json.StandardMapData;
import org.fogofwarlabs.sc4j.engine.movement.MotionModel;
import org.fogofwarlabs.sc4j.engine.order.GroupArrival;
import org.fogofwarlabs.sc4j.engine.order.OrderBehavior;
import org.fogofwarlabs.sc4j.engine.order.OrderContext;
import org.fogofwarlabs.sc4j.engine.order.OrderRegistry;
import org.fogofwarlabs.sc4j.engine.production.BuildBehavior;
import org.fogofwarlabs.sc4j.engine.rules.requirement.declarative.DeclarativeRequirements;
import org.fogofwarlabs.sc4j.engine.trigger.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * Holds the settings of a {@link StandardRuleset} that more than one part of it shares or that it composes: the order types and commands, the
 * pool capacities, the motion model of the units, projectiles and animations, the requirements, the numbers of the engine order behaviors, the
 * computer players, the triggers with their variables and the start resources. Every setting has a neutral default ({@link Builder}).
 * <p>
 * The numbers of a single engine default system, such as the minimum damage of the combat system, are not settings; they are set by registering the
 * system again under its key ({@link StandardRuleset}).
 */
public final class StandardRulesetSettings {
    /**
     * The unit pool capacity unless the builder sets another.
     */
    public static final int DEFAULT_UNIT_CAPACITY = 1000;
    /**
     * The capacity of the pool of queued orders unless the builder sets another.
     */
    public static final int DEFAULT_QUEUED_ORDER_CAPACITY = 2000;
    /**
     * The projectile pool capacity unless the builder sets another.
     */
    public static final int DEFAULT_PROJECTILE_CAPACITY = 500;
    /**
     * The number of directions of a full turn of the default motion model.
     */
    public static final int DEFAULT_DIRECTION_COUNT = 256;
    /**
     * The gap in world units within which a worker builds unless the builder sets another.
     */
    public static final int DEFAULT_BUILD_REACH = 6;
    /**
     * The distance in world units from its target point within which a move ends unless the builder sets another.
     */
    public static final int DEFAULT_ARRIVAL_DISTANCE = 24;
    /**
     * The range in world units a worker searches the next resource container in unless the builder sets another.
     */
    public static final int DEFAULT_RESOURCE_SEARCH_RANGE = 640;
    /**
     * The ticks from one decision of a computer player to the next unless the builder sets another.
     */
    public static final int DEFAULT_DECISION_INTERVAL = 8;

    /**
     * Builds {@link StandardRulesetSettings} instances. The defaults: the engine command types without command types of the mod; pools of
     * {@value #DEFAULT_UNIT_CAPACITY} units, {@value #DEFAULT_QUEUED_ORDER_CAPACITY} queued orders and {@value #DEFAULT_PROJECTILE_CAPACITY}
     * projectiles; a motion model of {@value #DEFAULT_DIRECTION_COUNT} directions without braking rules; a reach of {@value #DEFAULT_BUILD_REACH}
     * world units for building, with the builder staying by its building; moves ending within {@value #DEFAULT_ARRIVAL_DISTANCE} world units, without
     * group arrival; resource search within {@value #DEFAULT_RESOURCE_SEARCH_RANGE} world units; no declared requirements; the default computer
     * settings of the gather and attack-move orders, deciding every {@value #DEFAULT_DECISION_INTERVAL} ticks; triggers every tick with
     * {@link StandardTriggerSystem#DEFAULT_TIMER_COUNT} timers, the map's triggers of the engine map format ({@link StandardMapData#getTriggers()})
     * and no others, which move the map's locations ({@link StandardMapData#getLocations()}) and keep the map's variables
     * ({@link StandardMapData#getVariables()}); no start resources and no further behaviors.
     */
    public static final class Builder {
        private final @NotNull StandardOrders orders;
        private @NotNull StandardCommands commands;
        private final @NotNull List<@NotNull BiConsumer<@NotNull Game, @NotNull OrderRegistry<OrderBehavior<OrderContext>>>> behaviors;

        private int unitCapacity;
        private int queuedOrderCapacity;
        private int projectileCapacity;

        private @NotNull MotionModel motionModel;

        private @NotNull DeclarativeRequirements requirements;

        private int buildReach;
        private boolean builderStays;
        private int arrivalDistance;
        private int groupArrivalDistance;
        private int resourceSearchRange;

        private @Nullable ComputerSettings computerSettings;
        private int decisionInterval;

        private int triggerInterval;
        private int timerCount;
        private final @NotNull List<@NotNull Trigger> triggers;
        private @NotNull Function<@NotNull MapModel, @NotNull List<@NotNull Trigger>> mapTriggers;
        private @NotNull Function<@NotNull MapModel, @NotNull List<? extends @NotNull WorldRegion>> mapRegions;
        private final @NotNull List<@NotNull TriggerVariable> variables;
        private @NotNull Function<@NotNull MapModel, @NotNull List<@NotNull TriggerVariable>> mapVariables;

        private @NotNull ResourceCost startResources;

        /**
         * Creates a {@link Builder} instance with the defaults of the class description.
         *
         * @param orders the order types the engine behaviors are given to
         */
        public Builder(@NotNull StandardOrders orders) {
            this.orders    = orders;
            this.commands  = new StandardCommands.Builder().build();
            this.behaviors = new ArrayList<>();

            this.unitCapacity        = DEFAULT_UNIT_CAPACITY;
            this.queuedOrderCapacity = DEFAULT_QUEUED_ORDER_CAPACITY;
            this.projectileCapacity  = DEFAULT_PROJECTILE_CAPACITY;

            this.motionModel = new MotionModel.Builder(DEFAULT_DIRECTION_COUNT).build();

            this.requirements = new DeclarativeRequirements.Builder().build();

            this.buildReach           = DEFAULT_BUILD_REACH;
            this.builderStays         = true;
            this.arrivalDistance      = DEFAULT_ARRIVAL_DISTANCE;
            this.groupArrivalDistance = 0;
            this.resourceSearchRange  = DEFAULT_RESOURCE_SEARCH_RANGE;

            this.computerSettings = null;
            this.decisionInterval = DEFAULT_DECISION_INTERVAL;

            this.triggerInterval = 1;
            this.timerCount      = StandardTriggerSystem.DEFAULT_TIMER_COUNT;
            this.triggers        = new ArrayList<>();
            this.mapTriggers     = StandardRulesetSettings::findMapTriggers;
            this.mapRegions      = StandardRulesetSettings::findMapRegions;
            this.variables       = new ArrayList<>();
            this.mapVariables    = StandardRulesetSettings::findMapVariables;

            this.startResources = ResourceCost.NONE;
        }

        /**
         * Sets the command stream of the games.
         *
         * @param commands the commands
         * @return this instance for chaining
         */
        public @NotNull Builder setCommands(@NotNull StandardCommands commands) {
            this.commands = commands;

            return this;
        }

        /**
         * Adds a registration of order behaviors that runs after the engine behaviors are registered; it may replace an engine behavior by order
         * type.
         *
         * @param registration registers behaviors in the order system of each game
         * @return this instance for chaining
         */
        public @NotNull Builder addBehaviors(@NotNull BiConsumer<@NotNull Game, @NotNull OrderRegistry<OrderBehavior<OrderContext>>> registration) {
            this.behaviors.add(registration);

            return this;
        }

        /**
         * Sets the pool capacities of the games.
         *
         * @param unitCapacity        the number of unit slots, at least {@code 0}
         * @param queuedOrderCapacity the number of queued orders, at least {@code 0}
         * @param projectileCapacity  the number of projectile slots, at least {@code 0}
         * @return this instance for chaining
         * @throws IllegalArgumentException if a capacity is negative
         */
        public @NotNull Builder setPoolCapacities(int unitCapacity, int queuedOrderCapacity, int projectileCapacity) {
            this.unitCapacity        = requireNotNegative(unitCapacity);
            this.queuedOrderCapacity = requireNotNegative(queuedOrderCapacity);
            this.projectileCapacity  = requireNotNegative(projectileCapacity);

            return this;
        }

        /**
         * Sets the motion model of the units, the projectiles and the movement effects of the animations.
         *
         * @param motionModel the motion model
         * @return this instance for chaining
         */
        public @NotNull Builder setMotionModel(@NotNull MotionModel motionModel) {
            this.motionModel = motionModel;

            return this;
        }

        /**
         * Sets the declarative requirements of the content.
         *
         * @param requirements the requirements
         * @return this instance for chaining
         */
        public @NotNull Builder setRequirements(@NotNull DeclarativeRequirements requirements) {
            this.requirements = requirements;

            return this;
        }

        /**
         * Sets the gap within which a worker builds ({@link BuildBehavior}).
         *
         * @param buildReach the gap in world units, at least {@code 0}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the gap is negative
         */
        public @NotNull Builder setBuildReach(int buildReach) {
            this.buildReach = requireNotNegative(buildReach);

            return this;
        }

        /**
         * Sets whether a worker stays by its building until it is complete, instead of leaving once it is placed.
         *
         * @param builderStays whether the worker stays
         * @return this instance for chaining
         */
        public @NotNull Builder setBuilderStays(boolean builderStays) {
            this.builderStays = builderStays;

            return this;
        }

        /**
         * Sets where the moves and attack-moves end: within a distance of their target point, and for a unit that touches its standing group,
         * within a larger distance ({@link GroupArrival}).
         *
         * @param arrivalDistance      the distance in world units, at least {@code 0}
         * @param groupArrivalDistance the distance of a unit arriving with its group in world units, {@code 0} for no group arrival
         * @return this instance for chaining
         * @throws IllegalArgumentException if a distance is negative
         */
        public @NotNull Builder setArrival(int arrivalDistance, int groupArrivalDistance) {
            this.arrivalDistance      = requireNotNegative(arrivalDistance);
            this.groupArrivalDistance = requireNotNegative(groupArrivalDistance);

            return this;
        }

        /**
         * Sets the range a worker searches the next resource container in.
         *
         * @param resourceSearchRange the range in world units, at least {@code 0}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the range is negative
         */
        public @NotNull Builder setResourceSearchRange(int resourceSearchRange) {
            this.resourceSearchRange = requireNotNegative(resourceSearchRange);

            return this;
        }

        /**
         * Sets the settings of the computer players, replacing the default settings of the gather and attack-move orders.
         *
         * @param computerSettings the settings
         * @return this instance for chaining
         */
        public @NotNull Builder setComputerSettings(@NotNull ComputerSettings computerSettings) {
            this.computerSettings = computerSettings;

            return this;
        }

        /**
         * Sets the number of ticks from one decision of a computer player to the next.
         *
         * @param decisionInterval the interval, at least {@code 1}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the interval is below {@code 1}
         */
        public @NotNull Builder setDecisionInterval(int decisionInterval) {
            this.decisionInterval = requirePositive(decisionInterval);

            return this;
        }

        /**
         * Sets the number of ticks between two runs of the triggers and the number of their timers.
         *
         * @param triggerInterval the interval, at least {@code 1}
         * @param timerCount      the number of timers, at least {@code 0}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the interval is below {@code 1} or the count is negative
         */
        public @NotNull Builder setTriggerTiming(int triggerInterval, int timerCount) {
            this.triggerInterval = requirePositive(triggerInterval);
            this.timerCount      = requireNotNegative(timerCount);

            return this;
        }

        /**
         * Appends triggers that every game runs before the triggers of its map, such as a victory rule
         * ({@link StandardTriggerUtils#createAnnihilation()}).
         *
         * @param triggers the triggers, in run order
         * @return this instance for chaining
         */
        public @NotNull Builder addTriggers(@NotNull List<@NotNull Trigger> triggers) {
            this.triggers.addAll(triggers);

            return this;
        }

        /**
         * Sets how the triggers of a game's map are found, for a map format of the mod's own.
         *
         * @param mapTriggers returns the triggers of a map, in run order
         * @return this instance for chaining
         */
        public @NotNull Builder setMapTriggers(@NotNull Function<@NotNull MapModel, @NotNull List<@NotNull Trigger>> mapTriggers) {
            this.mapTriggers = mapTriggers;

            return this;
        }

        /**
         * Sets how the regions of a game's map that its triggers move are found ({@link StandardTriggerSystem.Builder#setMovableRegions}), for a
         * map format of the mod's own.
         *
         * @param mapRegions returns the regions of a map the triggers move, in a fixed order, each once
         * @return this instance for chaining
         */
        public @NotNull Builder setMapRegions(@NotNull Function<@NotNull MapModel, @NotNull List<? extends @NotNull WorldRegion>> mapRegions) {
            this.mapRegions = mapRegions;

            return this;
        }

        /**
         * Appends variables that every game keeps before the variables of its map ({@link TriggerVariables}).
         *
         * @param variables the variables, in a fixed order, each name once
         * @return this instance for chaining
         */
        public @NotNull Builder addVariables(@NotNull List<@NotNull TriggerVariable> variables) {
            this.variables.addAll(variables);

            return this;
        }

        /**
         * Sets how the variables of a game's map are found, for a map format of the mod's own.
         *
         * @param mapVariables returns the variables of a map, in a fixed order, each name once and none of {@link #addVariables}
         * @return this instance for chaining
         */
        public @NotNull Builder setMapVariables(@NotNull Function<@NotNull MapModel, @NotNull List<@NotNull TriggerVariable>> mapVariables) {
            this.mapVariables = mapVariables;

            return this;
        }

        /**
         * Sets the resources every player starts with, set before the map is put into the game.
         *
         * @param startResources the amount of each resource kind
         * @return this instance for chaining
         */
        public @NotNull Builder setStartResources(@NotNull ResourceCost startResources) {
            this.startResources = startResources;

            return this;
        }

        /**
         * Builds a {@link StandardRulesetSettings} instance with these settings.
         *
         * @return the built {@link StandardRulesetSettings} instance
         * @throws IllegalStateException if no computer settings are set and the content does not declare the gather and the attack-move order
         */
        public @NotNull StandardRulesetSettings build() {
            return new StandardRulesetSettings(this);
        }
    }

    private static @NotNull List<@NotNull Trigger> findMapTriggers(@NotNull MapModel map) {
        StandardMapData data = map.find(StandardMapData.KEY);

        return data != null ? data.getTriggers() : List.of();
    }

    private static @NotNull List<? extends @NotNull WorldRegion> findMapRegions(@NotNull MapModel map) {
        StandardMapData data = map.find(StandardMapData.KEY);

        return data != null ? data.getLocations() : List.of();
    }

    private static @NotNull List<@NotNull TriggerVariable> findMapVariables(@NotNull MapModel map) {
        StandardMapData data = map.find(StandardMapData.KEY);

        return data != null ? data.getVariables() : List.of();
    }

    private static int requireNotNegative(int value) {
        if (value < 0) {
            throw Exceptions.newIllegalArgumentException("A ruleset setting is negative: {0}", value);
        }

        return value;
    }

    private static int requirePositive(int value) {
        if (value < 1) {
            throw Exceptions.newIllegalArgumentException("A ruleset setting is below 1: {0}", value);
        }

        return value;
    }

    private final @NotNull StandardOrders orders;
    private final @NotNull StandardCommands commands;
    private final @NotNull List<@NotNull BiConsumer<@NotNull Game, @NotNull OrderRegistry<OrderBehavior<OrderContext>>>> behaviors;

    private final int unitCapacity;
    private final int queuedOrderCapacity;
    private final int projectileCapacity;

    private final @NotNull MotionModel motionModel;

    private final @NotNull DeclarativeRequirements requirements;

    private final int buildReach;
    private final boolean builderStays;
    private final int arrivalDistance;
    private final int groupArrivalDistance;
    private final int resourceSearchRange;

    private final @NotNull ComputerSettings computerSettings;
    private final int decisionInterval;

    private final int triggerInterval;
    private final int timerCount;
    private final @NotNull List<@NotNull Trigger> triggers;
    private final @NotNull Function<@NotNull MapModel, @NotNull List<@NotNull Trigger>> mapTriggers;
    private final @NotNull Function<@NotNull MapModel, @NotNull List<? extends @NotNull WorldRegion>> mapRegions;
    private final @NotNull List<@NotNull TriggerVariable> variables;
    private final @NotNull Function<@NotNull MapModel, @NotNull List<@NotNull TriggerVariable>> mapVariables;

    private final @NotNull ResourceCost startResources;

    private StandardRulesetSettings(@NotNull Builder builder) {
        StandardOrders ownOrders = builder.orders;
        ComputerSettings ownComputer = builder.computerSettings;

        if (ownComputer == null) {
            ownComputer = new ComputerSettings.Builder(ownOrders.getType(StandardOrder.GATHER), ownOrders.getType(StandardOrder.ATTACK_MOVE)).build();
        }

        this.orders    = builder.orders;
        this.commands  = builder.commands;
        this.behaviors = List.copyOf(builder.behaviors);

        this.unitCapacity        = builder.unitCapacity;
        this.queuedOrderCapacity = builder.queuedOrderCapacity;
        this.projectileCapacity  = builder.projectileCapacity;

        this.motionModel = builder.motionModel;

        this.requirements = builder.requirements;

        this.buildReach           = builder.buildReach;
        this.builderStays         = builder.builderStays;
        this.arrivalDistance      = builder.arrivalDistance;
        this.groupArrivalDistance = builder.groupArrivalDistance;
        this.resourceSearchRange  = builder.resourceSearchRange;

        this.computerSettings = ownComputer;
        this.decisionInterval = builder.decisionInterval;

        this.triggerInterval = builder.triggerInterval;
        this.timerCount      = builder.timerCount;
        this.triggers        = List.copyOf(builder.triggers);
        this.mapTriggers     = builder.mapTriggers;
        this.mapRegions      = builder.mapRegions;
        this.variables       = List.copyOf(builder.variables);
        this.mapVariables    = builder.mapVariables;

        this.startResources = builder.startResources;
    }

    /**
     * @return the order types the engine behaviors are given to
     */
    public @NotNull StandardOrders getOrders() {
        return this.orders;
    }

    /**
     * @return the command stream of the games
     */
    public @NotNull StandardCommands getCommands() {
        return this.commands;
    }

    /**
     * @return the registrations of order behaviors that run after the engine behaviors, in registration order
     */
    public @NotNull List<@NotNull BiConsumer<@NotNull Game, @NotNull OrderRegistry<OrderBehavior<OrderContext>>>> getBehaviors() {
        return this.behaviors;
    }

    /**
     * @return the number of unit slots
     */
    public int getUnitCapacity() {
        return this.unitCapacity;
    }

    /**
     * @return the number of queued orders
     */
    public int getQueuedOrderCapacity() {
        return this.queuedOrderCapacity;
    }

    /**
     * @return the number of projectile slots
     */
    public int getProjectileCapacity() {
        return this.projectileCapacity;
    }

    /**
     * @return the motion model of the units, the projectiles and the movement effects
     */
    public @NotNull MotionModel getMotionModel() {
        return this.motionModel;
    }

    /**
     * @return the declarative requirements of the content
     */
    public @NotNull DeclarativeRequirements getRequirements() {
        return this.requirements;
    }

    /**
     * @return the gap in world units within which a worker builds
     */
    public int getBuildReach() {
        return this.buildReach;
    }

    /**
     * @return {@code true} if a worker stays by its building until it is complete, {@code false} if it leaves once it is placed
     */
    public boolean isBuilderStaying() {
        return this.builderStays;
    }

    /**
     * @return the distance in world units from its target point within which a move ends
     */
    public int getArrivalDistance() {
        return this.arrivalDistance;
    }

    /**
     * @return the distance in world units within which a unit arriving with its group ends its move, {@code 0} for no group arrival
     */
    public int getGroupArrivalDistance() {
        return this.groupArrivalDistance;
    }

    /**
     * @return the range in world units a worker searches the next resource container in
     */
    public int getResourceSearchRange() {
        return this.resourceSearchRange;
    }

    /**
     * @return the settings of the computer players
     */
    public @NotNull ComputerSettings getComputerSettings() {
        return this.computerSettings;
    }

    /**
     * @return the number of ticks from one decision of a computer player to the next
     */
    public int getDecisionInterval() {
        return this.decisionInterval;
    }

    /**
     * @return the number of ticks between two runs of the triggers
     */
    public int getTriggerInterval() {
        return this.triggerInterval;
    }

    /**
     * @return the number of timers of the triggers
     */
    public int getTimerCount() {
        return this.timerCount;
    }

    /**
     * @return the triggers every game runs before the triggers of its map, in run order
     */
    public @NotNull List<@NotNull Trigger> getTriggers() {
        return this.triggers;
    }

    /**
     * @return how the triggers of a game's map are found
     */
    public @NotNull Function<@NotNull MapModel, @NotNull List<@NotNull Trigger>> getMapTriggers() {
        return this.mapTriggers;
    }

    /**
     * @return how the regions of a game's map that its triggers move are found
     */
    public @NotNull Function<@NotNull MapModel, @NotNull List<? extends @NotNull WorldRegion>> getMapRegions() {
        return this.mapRegions;
    }

    /**
     * @return the variables every game keeps before the variables of its map
     */
    public @NotNull List<@NotNull TriggerVariable> getVariables() {
        return this.variables;
    }

    /**
     * @return how the variables of a game's map are found
     */
    public @NotNull Function<@NotNull MapModel, @NotNull List<@NotNull TriggerVariable>> getMapVariables() {
        return this.mapVariables;
    }

    /**
     * @return the amount of each resource kind every player starts with
     */
    public @NotNull ResourceCost getStartResources() {
        return this.startResources;
    }
}
