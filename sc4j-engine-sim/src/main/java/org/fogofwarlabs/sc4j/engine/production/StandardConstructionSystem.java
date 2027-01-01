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
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityRefColumn;
import org.fogofwarlabs.sc4j.engine.event.EventChannel;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitConstructionRestartedEvent;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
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
 * Builds buildings with workers: the engine default {@link ConstructionSystem}. A mod registers it under {@link ConstructionSystem#KEY} with the
 * build orders of its workers, lists it as a tick phase and registers a {@link BuildBehavior} for each build order ({@link Builder#setBuildOrder},
 * {@link Builder#addBuildOrder}). The system declares its unit columns ({@link #declareColumns}) and places buildings by
 * {@link StandardPlacementRules} over the terrain of the game's map ({@link Game#findMap()}) or by the game's own rules
 * ({@link Builder#setPlacementRulesFactory}).
 * {@snippet :
 * builder.useSystem(ConstructionSystem.KEY, context -> new StandardConstructionSystem.Builder().setBuildOrder(build).build())
 *        .addTickPhase(ConstructionSystem.KEY);
 *}
 * <p>
 * A worker may construct a type ({@link #checkConstruction(Unit, UnitType)}) when it has an owner and is complete, the type is a structure
 * ({@link UnitTag#STRUCTURE}), the requirement system allows {@link RequirementAction#BUILD_UNIT} with the worker as actor, and the owner can pay
 * the cost and has the capacity; the checks and the payment use the game's {@link ProductionRules}. {@link #orderConstruction} checks the site
 * as the worker's owner knows it and gives the worker the requested build order, or the default build order without one, with the site as target
 * and the type as operand ({@link #findConstructionType}).
 * <p>
 * The system carries out the build-order steps itself. {@link #placeBuilding} checks the site, spends the cost, spawns the building under
 * construction ({@link UnitLifecycle#beginConstruction}) with the start share of its hit points ({@link CombatSystem#getMaximumHitPoints},
 * {@link Builder#setConstructionStartPercent}) and announces it ({@link ConstructionStartedEvent}). Each tick a construction asks before it
 * advances ({@link ConstructionAdvancingEvent}, one tick without an answer) and its hit points grow toward the full hit points for each advanced
 * tick; after the build time the building is completed ({@link UnitLifecycle#complete}) and announced ({@link ConstructionCompletedEvent}). A
 * held construction keeps its time and hit points. Cancelling ({@link #cancelConstruction}) refunds the refund share of the cost
 * ({@link Builder#setConstructionRefundPercent}), announces the construction ({@link ConstructionCancelledEvent}) and removes the building
 * ({@link RemovalCause#CANCELLED}). A complete unit that returns to construction ({@link UnitLifecycle#restartConstruction}) stands under
 * construction for its type's build time with the hit points it has and is completed again.
 * <p>
 * Determinism contract: the phase visits the units under construction in pool order; the system draws no random value and allocates nothing
 * after it is attached. Its state is in its unit columns, which the unit pool mixes into the state hash.
 */
public class StandardConstructionSystem implements ConstructionSystem, TickPhase {
    /**
     * The unit column holding the ticks a building under construction still needs, {@code 0} for a complete unit.
     */
    private static final @NotNull ColumnKey<IntColumn> CONSTRUCTION_REMAINING_TIME = ColumnKey.ofInt("production.construction-remaining-time", 0,
                                                                                                     ColumnReset.ON_ALLOCATE);
    /**
     * The unit column holding the reference to the building a worker constructs.
     */
    private static final @NotNull ColumnKey<EntityRefColumn<Unit>> CONSTRUCTED_BUILDING = EntityRefColumn.key("production.constructed-building",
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
     * Builds {@link StandardConstructionSystem} instances.
     */
    public static final class Builder {
        private @Nullable OrderType buildOrder;
        private final @NotNull List<@NotNull OrderType> otherBuildOrders;

        private int constructionRefundPercent;
        private int constructionStartPercent;

        private @NotNull Function<@NotNull Game, @NotNull PlacementRules> placementRulesFactory;

        /**
         * Creates a {@link Builder} instance without build order, with the whole cost refunded for a cancelled construction, the full hit points
         * at the construction start and {@link StandardPlacementRules}.
         */
        public Builder() {
            this.buildOrder       = null;
            this.otherBuildOrders = new ArrayList<>();

            this.constructionRefundPercent = PERCENT;
            this.constructionStartPercent  = PERCENT;

            this.placementRulesFactory = StandardPlacementRules::new;
        }

        /**
         * Sets the order a worker gets when a construction asks for no order ({@link StandardConstructionSystem#orderConstruction}); a
         * construction may also ask for it.
         *
         * @param buildOrder the order type, or {@code null} if a construction that asks for no order constructs nothing
         * @return this instance for chaining
         */
        public @NotNull Builder setBuildOrder(@Nullable OrderType buildOrder) {
            this.buildOrder = buildOrder;

            return this;
        }

        /**
         * Adds another build order a construction may ask for
         * ({@link StandardConstructionSystem#orderConstruction(ActionRequest, Unit, UnitType, int, int, OrderType, boolean)}); the mod registers a
         * {@link BuildBehavior} for it. A construction that asks for an order neither set nor added is refused.
         *
         * @param buildOrder the order type
         * @return this instance for chaining
         */
        public @NotNull Builder addBuildOrder(@NotNull OrderType buildOrder) {
            this.otherBuildOrders.add(buildOrder);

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
         * Sets the factory of the placement rules the system creates when it is attached, in place of {@link StandardPlacementRules}, such as
         * rules with footprints of the game's own. Refusals of the game's own rules ({@link ActionVerdict#ofSiteRefusal}) need no own rules: they
         * are listeners of {@link SiteCheckingEvent}. The system's checks and {@link #getPlacementRules()} use the created rules.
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

    private final int constructionRefundPercent;
    private final int constructionStartPercent;

    private final @NotNull Function<@NotNull Game, @NotNull PlacementRules> placementRulesFactory;

    private final @NotNull MutableOrderTarget siteTarget;

    private @Nullable UnitLifecycle lifecycle;
    private @Nullable ProductionRules rules;
    private @Nullable PlacementRules placementRules;

    private @Nullable TypeTable<UnitType> unitTypes;

    private @Nullable EntityPool<Unit> units;

    private @Nullable EventChannel<ConstructionAdvancingEvent> advancing;
    private @Nullable EventChannel<ConstructionStartedEvent> started;
    private @Nullable EventChannel<ConstructionCompletedEvent> completed;
    private @Nullable EventChannel<ConstructionCancelledEvent> cancelled;

    private @Nullable IntColumn remainingTimes;
    private @Nullable EntityRefColumn<Unit> constructedBuildings;

    private @Nullable OrderSystem orders;
    private @Nullable CombatSystem combat;

    /**
     * Creates a {@link StandardConstructionSystem} instance with the settings of a builder.
     *
     * @param builder the builder
     */
    protected StandardConstructionSystem(@NotNull Builder builder) {
        this.buildOrder       = builder.buildOrder;
        this.otherBuildOrders = List.copyOf(builder.otherBuildOrders);

        this.constructionRefundPercent = builder.constructionRefundPercent;
        this.constructionStartPercent  = builder.constructionStartPercent;

        this.placementRulesFactory = builder.placementRulesFactory;

        this.siteTarget = new MutableOrderTarget();

        this.lifecycle      = null;
        this.rules          = null;
        this.placementRules = null;

        this.unitTypes = null;

        this.units = null;

        this.advancing = null;
        this.started   = null;
        this.completed = null;
        this.cancelled = null;

        this.remainingTimes       = null;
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
     * Finds the building type of a worker's current construction order: the operand of its build order.
     * <p>
     * The current order constructs when its type is a build order of the settings ({@link Builder#setBuildOrder}, {@link Builder#addBuildOrder})
     * and its operand a unit type.
     *
     * @param worker the worker
     * @return the building type, or {@code null} if the worker's current order constructs nothing
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @Nullable UnitType findConstructionType(@NotNull Unit worker) {
        OrderSystem attachedOrders = requireAttached(this.orders);
        OrderType orderType = attachedOrders.findOrderType(worker);

        if (orderType == null || !this.isBuildOrder(orderType)) {
            return null;
        }

        ContentType operand = attachedOrders.findOrderOperand(worker);

        return operand instanceof UnitType type ? type : null;
    }

    /**
     * Changes the building type of a worker's current construction order: the operand of its build order ({@link OrderSystem#setOrderOperand}).
     * Changes nothing for a worker whose current order constructs nothing.
     *
     * @param worker the worker
     * @param type   the building type
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void setConstructionType(@NotNull Unit worker, @NotNull UnitType type) {
        if (this.findConstructionType(worker) != null) {
            requireAttached(this.orders).setOrderOperand(worker, type);
        }
    }

    /**
     * Returns the building a worker constructs.
     *
     * @param worker the worker
     * @return the building, or {@code null} if the worker has placed none or it left the game
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @Nullable Unit findConstructedBuilding(@NotNull Unit worker) {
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
     * Sets the ticks a building under construction still needs; the building is completed in the run of the phase in which they run out.
     * Changes nothing for a unit that is not under construction.
     *
     * @param building the building
     * @param time     the remaining ticks, {@code 1} or more
     * @throws IllegalArgumentException if the ticks are below {@code 1}
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public void setConstructionRemainingTime(@NotNull Unit building, int time) {
        if (time < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid remaining time of a construction: {0}", time);
        }

        if (building.getLifecycleState() == UnitLifecycleState.UNDER_CONSTRUCTION) {
            requireAttached(this.remainingTimes).set(building.getIndex(), time);
        }
    }

    /**
     * Returns the total ticks of the construction of a building.
     * <p>
     * The time is the build time of the building's type, at least one tick.
     *
     * @param building the building
     * @return the ticks of the construction, {@code 0} for a unit that is not under construction
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getConstructionTotalTime(@NotNull Unit building) {
        UnitType type = building.findType();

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
     * Declares the columns this system keeps per entity; the game creates them in its pools after the columns of the game definition, in system
     * registration order. Called once per game, after every system is created and before the pools exist.
     * <p>
     * Declares the unit columns of this system: the remaining construction time of a building and the constructed building of a worker.
     *
     * @param registrar receives the columns
     */
    @Override
    public void declareColumns(@NotNull ColumnRegistrar registrar) {
        registrar.addColumn(Unit.KIND, CONSTRUCTION_REMAINING_TIME);
        registrar.addColumn(Unit.KIND, CONSTRUCTED_BUILDING);
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Binds the unit lifecycle, the production rules of the game ({@link ProductionRules}), the placement rules from the builder's factory, the
     * channels of the construction events, the unit pool with this system's columns, the order system and the combat system.
     *
     * @param game the game
     * @throws IllegalArgumentException if the unit pool lacks a column of this system
     * @throws IllegalStateException    if the game lacks a system this system or its placement rules use
     */
    @Override
    public void attach(@NotNull Game game) {
        EntityPool<Unit> pool = game.getPool(Unit.KIND);

        this.lifecycle      = game.getUnitLifecycle();
        this.rules          = new ProductionRules(game);
        this.placementRules = this.placementRulesFactory.apply(game);

        this.unitTypes = game.getContent().getTable(UnitType.KIND);

        this.units = pool;

        this.advancing = game.getEvents().getChannel(ConstructionAdvancingEvent.TYPE);
        this.started   = game.getEvents().getChannel(ConstructionStartedEvent.TYPE);
        this.completed = game.getEvents().getChannel(ConstructionCompletedEvent.TYPE);
        this.cancelled = game.getEvents().getChannel(ConstructionCancelledEvent.TYPE);

        this.remainingTimes       = pool.getColumn(CONSTRUCTION_REMAINING_TIME);
        this.constructedBuildings = pool.getColumn(CONSTRUCTED_BUILDING);

        this.orders = game.getSystem(OrderSystem.KEY);
        this.combat = game.getSystem(CombatSystem.KEY);

        game.getEvents().addListener(UnitConstructionRestartedEvent.TYPE, this::onUnitConstructionRestarted);
    }

    /**
     * Checks whether a worker may construct a building type for its owner, wherever its site is, by the rules {@link #orderConstruction} applies.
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
        Player owner = worker.findOwner();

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
     * Checks whether a worker may construct a building type at a site: {@link #checkConstruction(Unit, UnitType)}, then the site by the placement
     * rules with the worker as builder, as the placement of the building checks it ({@link #placeBuilding}).
     * <p>
     * The worker does not block its own site unless it is an obstacle.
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

        return verdict.isAllowed() ? this.getPlacementRules().checkSite(worker, type, x, y, null) : verdict;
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
     * Orders a worker to construct a building at a site after checking the type ({@link #checkConstruction(Unit, UnitType)}) and the site as the
     * worker's owner knows it ({@link PlacementRules#checkSite(Unit, UnitType, int, int, Player)}). The worker goes there and places the building,
     * which checks every unit on the site; the cost is spent at the placement. The build order is issued with the request and the building type as
     * target operand, in place of the worker's orders or queued after them. A queued construction checks its site again when it starts. A preview
     * request ({@link ActionRequest#isPreview()}) is only checked and changes nothing.
     * <p>
     * The build order is the order the request asks for or, without one, the order the system chooses. The system gives the worker that order
     * or refuses it.
     * <p>
     * The requested order must be a build order of the settings ({@link Builder#setBuildOrder}, {@link Builder#addBuildOrder}); without one the
     * build order of the settings is used. Any other order, or no order at all, returns {@link ActionVerdict#UNSUPPORTED}. The order system
     * issues the order on the site ({@link OrderSystem#issue(ActionRequest, Unit, OrderType, OrderTarget, boolean)}) and its verdict is returned
     * as is.
     *
     * @param request   the request of the order: the issuing player, the command that carries it and whether it is a preview
     * @param worker    the worker
     * @param type      the building type
     * @param x         the x coordinate of the site's center
     * @param y         the y coordinate of the site's center
     * @param orderType the order the request asks the worker to construct with, or {@code null} for the order the system chooses
     * @param queued    whether the order is appended after the worker's orders instead of replacing them
     * @return {@link ActionVerdict#ALLOWED} if the worker got the order (or would get it, for a preview), else why not, and nothing changed
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull ActionVerdict orderConstruction(@NotNull ActionRequest request,
                                                    @NotNull Unit worker, @NotNull UnitType type, int x, int y,
                                                    @Nullable OrderType orderType, boolean queued) {
        OrderType order = orderType != null ? orderType : this.buildOrder;

        if (order == null || !this.isBuildOrder(order)) {
            return ActionVerdict.UNSUPPORTED;
        }

        ActionVerdict verdict = this.checkConstruction(worker, type);

        if (!verdict.isAllowed()) {
            return verdict;
        }

        ActionVerdict site = this.getPlacementRules().checkSite(worker, type, x, y, worker.findOwner());

        if (!site.isAllowed()) {
            return site;
        }

        return requireAttached(this.orders).issue(request, worker, order, this.siteTarget.setPoint(x, y).setOperand(type), queued);
    }

    /**
     * Places a building under construction for a worker's owner at a site after checking it
     * ({@link ConstructionSystem#checkConstruction(Unit, UnitType, int, int)}) and spending its cost; the placed building is announced
     * ({@link ConstructionStartedEvent}).
     * <p>
     * The building stands under construction with the start share of its hit points. If the unit pool has no free pool slot, the cost is refunded.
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
        Player owner = worker.findOwner();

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

        EventChannel<ConstructionStartedEvent> channel = requireAttached(this.started);

        if (channel.isListened()) {
            ConstructionStartedEvent event = channel.prepare();

            event.set(worker, building);
            channel.publish(event);
        }

        return building;
    }

    /**
     * Makes a worker the builder of a building it placed ({@link #findConstructedBuilding}).
     *
     * @param worker   the worker
     * @param building the building
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void attachBuilder(@NotNull Unit worker, @NotNull Unit building) {
        requireAttached(this.constructedBuildings).set(worker.getIndex(), building);
    }

    /**
     * Ends a worker's part in the building it constructs: the worker constructs no building ({@link #findConstructedBuilding}).
     *
     * @param worker the worker
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void detachBuilder(@NotNull Unit worker) {
        requireAttached(this.constructedBuildings).set(worker.getIndex(), null);
    }

    /**
     * Cancels the construction of a building under construction: the owner gets a share of its cost back and the building leaves the game.
     * <p>
     * Refunds the construction refund share of the cost ({@link Builder#setConstructionRefundPercent}), announces the construction
     * ({@link ConstructionCancelledEvent}) and removes the building ({@link UnitLifecycle#remove} with {@link RemovalCause#CANCELLED}).
     *
     * @param building the building
     * @return {@code true} if the construction was cancelled, {@code false} if the unit is not under construction
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean cancelConstruction(@NotNull Unit building) {
        Player owner = building.findOwner();
        UnitType type = building.findType();

        if (building.getLifecycleState() != UnitLifecycleState.UNDER_CONSTRUCTION || type == null) {
            return false;
        }

        if (owner != null) {
            ProductionRules attachedRules = requireAttached(this.rules);

            attachedRules.refund(owner, attachedRules.getCost(type), this.constructionRefundPercent);
        }

        EventChannel<ConstructionCancelledEvent> channel = requireAttached(this.cancelled);

        if (channel.isListened()) {
            ConstructionCancelledEvent event = channel.prepare();

            event.set(building);
            channel.publish(event);
        }

        requireAttached(this.lifecycle).remove(building, RemovalCause.CANCELLED);

        return true;
    }

    /**
     * Gives the unit the build time of its type; its hit points stay and grow from there.
     *
     * @param event the event of the unit under construction again
     * @throws IllegalStateException if the system is not attached
     */
    protected void onUnitConstructionRestarted(@NotNull UnitConstructionRestartedEvent event) {
        Unit unit = event.getUnit();
        UnitType type = unit.findType();

        if (type != null) {
            requireAttached(this.remainingTimes).set(unit.getIndex(), this.getBuildTime(type));
        }
    }

    /**
     * Runs this phase of the current tick.
     * <p>
     * Advances the construction of every unit under construction, in pool order.
     *
     * @param game the game
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void run(@NotNull Game game) {
        EntityPool<Unit> pool = requireAttached(this.units);
        Unit building = pool.findFirstUsed();

        while (building != null) {
            Unit next = pool.findNextUsed(building);

            if (building.getLifecycleState() == UnitLifecycleState.UNDER_CONSTRUCTION) {
                this.updateConstruction(building);
            }

            building = next;
        }
    }

    /**
     * Advances the construction of a building under construction by the ticks the listeners allow, one without an answer: for each tick its hit
     * points grow by an equal share of what the start share left out, at least one fixed-point unit, up to its full hit points, and it is
     * complete when the time has passed.
     */
    private void updateConstruction(@NotNull Unit building) {
        IntColumn remainingTimes = requireAttached(this.remainingTimes);
        int index = building.getIndex();
        int remaining = remainingTimes.get(index);
        UnitType type = building.findType();

        if (remaining <= 0 || building.findOwner() == null || type == null) {
            return;
        }

        int amount = this.askAdvance(building);

        if (amount <= 0) {
            return;
        }

        CombatSystem attachedCombat = requireAttached(this.combat);
        int fullHitPoints = attachedCombat.getMaximumHitPoints(building);
        int step = Math.max(1, (fullHitPoints - fullHitPoints * this.constructionStartPercent / PERCENT) / this.getBuildTime(type));
        long grown = attachedCombat.getHitPoints(building) + (long) step * Math.min(amount, remaining);

        attachedCombat.setHitPoints(building, (int) Math.min(fullHitPoints, grown));
        remainingTimes.set(index, Math.max(0, remaining - amount));

        if (remaining > amount) {
            return;
        }

        requireAttached(this.lifecycle).complete(building);

        EventChannel<ConstructionCompletedEvent> channel = requireAttached(this.completed);

        if (channel.isListened()) {
            ConstructionCompletedEvent event = channel.prepare();

            event.set(building);
            channel.publish(event);
        }
    }

    /**
     * Asks the listeners how many ticks the construction of a building advances by; one tick without an enabled listener.
     *
     * @return the ticks, or {@code -1} if a listener holds the construction
     */
    private int askAdvance(@NotNull Unit building) {
        EventChannel<ConstructionAdvancingEvent> channel = requireAttached(this.advancing);

        if (!channel.isListened()) {
            return 1;
        }

        ConstructionAdvancingEvent event = channel.prepare();

        event.reset(building, 1);
        channel.publish(event);

        return event.isCancelled() ? -1 : event.getAmount();
    }

    /**
     * Checks whether an order type is a build order of the settings.
     */
    private boolean isBuildOrder(@NotNull OrderType orderType) {
        return orderType == this.buildOrder || this.otherBuildOrders.contains(orderType);
    }

    /**
     * Returns the ticks the construction of a type takes: the type's build time, at least one tick.
     */
    private int getBuildTime(@NotNull UnitType type) {
        return Math.max(MINIMUM_TIME, requireAttached(this.unitTypes).get(UnitProperties.BUILD_TIME, type));
    }
}
