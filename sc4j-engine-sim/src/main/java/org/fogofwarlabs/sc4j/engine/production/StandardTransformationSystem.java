package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.event.EventChannel;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitRemovedEvent;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementAction;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Transforms units in place, one transformation at a time per unit: the engine default {@link TransformationSystem}. A mod registers it under
 * {@link TransformationSystem#KEY} and lists it as a tick phase; the system declares its unit columns ({@link #declareColumns}).
 * {@snippet :
 * builder.useSystem(TransformationSystem.KEY, context -> new StandardTransformationSystem())
 *        .addTickPhase(TransformationSystem.KEY);
 *}
 * <p>
 * A transformation starts ({@link #checkTransformation}) when the unit has an owner, is complete, is on the map and transforms nothing, its
 * type lists a transformation into the type ({@link UnitProperties#TRANSFORMATIONS}, else {@link ActionVerdict#INVALID_TARGET}), the requirement
 * is met ({@link #checkRequirement}: the requirement system allows {@link RequirementAction#BUILD_UNIT} of the target type with the unit as
 * actor), the owner can pay the cost of the transformation, the site takes a unit that becomes a structure ({@link #takesSite}) and no listener
 * of {@link TransformationStartingEvent} refuses it. The checks and the payment use the game's {@link ProductionRules}.
 * <p>
 * A unit that becomes a structure checks the site at the position {@link #findSitePosition} gives, where it does not block itself
 * ({@link PlacementRules#checkSite(Unit, UnitType, int, int, Player)} with the unit as builder); it moves to its position on the site
 * ({@link #findUnitPosition}) and takes the target type when the transformation starts. Any other unit takes the target type when the
 * transformation completes. A started unit loses its orders ({@link #releaseOrders}) and stops where it is; a unit that has no order when its
 * transformation completes or is cancelled gets the idle order of its type ({@link OrderSystem#finishOrder}). A transformation takes its time in
 * ticks, at least one tick.
 * <p>
 * Cancelling turns the unit back into the type it had, which releases the site of a unit that became a structure, and refunds the refund share
 * of the cost ({@link #StandardTransformationSystem(int)}, the whole cost by default). A unit that leaves the game ({@link UnitRemovedEvent})
 * loses its transformation and its spent cost.
 * <p>
 * Determinism contract: the phase visits the units that are on the map ({@link Unit#isInWorld()}) in pool order; the system draws no random value
 * and allocates nothing after it is attached. Its state is in its unit columns, which the unit pool mixes into the state hash.
 */
public class StandardTransformationSystem implements TransformationSystem, TickPhase {
    /**
     * The unit column holding the type index of the type a unit had before its transformation plus one, {@code 0} for no transformation.
     */
    private static final @NotNull ColumnKey<IntColumn> PREVIOUS_TYPE = ColumnKey.ofInt("transformation.previous-type", 0, ColumnReset.ON_ALLOCATE);
    /**
     * The unit column holding the index of a unit's transformation in the transformations of the type it had before.
     */
    private static final @NotNull ColumnKey<IntColumn> TRANSFORMATION_INDEX = ColumnKey.ofInt("transformation.index", 0, ColumnReset.ON_ALLOCATE);
    /**
     * The unit column holding the ticks a unit's transformation still needs.
     */
    private static final @NotNull ColumnKey<IntColumn> REMAINING_TIME = ColumnKey.ofInt("transformation.remaining-time", 0, ColumnReset.ON_ALLOCATE);

    /**
     * The smallest number of ticks a transformation takes.
     */
    private static final int MINIMUM_TIME = 1;
    /**
     * The whole in percent.
     */
    private static final int PERCENT = 100;
    /**
     * The column value of no previous type.
     */
    private static final int NONE = 0;

    private static <T> @NotNull T requireAttached(@Nullable T value) {
        if (value == null) {
            throw Exceptions.newIllegalStateException("The standard transformation system is not attached.");
        }

        return value;
    }

    private final int refundPercent;

    private @Nullable ProductionRules rules;

    private @Nullable TypeTable<UnitType> unitTable;
    private @Nullable TypeRegistry<UnitType> unitTypes;

    private @Nullable EntityPool<Unit> units;
    private @Nullable UnitLifecycle lifecycle;
    private @Nullable ConstructionSystem construction;
    private @Nullable OrderSystem orders;
    private @Nullable MovementSystem movement;

    private @Nullable EventChannel<TransformationStartingEvent> starting;
    private @Nullable EventChannel<TransformationStartedEvent> started;
    private @Nullable EventChannel<TransformationCompletedEvent> completed;
    private @Nullable EventChannel<TransformationCancelledEvent> cancelled;

    private @Nullable IntColumn previousTypes;
    private @Nullable IntColumn transformationIndexes;
    private @Nullable IntColumn remainingTimes;

    private final @NotNull MutablePoint site;

    /**
     * Creates a {@link StandardTransformationSystem} instance that refunds the whole cost of a cancelled transformation.
     */
    public StandardTransformationSystem() {
        this(PERCENT);
    }

    /**
     * Creates a {@link StandardTransformationSystem} instance.
     *
     * @param refundPercent the share of its cost a cancelled transformation refunds, in percent, {@code 0} up to {@code 100}
     * @throws IllegalArgumentException if the share is outside {@code 0} to {@code 100}
     */
    public StandardTransformationSystem(int refundPercent) {
        this.refundPercent = StandardProductionSystem.requirePercent(refundPercent);

        this.rules = null;

        this.unitTable = null;
        this.unitTypes = null;

        this.units        = null;
        this.lifecycle    = null;
        this.construction = null;
        this.orders       = null;
        this.movement     = null;

        this.starting  = null;
        this.started   = null;
        this.completed = null;
        this.cancelled = null;

        this.previousTypes         = null;
        this.transformationIndexes = null;
        this.remainingTimes        = null;

        this.site = new MutablePoint();
    }

    /**
     * Checks whether a unit runs a transformation.
     *
     * @param unit the unit
     * @return {@code true} if the unit transforms, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean isTransforming(@NotNull Unit unit) {
        return requireAttached(this.previousTypes).get(unit.getIndex()) != NONE;
    }

    /**
     * Finds the transformation a unit runs.
     *
     * @param unit the unit
     * @return the transformation, or {@code null} if the unit runs none
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @Nullable Transformation findRunningTransformation(@NotNull Unit unit) {
        UnitType previousType = this.findPreviousType(unit);

        if (previousType == null) {
            return null;
        }

        List<Transformation> transformations = requireAttached(this.unitTable).get(UnitProperties.TRANSFORMATIONS, previousType);
        int index = requireAttached(this.transformationIndexes).get(unit.getIndex());

        return index < transformations.size() ? transformations.get(index) : null;
    }

    /**
     * Returns the ticks a unit's transformation still needs.
     *
     * @param unit the unit
     * @return the remaining ticks, {@code 0} without transformation
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getRemainingTime(@NotNull Unit unit) {
        return requireAttached(this.remainingTimes).get(unit.getIndex());
    }

    /**
     * Sets the ticks a unit's transformation still needs; the transformation completes in the next run of the phase once they reach {@code 0}.
     * Changes nothing for a unit that runs no transformation.
     *
     * @param unit the unit
     * @param time the remaining ticks, {@code 0} or more
     * @throws IllegalArgumentException if the ticks are negative
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public void setRemainingTime(@NotNull Unit unit, int time) {
        if (time < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid remaining time of a transformation: {0}", time);
        }

        if (this.isTransforming(unit)) {
            requireAttached(this.remainingTimes).set(unit.getIndex(), time);
        }
    }


    /**
     * Declares the columns this system keeps per entity; the game creates them in its pools after the columns of the game definition, in system
     * registration order. Called once per game, after every system is created and before the pools exist.
     * <p>
     * Declares the unit columns of this system: the previous type, the index of the transformation and the remaining time.
     *
     * @param registrar receives the columns
     */
    @Override
    public void declareColumns(@NotNull ColumnRegistrar registrar) {
        registrar.addColumn(Unit.KIND, PREVIOUS_TYPE);
        registrar.addColumn(Unit.KIND, TRANSFORMATION_INDEX);
        registrar.addColumn(Unit.KIND, REMAINING_TIME);
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Binds the production rules of the game ({@link ProductionRules}), the unit types, the unit pool with this system's columns, the unit
     * lifecycle, the construction system for its placement rules, the order system, the movement system if the game has one and the channels of
     * the transformation events, then listens to removed units ({@link #onUnitRemoved}).
     *
     * @param game the game
     * @throws IllegalArgumentException if the unit pool lacks a column of this system
     */
    @Override
    public void attach(@NotNull Game game) {
        EntityPool<Unit> pool = game.getPool(Unit.KIND);

        this.rules = new ProductionRules(game);

        this.unitTable = game.getContent().getTable(UnitType.KIND);
        this.unitTypes = game.getContent().getDefinition().getTypes(UnitType.KIND);

        this.units        = pool;
        this.lifecycle    = game.getUnitLifecycle();
        this.construction = game.getSystem(ConstructionSystem.KEY);
        this.orders       = game.getSystem(OrderSystem.KEY);
        this.movement     = game.findSystem(MovementSystem.KEY);

        this.starting  = game.getEvents().getChannel(TransformationStartingEvent.TYPE);
        this.started   = game.getEvents().getChannel(TransformationStartedEvent.TYPE);
        this.completed = game.getEvents().getChannel(TransformationCompletedEvent.TYPE);
        this.cancelled = game.getEvents().getChannel(TransformationCancelledEvent.TYPE);

        this.previousTypes         = pool.getColumn(PREVIOUS_TYPE);
        this.transformationIndexes = pool.getColumn(TRANSFORMATION_INDEX);
        this.remainingTimes        = pool.getColumn(REMAINING_TIME);

        game.getEvents().addListener(UnitRemovedEvent.TYPE, this::onUnitRemoved);
    }

    /**
     * Checks whether a unit may start transforming into a unit type for its owner, by the rules {@link #startTransformation} applies.
     * <p>
     * In this order: the unit has an owner, is complete, transforms nothing and is on the map, its type lists a transformation into the type, the
     * requirement, the cost, the site of a unit that becomes a structure, the listeners of {@link TransformationStartingEvent}.
     *
     * @param unit the unit
     * @param type the target type of one of the transformations of the unit's type
     * @return {@link ActionVerdict#ALLOWED} if the transformation would start, else why not
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull ActionVerdict checkTransformation(@NotNull Unit unit, @NotNull UnitType type) {
        Player owner = unit.findOwner();
        UnitType previousType = unit.findType();

        if (owner == null) {
            return ActionVerdict.NOT_OWNED;
        }

        if (!unit.isComplete()) {
            return ActionVerdict.NOT_COMPLETE;
        }

        if (this.isTransforming(unit)) {
            return ActionVerdict.BUSY;
        }

        if (!unit.isInWorld()) {
            return ActionVerdict.UNSUPPORTED;
        }

        int index = previousType != null ? this.findTransformationIndex(previousType, type) : TypeRegistry.NO_INDEX;

        if (previousType == null || index == TypeRegistry.NO_INDEX) {
            return ActionVerdict.INVALID_TARGET;
        }

        ProductionRules attachedRules = requireAttached(this.rules);
        Transformation transformation = requireAttached(this.unitTable).get(UnitProperties.TRANSFORMATIONS, previousType).get(index);
        ActionVerdict verdict = this.checkRequirement(unit, owner, transformation);

        if (verdict.isAllowed()) {
            verdict = attachedRules.checkCost(owner, transformation.getCost());
        }

        if (verdict.isAllowed() && this.takesSite(previousType, transformation)) {
            PlacementRules placementRules = requireAttached(this.construction).getPlacementRules();
            MutablePoint position = this.site;

            this.findSitePosition(unit, transformation, position);

            verdict = placementRules.checkSite(unit, type, position.getX(), position.getY(), null);
        }

        if (verdict.isAllowed()) {
            verdict = TransformationStartingEvent.askListeners(requireAttached(this.starting), unit, previousType, transformation);
        }

        return verdict;
    }

    /**
     * Starts transforming a unit into a unit type after checking it ({@link #checkTransformation}) and spending its cost.
     * <p>
     * The unit loses its orders and stops where it is. A unit that becomes a structure moves to its site and takes the target type at once.
     *
     * @param unit the unit
     * @param type the target type of one of the transformations of the unit's type
     * @return {@link ActionVerdict#ALLOWED} if the transformation started, else why not, and nothing changed
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull ActionVerdict startTransformation(@NotNull Unit unit, @NotNull UnitType type) {
        ActionVerdict verdict = this.checkTransformation(unit, type);
        Player owner = unit.findOwner();
        UnitType previousType = unit.findType();

        if (!verdict.isAllowed() || owner == null || previousType == null) {
            return verdict;
        }

        int transformationIndex = this.findTransformationIndex(previousType, type);
        Transformation transformation = requireAttached(this.unitTable).get(UnitProperties.TRANSFORMATIONS, previousType).get(transformationIndex);
        MovementSystem attachedMovement = this.movement;
        int index = unit.getIndex();

        requireAttached(this.rules).spend(owner, transformation.getCost());

        requireAttached(this.previousTypes).set(index, requireAttached(this.unitTypes).requireIndex(previousType) + 1);
        requireAttached(this.transformationIndexes).set(index, transformationIndex);
        requireAttached(this.remainingTimes).set(index, Math.max(MINIMUM_TIME, transformation.getTime()));

        this.releaseOrders(unit, transformation);

        if (attachedMovement != null) {
            attachedMovement.stop(unit);
        }

        if (this.takesSite(previousType, transformation)) {
            MutablePoint position = this.site;

            this.findSitePosition(unit, transformation, position);
            this.findUnitPosition(unit, transformation, position.getX(), position.getY(), position);

            if (attachedMovement != null && (position.getX() != unit.getPositionX() || position.getY() != unit.getPositionY())) {
                attachedMovement.place(unit, position.getX(), position.getY());
            }

            requireAttached(this.lifecycle).setType(unit, type);
        }

        EventChannel<TransformationStartedEvent> channel = requireAttached(this.started);

        if (channel.isListened()) {
            TransformationStartedEvent event = channel.prepare();

            event.set(unit, previousType, transformation);
            channel.publish(event);
        }

        return verdict;
    }

    /**
     * Cancels the transformation of a unit: the unit becomes the type it had before the transformation started.
     * <p>
     * Refunds the refund share of the transformation's cost to the unit's owner and gives a unit without order the idle order of its type.
     *
     * @param unit the unit
     * @return {@code true} if a transformation was cancelled, {@code false} if the unit runs none
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean cancelTransformation(@NotNull Unit unit) {
        UnitType previousType = this.findPreviousType(unit);
        Transformation transformation = this.findRunningTransformation(unit);
        Player owner = unit.findOwner();

        if (previousType == null || transformation == null) {
            return false;
        }

        if (owner != null) {
            requireAttached(this.rules).refund(owner, transformation.getCost(), this.refundPercent);
        }

        this.clearTransformation(unit.getIndex());

        requireAttached(this.lifecycle).setType(unit, previousType);
        this.giveIdleOrder(unit);

        EventChannel<TransformationCancelledEvent> channel = requireAttached(this.cancelled);

        if (channel.isListened()) {
            TransformationCancelledEvent event = channel.prepare();

            event.set(unit, previousType, transformation);
            channel.publish(event);
        }

        return true;
    }

    /**
     * Ends the transformation of the unit; its spent cost is lost.
     *
     * @param event the event of the removed unit
     * @throws IllegalStateException if the system is not attached
     */
    protected void onUnitRemoved(@NotNull UnitRemovedEvent event) {
        Unit unit = event.getUnit();

        this.clearTransformation(unit.getIndex());
    }

    /**
     * Runs this phase of the current tick.
     * <p>
     * Advances the transformation of every unit on the map by one tick, in pool order, and completes the transformations whose time is over; a
     * unit without order gets the idle order of its new type.
     *
     * @param game the game
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void run(@NotNull Game game) {
        EntityPool<Unit> pool = requireAttached(this.units);

        for (Unit unit = pool.findFirstUsed(); unit != null; unit = pool.findNextUsed(unit)) {
            if (unit.isInWorld() && this.isTransforming(unit)) {
                this.updateTransformation(unit);
            }
        }
    }


    /**
     * Checks the requirement of a transformation. A game whose transformations need something else than the training or the construction of their
     * target type overrides this method.
     * <p>
     * The default is the requirement system's result for {@link RequirementAction#BUILD_UNIT} of the target type with the unit as actor.
     *
     * @param unit           the unit, of the type before the transformation
     * @param owner          the owner of the unit
     * @param transformation the transformation
     * @return {@link ActionVerdict#ALLOWED} if the requirement is met, else why not
     * @throws IllegalStateException if the system is not attached
     */
    protected @NotNull ActionVerdict checkRequirement(@NotNull Unit unit, @NotNull Player owner, @NotNull Transformation transformation) {
        return requireAttached(this.rules).checkRequirement(RequirementAction.BUILD_UNIT, transformation.getTarget(), owner, unit);
    }

    /**
     * Checks whether a transformation takes a site: a unit of a type that is no structure becomes a structure.
     *
     * @param previousType   the type of the unit before the transformation
     * @param transformation the transformation
     * @return {@code true} if the unit checks a site and takes the target type when the transformation starts, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    protected boolean takesSite(@NotNull UnitType previousType, @NotNull Transformation transformation) {
        TypeTable<UnitType> table = requireAttached(this.unitTable);
        UnitType target = transformation.getTarget();

        return !table.has(UnitProperties.TAGS, previousType, UnitTag.STRUCTURE) && table.has(UnitProperties.TAGS, target, UnitTag.STRUCTURE);
    }

    /**
     * Finds the center of the site a unit that becomes a structure takes. A game whose structures line up differently, such as by the edges of
     * their collision boxes on the site grid, overrides this method.
     * <p>
     * The default is the unit's position.
     *
     * @param unit           the unit, of the type before the transformation
     * @param transformation the transformation
     * @param position       receives the center of the site
     */
    protected void findSitePosition(@NotNull Unit unit, @NotNull Transformation transformation, @NotNull MutablePoint position) {
        position.set(unit.getPositionX(), unit.getPositionY());
    }

    /**
     * Finds the position a unit that becomes a structure takes on its site. A game with structures whose collision box does not lie around the
     * center of their footprint overrides this method.
     * <p>
     * The default is the center of the site.
     *
     * @param unit           the unit, of the type before the transformation
     * @param transformation the transformation
     * @param siteX          the x coordinate of the center of the site
     * @param siteY          the y coordinate of the center of the site
     * @param position       receives the position of the unit
     */
    protected void findUnitPosition(@NotNull Unit unit, @NotNull Transformation transformation, int siteX, int siteY,
                                    @NotNull MutablePoint position) {
        position.set(siteX, siteY);
    }

    /**
     * Releases the orders of a unit whose transformation starts. A game whose units go on with their orders after a transformation, such as the
     * queued ones, overrides this method.
     * <p>
     * The default removes the current order and the queued ones ({@link OrderSystem#removeOrders}).
     *
     * @param unit           the unit, of the type before the transformation
     * @param transformation the transformation
     * @throws IllegalStateException if the system is not attached
     */
    protected void releaseOrders(@NotNull Unit unit, @NotNull Transformation transformation) {
        requireAttached(this.orders).removeOrders(unit);
    }

    private void updateTransformation(@NotNull Unit unit) {
        IntColumn remaining = requireAttached(this.remainingTimes);
        int index = unit.getIndex();

        remaining.set(index, Math.max(0, remaining.get(index) - 1));

        if (remaining.get(index) > 0) {
            return;
        }

        UnitType previousType = this.findPreviousType(unit);
        Transformation transformation = this.findRunningTransformation(unit);

        this.clearTransformation(index);

        if (previousType == null || transformation == null) {
            return;
        }

        requireAttached(this.lifecycle).setType(unit, transformation.getTarget());
        this.giveIdleOrder(unit);

        EventChannel<TransformationCompletedEvent> channel = requireAttached(this.completed);

        if (channel.isListened()) {
            TransformationCompletedEvent event = channel.prepare();

            event.set(unit, previousType, transformation);
            channel.publish(event);
        }
    }

    /**
     * Finds the type a unit had before its transformation.
     *
     * @return the type, or {@code null} if the unit runs no transformation
     */
    private @Nullable UnitType findPreviousType(@NotNull Unit unit) {
        int value = requireAttached(this.previousTypes).get(unit.getIndex());

        return value != NONE ? requireAttached(this.unitTypes).get(value - 1) : null;
    }

    /**
     * Finds the index of the first transformation of a unit type into a target type.
     *
     * @return the index in the transformations of the unit type, or {@link TypeRegistry#NO_INDEX} if it lists none into the target type
     */
    private int findTransformationIndex(@NotNull UnitType type, @NotNull UnitType target) {
        List<Transformation> transformations = requireAttached(this.unitTable).get(UnitProperties.TRANSFORMATIONS, type);

        for (int index = 0; index < transformations.size(); index++) {
            if (transformations.get(index).getTarget() == target) {
                return index;
            }
        }

        return TypeRegistry.NO_INDEX;
    }

    /**
     * Gives a unit that has no order the idle order of its type; a unit that got an order during its transformation keeps it.
     */
    private void giveIdleOrder(@NotNull Unit unit) {
        OrderSystem attachedOrders = requireAttached(this.orders);

        if (attachedOrders.findOrderType(unit) == null) {
            attachedOrders.finishOrder(unit);
        }
    }

    private void clearTransformation(int index) {
        requireAttached(this.previousTypes).set(index, NONE);
        requireAttached(this.transformationIndexes).set(index, 0);
        requireAttached(this.remainingTimes).set(index, 0);
    }
}
