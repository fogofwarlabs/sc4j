package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityRefColumn;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycleListener;
import org.fogofwarlabs.sc4j.engine.order.MutableOrderTarget;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementAction;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Builds buildings with workers on the buildable tiles of the game's map: the engine default {@link ConstructionSystem}. A mod registers it under
 * {@link ConstructionSystem#KEY} with the build orders of its workers, lists it as a tick phase and registers a {@link BuildBehavior} for each
 * build order ({@link Builder#setBuildOrder}, {@link Builder#addBuildOrder}); the system declares its unit columns ({@link #declareColumns}) and
 * places buildings by {@link StandardPlacementRules} over the terrain of the game's map ({@link Game#findMap()}), or by the game's own placement
 * rules ({@link Builder#setPlacementRulesFactory}).
 * {@snippet :
 * builder.useSystem(ConstructionSystem.KEY, context -> new StandardConstructionSystem.Builder().setBuildOrder(build).build())
 *        .addTickPhase(ConstructionSystem.KEY);
 *}
 * <p>
 * A worker may construct a type ({@link #checkConstruction(Unit, UnitType)}) when it has an owner and is complete, the type is a structure
 * ({@link UnitTag#STRUCTURE}), the game's requirement system allows {@link RequirementAction#BUILD_UNIT} for the owner with the worker as actor, and
 * the owner can pay the type's cost and has the capacity it uses; the checks and the payment are the game's {@link ProductionRules}. An ordered
 * worker ({@link #orderConstruction}) gets on the site the order the request asks for when it is a build order of the settings
 * ({@link Builder#setBuildOrder}, {@link Builder#addBuildOrder}), or without one the build order of the settings, its target carrying the type as
 * operand, and the type becomes its construction type; the order checks the site only when the settings say so
 * ({@link Builder#setSiteCheckedOnOrder}). The system carries out the build-order steps itself ({@link ConstructionSteps}): its behavior places
 * the building ({@link #placeBuilding}) when it reaches the site and the check still holds with the site's verdict of the placement rules.
 * The cost is spent then, and the building is spawned there and stands under construction ({@link UnitLifecycle#beginConstruction}) for its build
 * time with a share of its full hit points ({@link CombatSystem#getMaximumHitPoints}; {@link Builder#setConstructionStartPercent}, the full hit
 * points unless the mod sets a share) that grows each tick to the full hit points. When the time has passed it is completed
 * ({@link UnitLifecycle#complete}). Cancelling a construction ({@link #cancelConstruction}) refunds a share of the cost
 * ({@link Builder#setConstructionRefundPercent}, the whole cost unless the mod sets a share) and removes the building
 * ({@link RemovalCause#CANCELLED}). A complete unit that returns to construction ({@link UnitLifecycle#restartConstruction}), such as a unit that
 * morphs into a building, stands under construction for its type's build time with the hit points it has and is completed again.
 * <p>
 * Determinism contract: the phase visits the units under construction in unit slot order; the system draws no random value and allocates nothing
 * after it is attached. Its state is in its unit columns, which the unit pool mixes into the state hash.
 */
public final class StandardConstructionSystem implements ConstructionSystem, ConstructionSteps, UnitLifecycleListener, TickPhase {
    /**
     * The unit column holding the ticks a building under construction still needs, {@code 0} for a complete unit.
     */
    public static final @NotNull ColumnKey<IntColumn> CONSTRUCTION_REMAINING_TIME = ColumnKey.ofInt("production.construction-remaining-time", 0,
                                                                                                    ColumnReset.ON_ALLOCATE);
    /**
     * The unit column holding the unit type index plus one of the building a worker is ordered to construct, {@code 0} for none.
     */
    public static final @NotNull ColumnKey<IntColumn> CONSTRUCTION_TYPE = ColumnKey.ofInt("production.construction-type", 0, ColumnReset.ON_ALLOCATE);
    /**
     * The unit column holding the reference to the building a worker constructs.
     */
    public static final @NotNull ColumnKey<EntityRefColumn<Unit>> CONSTRUCTED_BUILDING = EntityRefColumn.key("production.constructed-building",
                                                                                                             Unit.KIND, ColumnReset.ON_ALLOCATE);

    /**
     * The smallest number of ticks a construction takes.
     */
    private static final int MINIMUM_TIME = 1;
    /**
     * The whole in percent.
     */
    private static final int PERCENT = 100;
    /**
     * The divisor that gives the half of a footprint.
     */
    private static final int HALF = 2;
    /**
     * The column value of no unit type.
     */
    private static final int NONE = 0;

    /**
     * Builds {@link StandardConstructionSystem} instances: the settings of the construction rules.
     */
    public static final class Builder {
        private @Nullable OrderType buildOrder;
        private final @NotNull List<@NotNull OrderType> otherBuildOrders;
        private boolean siteCheckedOnOrder;

        private int constructionRefundPercent;
        private int constructionStartPercent;

        private @NotNull Function<@NotNull Game, @NotNull PlacementRules> placementRulesFactory;

        /**
         * Creates a {@link Builder} instance without build order, whose order leaves the site to the worker's arrival, with the neutral shares: a
         * cancelled construction refunds the whole cost, and a building starts its construction with its full hit points; buildings stand by
         * {@link StandardPlacementRules}.
         */
        public Builder() {
            this.buildOrder         = null;
            this.otherBuildOrders   = new ArrayList<>();
            this.siteCheckedOnOrder = false;

            this.constructionRefundPercent = PERCENT;
            this.constructionStartPercent  = PERCENT;

            this.placementRulesFactory = StandardPlacementRules::new;
        }

        /**
         * Sets the order a worker gets to construct a building when the construction asks for no order
         * ({@link StandardConstructionSystem#orderConstruction}); a construction may ask for it too.
         *
         * @param buildOrder the order type, or {@code null} if a construction that asks for no order constructs nothing
         * @return this instance for chaining
         */
        public @NotNull Builder setBuildOrder(@Nullable OrderType buildOrder) {
            this.buildOrder = buildOrder;

            return this;
        }

        /**
         * Adds an order a construction may ask for instead of the build order ({@link #setBuildOrder}), for workers that construct by more than
         * one order: a construction that asks for it
         * ({@link StandardConstructionSystem#orderConstruction(ActionRequest, Unit, UnitType, int, int, OrderType)}) gives the worker this order,
         * and the mod registers a {@link BuildBehavior} for it as for the build order. A construction that asks for an order neither set nor added
         * is refused.
         *
         * @param buildOrder the order type
         * @return this instance for chaining
         */
        public @NotNull Builder addBuildOrder(@NotNull OrderType buildOrder) {
            this.otherBuildOrders.add(buildOrder);

            return this;
        }

        /**
         * Sets whether an order to construct checks the site ({@link StandardConstructionSystem#isSiteCheckedOnOrder()}): with {@code true} the
         * order is refused at a site the building cannot stand on now; with {@code false} the site is checked only when the worker places the
         * building.
         *
         * @param siteCheckedOnOrder whether the order checks the site
         * @return this instance for chaining
         */
        public @NotNull Builder setSiteCheckedOnOrder(boolean siteCheckedOnOrder) {
            this.siteCheckedOnOrder = siteCheckedOnOrder;

            return this;
        }

        /**
         * Sets the share of its cost a cancelled construction refunds.
         *
         * @param constructionRefundPercent the share in percent, {@code 0} up to {@code 100}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the share is outside {@code 0} to {@code 100}
         */
        public @NotNull Builder setConstructionRefundPercent(int constructionRefundPercent) {
            this.constructionRefundPercent = StandardProductionSystem.requirePercent(constructionRefundPercent);

            return this;
        }

        /**
         * Sets the share of its hit points a building starts its construction with.
         *
         * @param constructionStartPercent the share in percent, {@code 0} up to {@code 100}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the share is outside {@code 0} to {@code 100}
         */
        public @NotNull Builder setConstructionStartPercent(int constructionStartPercent) {
            this.constructionStartPercent = StandardProductionSystem.requirePercent(constructionStartPercent);

            return this;
        }

        /**
         * Sets how the system creates the rules of where buildings may stand when it is attached, in place of {@link StandardPlacementRules}: for
         * example rules that refuse a site for a reason of the game's own ({@link PlacementVerdict#ofRefusal}) or attach a footprint to a site
         * ({@link PlacementRules#findAttachedFootprint}). The checks of the system and its {@link #getPlacementRules()} use the created rules.
         *
         * @param placementRulesFactory creates the placement rules of the game, with every system of the game created
         * @return this instance for chaining
         */
        public @NotNull Builder setPlacementRulesFactory(@NotNull Function<@NotNull Game, @NotNull PlacementRules> placementRulesFactory) {
            this.placementRulesFactory = placementRulesFactory;

            return this;
        }

        /**
         * Builds a {@link StandardConstructionSystem} instance with these settings.
         *
         * @return the built {@link StandardConstructionSystem} instance
         */
        public @NotNull StandardConstructionSystem build() {
            return new StandardConstructionSystem(this);
        }
    }

    private static <T> @NotNull T requireAttached(@Nullable T value) {
        if (value == null) {
            throw Exceptions.newIllegalStateException("The standard construction system is not attached.");
        }

        return value;
    }

    private final @Nullable OrderType buildOrder;
    private final @NotNull List<@NotNull OrderType> otherBuildOrders;
    private final boolean siteCheckedOnOrder;

    private final int constructionRefundPercent;
    private final int constructionStartPercent;

    private final @NotNull Function<@NotNull Game, @NotNull PlacementRules> placementRulesFactory;

    private final @NotNull MutableOrderTarget siteTarget;

    private @Nullable UnitLifecycle lifecycle;
    private @Nullable ProductionRules rules;
    private @Nullable PlacementRules placementRules;

    private @Nullable TypeTable<UnitType> unitTypes;
    private @Nullable TypeRegistry<UnitType> unitRegistry;

    private @Nullable EntityPool<Unit> units;

    private @Nullable IntColumn remainingTimes;
    private @Nullable IntColumn constructionTypes;
    private @Nullable EntityRefColumn<Unit> constructedBuildings;

    private @Nullable OrderSystem orders;
    private @Nullable CombatSystem combat;

    private StandardConstructionSystem(@NotNull Builder builder) {
        this.buildOrder         = builder.buildOrder;
        this.otherBuildOrders   = List.copyOf(builder.otherBuildOrders);
        this.siteCheckedOnOrder = builder.siteCheckedOnOrder;

        this.constructionRefundPercent = builder.constructionRefundPercent;
        this.constructionStartPercent  = builder.constructionStartPercent;

        this.placementRulesFactory = builder.placementRulesFactory;

        this.siteTarget = new MutableOrderTarget();

        this.lifecycle      = null;
        this.rules          = null;
        this.placementRules = null;

        this.unitTypes    = null;
        this.unitRegistry = null;

        this.units = null;

        this.remainingTimes       = null;
        this.constructionTypes    = null;
        this.constructedBuildings = null;

        this.orders = null;
        this.combat = null;
    }

    /**
     * Returns the rules of where buildings may stand: the {@link StandardPlacementRules} over the terrain of the game's map, or the game's own
     * ({@link Builder#setPlacementRulesFactory}).
     *
     * @return the rules of where buildings may stand
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull PlacementRules getPlacementRules() {
        return requireAttached(this.placementRules);
    }

    /**
     * Returns the building type a worker is ordered to construct.
     *
     * @param worker the worker
     * @return the building type, or {@code null} for none
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @Nullable UnitType getConstructionType(@NotNull Unit worker) {
        int value = requireAttached(this.constructionTypes).get(worker.getIndex());

        return value != NONE ? requireAttached(this.unitRegistry).get(value - 1) : null;
    }

    /**
     * Returns the building a worker constructs.
     *
     * @param worker the worker
     * @return the building, or {@code null} if the worker has placed none or it left the game
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @Nullable Unit getConstructedBuilding(@NotNull Unit worker) {
        return requireAttached(this.constructedBuildings).get(worker.getIndex());
    }

    /**
     * Returns the ticks a building under construction still needs.
     *
     * @param building the building
     * @return the remaining ticks, {@code 0} for a unit that is not under construction
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getConstructionRemainingTime(@NotNull Unit building) {
        return requireAttached(this.remainingTimes).get(building.getIndex());
    }

    /**
     * Returns the ticks the construction of a building takes in all, so that its progress is the share of this time that has passed.
     * <p>
     * The time is the build time of the building's type, at least one tick.
     *
     * @param building the building
     * @return the ticks of the construction, {@code 0} for a unit that is not under construction
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getConstructionTotalTime(@NotNull Unit building) {
        UnitType type = building.getType();

        if (type == null || building.getLifecycleState() != UnitLifecycleState.UNDER_CONSTRUCTION) {
            return 0;
        }

        return this.getBuildTime(type);
    }

    /**
     * Returns what constructing a building type costs.
     *
     * @param type the building type
     * @return the cost of the type in the content
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull ResourceCost getCost(@NotNull UnitType type) {
        return requireAttached(this.rules).getCost(type);
    }

    /**
     * Tells whether an order to construct checks the site ({@link #orderConstruction}). When it does, an order is refused whose site the check
     * with the site refuses now ({@link #checkConstruction(Unit, UnitType, int, int)}); otherwise the order checks the worker and the type alone
     * and the site is checked when the building is placed.
     * <p>
     * The settings say whether it does ({@link Builder#setSiteCheckedOnOrder}).
     *
     * @return {@code true} if an order checks the site, {@code false} otherwise
     */
    @Override
    public boolean isSiteCheckedOnOrder() {
        return this.siteCheckedOnOrder;
    }

    /**
     * Finds the steps of a worker's build order this system carries out.
     * <p>
     * The standard system carries out every step itself.
     *
     * @return this system
     */
    @Override
    public @NotNull ConstructionSteps findSteps() {
        return this;
    }


    /**
     * Declares the columns this system keeps per entity, such as its per-unit state; the game creates them in its pools after the columns of
     * the game definition, in system registration order. Called once per game, after every system is created and before the pools exist; the
     * default declares nothing.
     * <p>
     * Declares the unit columns of this system: the remaining construction time of a building, and the construction type and constructed
     * building of a worker.
     *
     * @param registrar receives the columns
     */
    @Override
    public void declareColumns(@NotNull ColumnRegistrar registrar) {
        registrar.addColumn(Unit.KIND, CONSTRUCTION_REMAINING_TIME);
        registrar.addColumn(Unit.KIND, CONSTRUCTION_TYPE);
        registrar.addColumn(Unit.KIND, CONSTRUCTED_BUILDING);
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Binds the unit lifecycle, the production rules of the game ({@link ProductionRules}), the placement rules the builder's factory creates
     * ({@link StandardPlacementRules} over the terrain of the game's map by default), the unit pool with this system's columns, the order system,
     * which gives the build orders, and the combat system, which holds the hit points of a building under construction.
     *
     * @param game the game
     * @throws IllegalArgumentException if the unit pool lacks a column of this system
     * @throws IllegalStateException    if the game has no combat system, movement system or spatial index
     */
    @Override
    public void attach(@NotNull Game game) {
        EntityPool<Unit> pool = game.getPool(Unit.KIND);

        this.lifecycle      = game.getUnitLifecycle();
        this.rules          = new ProductionRules(game);
        this.placementRules = this.placementRulesFactory.apply(game);

        this.unitTypes    = game.getContent().getTable(UnitType.KIND);
        this.unitRegistry = game.getContent().getDefinition().getTypes(UnitType.KIND);

        this.units = pool;

        this.remainingTimes       = pool.getColumn(CONSTRUCTION_REMAINING_TIME);
        this.constructionTypes    = pool.getColumn(CONSTRUCTION_TYPE);
        this.constructedBuildings = pool.getColumn(CONSTRUCTED_BUILDING);

        this.orders = game.getSystem(OrderSystem.KEY);
        this.combat = game.getSystem(CombatSystem.KEY);
    }

    /**
     * Checks whether a worker may construct a building type now, wherever its site will be, by the rules {@link #orderConstruction} applies. The
     * owner of the worker is the player the check is for.
     * <p>
     * In this order: the worker has an owner and is complete, the type is a structure, the requirement, the cost, the capacity.
     *
     * @param worker the worker
     * @param type   the building type
     * @return {@link ActionVerdict#ALLOWED} if the worker may construct the type, else why not
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull ActionVerdict checkConstruction(@NotNull Unit worker, @NotNull UnitType type) {
        ProductionRules attachedRules = requireAttached(this.rules);
        Player owner = worker.getOwner();

        if (owner == null) {
            return ActionVerdict.NOT_OWNED;
        }

        if (!worker.isComplete()) {
            return ActionVerdict.NOT_COMPLETE;
        }

        if (!requireAttached(this.unitTypes).has(UnitProperties.TAGS, type, UnitTag.STRUCTURE)) {
            return ActionVerdict.INVALID_TARGET;
        }

        ActionVerdict verdict = attachedRules.checkRequirement(RequirementAction.BUILD_UNIT, type, owner, worker);

        if (verdict.isAllowed()) {
            verdict = attachedRules.checkCost(owner, attachedRules.getCost(type));
        }

        if (verdict.isAllowed()) {
            verdict = attachedRules.checkCapacity(owner, type);
        }

        return verdict;
    }

    /**
     * Checks whether a worker may construct a building type at a site now: {@link #checkConstruction(Unit, UnitType)}, then the site by the
     * placement rules with the worker as the builder of the site, as the placement of the building checks it ({@link ConstructionSteps}).
     * <p>
     * The worker is the builder of the site's check, so it does not block its own site unless it is an obstacle.
     *
     * @param worker the worker
     * @param type   the building type
     * @param x      the x coordinate of the site's center
     * @param y      the y coordinate of the site's center
     * @return {@link ActionVerdict#ALLOWED} if the building could be placed there now, else why not
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull ActionVerdict checkConstruction(@NotNull Unit worker, @NotNull UnitType type, int x, int y) {
        ActionVerdict verdict = this.checkConstruction(worker, type);

        return verdict.isAllowed() ? ActionVerdict.ofSite(this.getPlacementRules().checkSite(worker, type, x, y, null)) : verdict;
    }

    /**
     * Checks whether a worker is close enough to a building site to place the building.
     * <p>
     * The worker's position must be at most the reach away from the footprint of the placement rules on both axes.
     *
     * @param worker the worker
     * @param type   the building type
     * @param x      the x coordinate of the site's center
     * @param y      the y coordinate of the site's center
     * @param reach  the largest distance in world units between the worker and the footprint
     * @return {@code true} if the worker is within the reach of the footprint, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean isNearSite(@NotNull Unit worker, @NotNull UnitType type, int x, int y, int reach) {
        PlacementRules attachedRules = this.getPlacementRules();
        int left = x - attachedRules.getFootprintWidth(type) / HALF;
        int top = y - attachedRules.getFootprintHeight(type) / HALF;
        int right = left + attachedRules.getFootprintWidth(type) - 1;
        int bottom = top + attachedRules.getFootprintHeight(type) - 1;

        int distanceX = Math.max(0, Math.max(left - worker.getPositionX(), worker.getPositionX() - right));
        int distanceY = Math.max(0, Math.max(top - worker.getPositionY(), worker.getPositionY() - bottom));

        return distanceX <= reach && distanceY <= reach;
    }

    /**
     * Orders a worker to construct a building at a site after checking it ({@link #checkConstruction(Unit, UnitType)}, with the site when the
     * system checks it on order, {@link #isSiteCheckedOnOrder()}): the worker goes there and places the building; the cost is spent when the
     * building is placed. The build order is issued with the request, its target carrying the building type as operand. A preview request
     * ({@link ActionRequest#isPreview()}) is only checked and changes nothing.
     * <p>
     * The build order is the order the request asks for, or without one the order the system chooses: a game whose commands build by different
     * orders passes each command's order with its request, and the system gives the worker that order or refuses it.
     * <p>
     * The worker is given the requested order if it is a build order of the settings ({@link Builder#setBuildOrder},
     * {@link Builder#addBuildOrder}), or without requested order the build order of the settings, on the site through the order system, which
     * checks it ({@link OrderSystem#issue(ActionRequest, Unit, OrderType, OrderTarget, boolean)}), and the type becomes its construction type; a
     * requested order that is no build order of the settings, or no order at all, constructs nothing ({@link ActionVerdict#UNSUPPORTED}). An
     * order the order system refuses gets the order system's verdict.
     *
     * @param request   the request of the order: the issuing player, the command that carries it and whether it is a preview
     * @param worker    the worker
     * @param type      the building type
     * @param x         the x coordinate of the site's center
     * @param y         the y coordinate of the site's center
     * @param orderType the order the request asks the worker to construct with, or {@code null} for the order the system chooses
     * @return {@link ActionVerdict#ALLOWED} if the worker got the order (or would get it, for a preview), else why not, and nothing changed
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull ActionVerdict orderConstruction(@NotNull ActionRequest request,
                                                    @NotNull Unit worker, @NotNull UnitType type, int x, int y,
                                                    @Nullable OrderType orderType) {
        OrderType order = orderType != null ? orderType : this.buildOrder;

        if (order == null || (order != this.buildOrder && !this.otherBuildOrders.contains(order))) {
            return ActionVerdict.UNSUPPORTED;
        }

        ActionVerdict verdict = this.siteCheckedOnOrder ? this.checkConstruction(worker, type, x, y) : this.checkConstruction(worker, type);

        if (!verdict.isAllowed()) {
            return verdict;
        }

        ActionVerdict ordered = requireAttached(this.orders).issue(request, worker, order, this.siteTarget.setPoint(x, y).setOperand(type), false);

        if (!ordered.isAllowed() || request.isPreview()) {
            return ordered;
        }

        requireAttached(this.constructionTypes).set(worker.getIndex(), requireAttached(this.unitTypes).indexOf(type) + 1);
        requireAttached(this.constructedBuildings).set(worker.getIndex(), null);

        return verdict;
    }

    /**
     * Places a building under construction for a worker's owner at a site after checking it
     * ({@link ConstructionSystem#checkConstruction(Unit, UnitType, int, int)}) and spending its cost; the step of the worker's build order that
     * reached the site.
     * <p>
     * The building stands under construction with the start share of its hit points, as the class description says; a unit pool without a free
     * slot gives the cost back.
     *
     * @param worker the worker, the actor of the check
     * @param type   the building type
     * @param x      the x coordinate of the site's center
     * @param y      the y coordinate of the site's center
     * @return the building, or {@code null} if no building is placed
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @Nullable Unit placeBuilding(@NotNull Unit worker, @NotNull UnitType type, int x, int y) {
        Player owner = worker.getOwner();

        if (owner == null || !this.checkConstruction(worker, type, x, y).isAllowed()) {
            return null;
        }

        ProductionRules attachedRules = requireAttached(this.rules);
        ResourceCost cost = attachedRules.getCost(type);

        attachedRules.spend(owner, cost);

        UnitLifecycle attachedLifecycle = requireAttached(this.lifecycle);
        Unit building = attachedLifecycle.spawn(owner, type, x, y);

        if (building == null) {
            attachedRules.refund(owner, cost, PERCENT);

            return null;
        }

        CombatSystem attachedCombat = requireAttached(this.combat);

        attachedLifecycle.beginConstruction(building);
        requireAttached(this.remainingTimes).set(building.getIndex(), this.getBuildTime(type));
        attachedCombat.setHitPoints(building, attachedCombat.getMaximumHitPoints(building) * this.constructionStartPercent / PERCENT);

        return building;
    }

    /**
     * Sets the building a worker constructs, after the worker placed it and stays by it.
     *
     * @param worker   the worker
     * @param building the building
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void setConstructedBuilding(@NotNull Unit worker, @NotNull Unit building) {
        requireAttached(this.constructedBuildings).set(worker.getIndex(), building);
    }

    /**
     * Clears the construction type and the constructed building of a worker, when its build order ends.
     *
     * @param worker the worker
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void clearConstruction(@NotNull Unit worker) {
        requireAttached(this.constructionTypes).set(worker.getIndex(), NONE);
        requireAttached(this.constructedBuildings).set(worker.getIndex(), null);
    }

    /**
     * Cancels the construction of a building under construction: the owner gets a share of its cost back and the building leaves the game.
     * <p>
     * The standard system refunds the construction refund share of the cost ({@link Builder#setConstructionRefundPercent}) and removes the
     * building ({@link UnitLifecycle#remove} with {@link RemovalCause#CANCELLED}).
     *
     * @param building the building
     * @return {@code true} if the construction was cancelled, {@code false} if the unit is not under construction
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean cancelConstruction(@NotNull Unit building) {
        Player owner = building.getOwner();
        UnitType type = building.getType();

        if (building.getLifecycleState() != UnitLifecycleState.UNDER_CONSTRUCTION || type == null) {
            return false;
        }

        if (owner != null) {
            ProductionRules attachedRules = requireAttached(this.rules);

            attachedRules.refund(owner, attachedRules.getCost(type), this.constructionRefundPercent);
        }

        requireAttached(this.lifecycle).remove(building, RemovalCause.CANCELLED);

        return true;
    }

    /**
     * Called when a complete unit is under construction again ({@link UnitLifecycleState#UNDER_CONSTRUCTION}), for example one that morphs into a
     * building: it no longer counts as completed nor provides its capacity.
     * <p>
     * Gives the unit the build time of its type; its hit points stay and grow from there.
     *
     * @param unit the unit under construction again
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void onConstructionRestarted(@NotNull Unit unit) {
        UnitType type = unit.getType();

        if (type != null) {
            requireAttached(this.remainingTimes).set(unit.getIndex(), this.getBuildTime(type));
        }
    }

    /**
     * Runs this phase of the current tick.
     * <p>
     * Advances the construction of every unit under construction, in unit slot order.
     *
     * @param game the game
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void run(@NotNull Game game) {
        EntityPool<Unit> pool = requireAttached(this.units);
        Unit building = pool.getFirstUsed();

        while (building != null) {
            Unit next = pool.getNextUsed(building);

            if (building.getLifecycleState() == UnitLifecycleState.UNDER_CONSTRUCTION) {
                this.updateConstruction(building);
            }

            building = next;
        }
    }

    /**
     * Advances the construction of a building under construction by one tick: its hit points grow by an equal share of what the start share
     * left out, at least one fixed-point unit, up to its full hit points, and it is complete when the time has passed.
     */
    private void updateConstruction(@NotNull Unit building) {
        IntColumn remainingTimes = requireAttached(this.remainingTimes);
        int index = building.getIndex();
        int remaining = remainingTimes.get(index);
        UnitType type = building.getType();

        if (remaining <= 0 || building.getOwner() == null || type == null) {
            return;
        }

        CombatSystem attachedCombat = requireAttached(this.combat);
        int fullHitPoints = attachedCombat.getMaximumHitPoints(building);
        int step = Math.max(1, (fullHitPoints - fullHitPoints * this.constructionStartPercent / PERCENT) / this.getBuildTime(type));

        attachedCombat.setHitPoints(building, Math.min(fullHitPoints, attachedCombat.getHitPoints(building) + step));
        remainingTimes.set(index, remaining - 1);

        if (remaining == 1) {
            requireAttached(this.lifecycle).complete(building);
        }
    }

    /**
     * Returns the ticks the construction of a type takes: the type's build time, at least one tick.
     */
    private int getBuildTime(@NotNull UnitType type) {
        return Math.max(MINIMUM_TIME, requireAttached(this.unitTypes).get(UnitProperties.BUILD_TIME, type));
    }
}
