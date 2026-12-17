package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.combat.PatrolBehavior;
import org.fogofwarlabs.sc4j.engine.content.definition.OrderProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.content.value.OrderTargetKind;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityAllocator;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityRefColumn;
import org.fogofwarlabs.sc4j.engine.entity.pool.StandardSlotPolicy;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycleListener;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.pool.PoolCapacityKey;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * Keeps the orders of units in unit columns it declares and runs their {@link OrderBehavior}s: the engine default {@link OrderSystem}. It runs
 * as the order phase ({@link #run}), or a mod's own unit phase calls {@link #update} for each unit.
 * {@snippet :
 * builder.useSystem(OrderSystem.KEY, context -> new StandardOrderSystem((game, behaviors) -> behaviors.register(move, moveBehavior)))
 *        .setPoolCapacity(StandardOrderSystem.QUEUED_ORDERS, 400)
 *        .addTickPhase(OrderSystem.KEY);
 *}
 * <p>
 * An issued order is checked by the validator ({@link StandardOrderValidator} by default); an assigned order is not. A replacing order empties
 * the unit's queue and becomes current. A queued order is appended to the queue from the pool of queued orders, whose capacity is the pool capacity
 * {@link #QUEUED_ORDERS}. Of a target the system keeps what the order type's {@link OrderProperties#TARGET_KIND} takes:
 * <ul>
 *     <li>{@link OrderTargetKind#NONE}: nothing; the target point is the unit's position;</li>
 *     <li>{@link OrderTargetKind#POINT}: the point; a unit target stands for its position;</li>
 *     <li>otherwise the point and the unit; a unit target without a point stands at the unit's position.</li>
 * </ul>
 * A target of nothing aims at the unit's position. The content operand is kept for the current and each queued order
 * ({@link #findOrderOperand}).
 * <p>
 * Finishing the current order makes the first queued order current or, with an empty queue, the idle order of the unit's type
 * ({@link UnitProperties#IDLE_ORDER}) at the unit's position. An order that becomes current is started ({@link OrderBehavior#start}). The update
 * runs the behavior of the current order type; a unit without order type or behavior does nothing.
 * <p>
 * On the unit lifecycle ({@link UnitLifecycleListener}), a completed unit gets its idle order, a unit that changes owner loses its orders and
 * gets its idle order, and a removed unit loses its orders ({@link #removeOrders}).
 * <p>
 * As a phase, the system updates every allocated unit in ascending pool slot order; a unit freed during the phase before its turn is skipped,
 * a unit allocated during the phase in a later pool slot is updated.
 * <p>
 * Determinism contract: the operations change only the named unit's order columns and the pool of queued orders, in call order; they draw no
 * random value and allocate nothing. A freed queued order is reused first. The order columns are part of the unit pool's hash and snapshot; the
 * system hashes and snapshots its pool of queued orders.
 */
public final class StandardOrderSystem implements OrderSystem, UnitLifecycleListener, StateHashContributor, SnapshotContributor, TickPhase {
    /**
     * The pool capacity of the queued orders of a game.
     */
    public static final @NotNull PoolCapacityKey QUEUED_ORDERS = new PoolCapacityKey("queued-orders");

    /**
     * The unit column of the index of the current order type, {@link TypeRegistry#NO_INDEX} for none.
     */
    private static final @NotNull ColumnKey<IntColumn> ORDER_TYPE = ColumnKey.ofInt("order.type", TypeRegistry.NO_INDEX, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> ORDER_TARGET_X = ColumnKey.ofInt("order.target-x", 0, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> ORDER_TARGET_Y = ColumnKey.ofInt("order.target-y", 0, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<EntityRefColumn<Unit>> ORDER_TARGET_UNIT = EntityRefColumn.key("order.target-unit", Unit.KIND,
                                                                                                           ColumnReset.ON_ALLOCATE);
    /**
     * The unit column of the index of the current order's operand kind among the content's kinds, {@link TypeRegistry#NO_INDEX} for no operand.
     */
    private static final @NotNull ColumnKey<IntColumn> ORDER_OPERAND_KIND = ColumnKey.ofInt("order.operand-kind", TypeRegistry.NO_INDEX,
                                                                                            ColumnReset.ON_ALLOCATE);
    /**
     * The unit column of the index of the current order's operand in the registry of its kind, {@link TypeRegistry#NO_INDEX} for no operand.
     */
    private static final @NotNull ColumnKey<IntColumn> ORDER_OPERAND = ColumnKey.ofInt("order.operand", TypeRegistry.NO_INDEX,
                                                                                       ColumnReset.ON_ALLOCATE);
    /**
     * The unit column of the pool slot of the first queued order, {@link QueuedOrder#NONE} for an empty queue.
     */
    private static final @NotNull ColumnKey<IntColumn> FIRST_ORDER = ColumnKey.ofInt("order.first-queued", QueuedOrder.NONE, ColumnReset.ON_ALLOCATE);
    /**
     * The unit column of the pool slot of the last queued order, {@link QueuedOrder#NONE} for an empty queue.
     */
    private static final @NotNull ColumnKey<IntColumn> LAST_ORDER = ColumnKey.ofInt("order.last-queued", QueuedOrder.NONE, ColumnReset.ON_ALLOCATE);

    /**
     * The column of the pool of queued orders that holds the target unit of each queued order.
     */
    private static final @NotNull ColumnKey<EntityRefColumn<Unit>> QUEUED_TARGET_UNIT = EntityRefColumn.key("order.queued-target-unit", Unit.KIND,
                                                                                                            ColumnReset.ON_ALLOCATE);
    /**
     * The column of the pool of queued orders that holds the index of each queued order's operand kind, {@link TypeRegistry#NO_INDEX} for none.
     */
    private static final @NotNull ColumnKey<IntColumn> QUEUED_OPERAND_KIND = ColumnKey.ofInt("order.queued-operand-kind", TypeRegistry.NO_INDEX,
                                                                                             ColumnReset.ON_ALLOCATE);
    /**
     * The column of the pool of queued orders that holds the index of each queued order's operand in its kind, {@link TypeRegistry#NO_INDEX} for
     * none.
     */
    private static final @NotNull ColumnKey<IntColumn> QUEUED_OPERAND = ColumnKey.ofInt("order.queued-operand", TypeRegistry.NO_INDEX,
                                                                                        ColumnReset.ON_ALLOCATE);

    /**
     * Carries the game, the order system and the scratch target to a behavior.
     */
    private static final class Context implements OrderContext {
        private final @NotNull Game game;
        private final @NotNull OrderSystem orders;

        private final @NotNull MutableOrderTarget scratchTarget;

        private Context(@NotNull Game game, @NotNull OrderSystem orders) {
            this.game   = game;
            this.orders = orders;

            this.scratchTarget = new MutableOrderTarget();
        }

        /**
         * @return the game whose order system runs the behavior
         */
        @Override
        public @NotNull Game getGame() {
            return this.game;
        }

        /**
         * @return the order system that runs the behavior
         */
        @Override
        public @NotNull OrderSystem getOrders() {
            return this.orders;
        }

        /**
         * @return a reusable target for an order the behavior assigns or issues during the call; the order system copies what it keeps
         */
        @Override
        public @NotNull MutableOrderTarget getScratchTarget() {
            return this.scratchTarget;
        }
    }

    private static <T> @NotNull T requireAttached(@Nullable T value) {
        if (value == null) {
            throw Exceptions.newIllegalStateException("The standard order system is not attached.");
        }

        return value;
    }

    /**
     * Returns the x coordinate the system keeps of a target: the unit's own for a target of nothing or a kind that takes no point, else the
     * target's.
     */
    private static int getTargetX(@NotNull OrderTargetKind kind, @NotNull Unit unit, @NotNull OrderTarget target) {
        return kind.takesPoint() && !target.isNone() ? target.getX() : unit.getPositionX();
    }

    /**
     * Returns the y coordinate the system keeps of a target, like {@link #getTargetX}.
     */
    private static int getTargetY(@NotNull OrderTargetKind kind, @NotNull Unit unit, @NotNull OrderTarget target) {
        return kind.takesPoint() && !target.isNone() ? target.getY() : unit.getPositionY();
    }

    private static @Nullable Unit getTargetUnit(@NotNull OrderTargetKind kind, @NotNull OrderTarget target) {
        return kind.takesUnit() ? target.getUnit() : null;
    }

    private final @NotNull BiConsumer<@NotNull Game, @NotNull OrderRegistry<OrderBehavior<OrderContext>>> registration;
    private final @NotNull Function<@NotNull Game, @NotNull OrderValidator> validatorFactory;

    private @Nullable EntityPool<Unit> units;
    private @Nullable ContentDefinition content;
    private @Nullable TypeRegistry<OrderType> orderTypes;
    private @NotNull OrderTargetKind @Nullable [] targetKinds;
    private @Nullable TypeTable<UnitType> unitTypes;

    private @Nullable OrderRegistry<OrderBehavior<OrderContext>> behaviors;
    private @Nullable OrderValidator validator;
    private @Nullable Context context;

    private @Nullable IntColumn currentTypes;
    private @Nullable IntColumn targetsX;
    private @Nullable IntColumn targetsY;
    private @Nullable EntityRefColumn<Unit> targetUnits;
    private @Nullable IntColumn operandKinds;
    private @Nullable IntColumn operands;

    private @Nullable IntColumn firstOrders;
    private @Nullable IntColumn lastOrders;

    private @Nullable EntityAllocator<QueuedOrder> queuedOrders;
    private @Nullable EntityRefColumn<Unit> queuedTargetUnits;
    private @Nullable IntColumn queuedOperandKinds;
    private @Nullable IntColumn queuedOperands;

    /**
     * Creates a {@link StandardOrderSystem} instance that checks orders with {@link StandardOrderValidator}.
     *
     * @param registration registers the behaviors of the order types when the system is attached ({@link #attach})
     */
    public StandardOrderSystem(@NotNull BiConsumer<@NotNull Game, @NotNull OrderRegistry<OrderBehavior<OrderContext>>> registration) {
        this(registration, StandardOrderValidator::new);
    }

    /**
     * Creates a {@link StandardOrderSystem} instance.
     *
     * @param registration     registers the behaviors of the order types when the system is attached ({@link #attach})
     * @param validatorFactory creates the validator of issued orders when the system is attached
     */
    public StandardOrderSystem(@NotNull BiConsumer<@NotNull Game, @NotNull OrderRegistry<OrderBehavior<OrderContext>>> registration,
                               @NotNull Function<@NotNull Game, @NotNull OrderValidator> validatorFactory) {
        this.registration     = registration;
        this.validatorFactory = validatorFactory;

        this.units       = null;
        this.content     = null;
        this.orderTypes  = null;
        this.targetKinds = null;
        this.unitTypes   = null;

        this.behaviors = null;
        this.validator = null;
        this.context   = null;

        this.currentTypes = null;
        this.targetsX     = null;
        this.targetsY     = null;
        this.targetUnits  = null;
        this.operandKinds = null;
        this.operands     = null;

        this.firstOrders = null;
        this.lastOrders  = null;

        this.queuedOrders       = null;
        this.queuedTargetUnits  = null;
        this.queuedOperandKinds = null;
        this.queuedOperands     = null;
    }

    /**
     * @return the frozen registry of the behaviors, over the order types of the game content
     * @throws IllegalStateException if the system is not attached
     */
    public @NotNull OrderRegistry<OrderBehavior<OrderContext>> getBehaviors() {
        return requireAttached(this.behaviors);
    }

    /**
     * @return the number of queued orders the pool can still hand out, {@code 0} before the system is attached
     */
    public int getFreeOrderCount() {
        EntityAllocator<QueuedOrder> allocator = this.queuedOrders;

        return allocator != null ? allocator.getPool().getCapacity() - allocator.getPool().getAllocatedCount() : 0;
    }

    /**
     * Returns the order a unit idles with: the idle order of its type.
     *
     * @param unit the unit
     * @return the idle order type, or {@code null} if the unit has no type or its type has no idle order
     * @throws IllegalStateException if the system is not attached
     */
    public @Nullable OrderType getIdleOrder(@NotNull Unit unit) {
        TypeTable<UnitType> attachedUnitTypes = requireAttached(this.unitTypes);
        UnitType type = unit.getType();

        return type != null ? attachedUnitTypes.get(UnitProperties.IDLE_ORDER, type) : null;
    }

    /**
     * Returns the current order type of a unit.
     *
     * @param unit the unit
     * @return the order type, or {@code null} if the unit has no order
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @Nullable OrderType getOrderType(@NotNull Unit unit) {
        return requireAttached(this.orderTypes).resolve(requireAttached(this.currentTypes).get(unit.getIndex()));
    }

    /**
     * Returns the horizontal map position of the target of a unit's current order.
     *
     * @param unit the unit
     * @return the x coordinate of the target point
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getOrderTargetX(@NotNull Unit unit) {
        return requireAttached(this.targetsX).get(unit.getIndex());
    }

    /**
     * Returns the vertical map position of the target of a unit's current order.
     *
     * @param unit the unit
     * @return the y coordinate of the target point
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getOrderTargetY(@NotNull Unit unit) {
        return requireAttached(this.targetsY).get(unit.getIndex());
    }

    /**
     * Returns the target unit of a unit's current order.
     *
     * @param unit the unit
     * @return the target unit, or {@code null} for a point target or a removed target unit
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @Nullable Unit getOrderTargetUnit(@NotNull Unit unit) {
        return requireAttached(this.targetUnits).get(unit.getIndex());
    }

    /**
     * Finds the content operand of a unit's current order ({@link OrderTarget#getOperand()}).
     * <p>
     * An idle order has no operand.
     *
     * @param unit the unit
     * @return the operand, or {@code null} if the current order has none
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @Nullable ContentType findOrderOperand(@NotNull Unit unit) {
        int index = unit.getIndex();

        return this.resolveOperand(requireAttached(this.operandKinds).get(index), requireAttached(this.operands).get(index));
    }

    /**
     * Moves the target point of a unit's current order.
     *
     * @param unit    the unit
     * @param targetX the x coordinate of the new target point
     * @param targetY the y coordinate of the new target point
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void setOrderTarget(@NotNull Unit unit, int targetX, int targetY) {
        requireAttached(this.targetsX).set(unit.getIndex(), targetX);
        requireAttached(this.targetsY).set(unit.getIndex(), targetY);
    }

    /**
     * Sets the target unit of a unit's current order.
     *
     * @param unit       the unit
     * @param targetUnit the new target unit, or {@code null} for the target point
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void setOrderTargetUnit(@NotNull Unit unit, @Nullable Unit targetUnit) {
        requireAttached(this.targetUnits).set(unit.getIndex(), targetUnit);
    }

    /**
     * Returns the number of orders queued after a unit's current order.
     *
     * @param unit the unit
     * @return the number of queued orders
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getQueuedOrderCount(@NotNull Unit unit) {
        EntityPool<QueuedOrder> pool = requireAttached(this.queuedOrders).getPool();
        int count = 0;

        for (int slot = requireAttached(this.firstOrders).get(unit.getIndex()); slot != QueuedOrder.NONE; slot = pool.get(slot).getNext()) {
            count++;
        }

        return count;
    }


    /**
     * Declares the columns this system keeps per entity; the game creates them in its pools after the columns of the game definition, in system
     * registration order. Called once per game, after every system is created and before the pools exist.
     * <p>
     * Declares the order columns of the units: the current order type, target point, target unit and operand, the ends of the queue, and the
     * patrol origin of the engine's {@link PatrolBehavior}.
     *
     * @param registrar receives the columns
     */
    @Override
    public void declareColumns(@NotNull ColumnRegistrar registrar) {
        for (ColumnKey<?> key : List.of(ORDER_TYPE, ORDER_TARGET_X, ORDER_TARGET_Y, ORDER_TARGET_UNIT, ORDER_OPERAND_KIND, ORDER_OPERAND,
                                        FIRST_ORDER, LAST_ORDER,
                                        PatrolBehavior.PATROL_ORIGIN_X, PatrolBehavior.PATROL_ORIGIN_Y)) {
            registrar.addColumn(Unit.KIND, key);
        }
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Registers and freezes the behaviors, creates the validator, binds the order columns of the units and creates the pool of queued orders
     * with the game's pool capacity {@link #QUEUED_ORDERS}.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
        ContentDefinition definition = game.getContent().getDefinition();
        TypeRegistry<OrderType> attachedOrderTypes = definition.getTypes(OrderType.KIND);
        OrderRegistry<OrderBehavior<OrderContext>> registry = new OrderRegistry<>(attachedOrderTypes);

        this.registration.accept(game, registry);
        registry.freeze();

        TypeTable<OrderType> orderTable = game.getContent().getTable(OrderType.KIND);
        OrderTargetKind[] kinds = new OrderTargetKind[attachedOrderTypes.getCount()];

        for (int index = 0; index < kinds.length; index++) {
            kinds[index] = orderTable.get(OrderProperties.TARGET_KIND, attachedOrderTypes.get(index));
        }

        EntityPool<Unit> unitPool = game.getPool(Unit.KIND);
        EntityAllocator<QueuedOrder> queuedAllocator = new EntityAllocator<>(game.getPoolCapacities().get(QUEUED_ORDERS), QueuedOrder::new,
                                                                             StandardSlotPolicy.REUSE_RECENT,
                                                                             List.of(QUEUED_TARGET_UNIT, QUEUED_OPERAND_KIND, QUEUED_OPERAND));

        this.units       = unitPool;
        this.content     = definition;
        this.orderTypes  = attachedOrderTypes;
        this.targetKinds = kinds;
        this.unitTypes   = game.getContent().getTable(UnitType.KIND);

        this.behaviors = registry;
        this.validator = this.validatorFactory.apply(game);
        this.context   = new Context(game, this);

        this.currentTypes = unitPool.getColumn(ORDER_TYPE);
        this.targetsX     = unitPool.getColumn(ORDER_TARGET_X);
        this.targetsY     = unitPool.getColumn(ORDER_TARGET_Y);
        this.targetUnits  = unitPool.getColumn(ORDER_TARGET_UNIT);
        this.operandKinds = unitPool.getColumn(ORDER_OPERAND_KIND);
        this.operands     = unitPool.getColumn(ORDER_OPERAND);

        this.firstOrders = unitPool.getColumn(FIRST_ORDER);
        this.lastOrders  = unitPool.getColumn(LAST_ORDER);

        this.queuedOrders       = queuedAllocator;
        this.queuedTargetUnits  = queuedAllocator.getPool().getColumn(QUEUED_TARGET_UNIT);
        this.queuedOperandKinds = queuedAllocator.getPool().getColumn(QUEUED_OPERAND_KIND);
        this.queuedOperands     = queuedAllocator.getPool().getColumn(QUEUED_OPERAND);

        this.queuedTargetUnits.bind(unitPool);
    }

    /**
     * Checks whether a unit may take an order by the system's {@link OrderValidator}, without giving it.
     *
     * @param request   the request of the order
     * @param unit      the unit
     * @param orderType the order type
     * @param target    what the order is aimed at, with its operand
     * @param queued    whether the order would be appended after the unit's orders instead of replacing them
     * @return {@link ActionVerdict#ALLOWED} if the unit would take the order, else why not
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull ActionVerdict checkOrder(@NotNull ActionRequest request, @NotNull Unit unit, @NotNull OrderType orderType,
                                             @NotNull OrderTarget target, boolean queued) {
        return requireAttached(this.validator).check(request, unit, orderType, target, queued);
    }

    /**
     * Gives a unit an order after checking it ({@link #checkOrder}). The order replaces the unit's orders and becomes current, or with
     * {@code queued} is appended after them. A preview request ({@link ActionRequest#isPreview()}) is only checked and changes nothing.
     * <p>
     * A replacing order starts. A queued order is not queued when the pool of queued orders is full; a preview reports that too.
     *
     * @param request   the request of the order
     * @param unit      the unit
     * @param orderType the order type
     * @param target    what the order is aimed at, with its operand
     * @param queued    whether the order is appended after the unit's orders instead of replacing them
     * @return {@link ActionVerdict#ALLOWED} if the order was given (or would be, for a preview), {@link ActionVerdict#QUEUE_FULL} if no queued order is left, else why not
     * @throws IllegalArgumentException if the order is given and the target's operand is not registered in the game content
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public @NotNull ActionVerdict issue(@NotNull ActionRequest request, @NotNull Unit unit, @NotNull OrderType orderType, @NotNull OrderTarget target,
                                        boolean queued) {
        ActionVerdict verdict = this.checkOrder(request, unit, orderType, target, queued);

        if (!verdict.isAllowed()) {
            return verdict;
        }

        if (request.isPreview()) {
            return queued && !this.hasQueueRoom() ? ActionVerdict.QUEUE_FULL : verdict;
        }

        if (queued) {
            return this.appendOrder(unit, orderType, target) ? verdict : ActionVerdict.QUEUE_FULL;
        }

        this.replaceOrders(unit, orderType, target);

        return verdict;
    }

    /**
     * Checks whether a unit would take an order chosen by the game's rules ({@link #assignOrder(Unit, OrderType, OrderTarget, boolean)}), without
     * giving it and without the validator. It answers a preview of
     * {@link PlayerActions#assignOrder(ActionRequest, Unit, OrderType, OrderTarget, boolean)}.
     * <p>
     * A replacing order is always taken; a queued order is not when the pool of queued orders is full.
     *
     * @param unit      the unit
     * @param orderType the order type
     * @param target    what the order is aimed at, with its operand
     * @param queued    whether the order would be appended after the unit's orders instead of replacing them
     * @return {@link ActionVerdict#ALLOWED} if the unit would take the order, {@link ActionVerdict#QUEUE_FULL} if no queued order is left
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull ActionVerdict checkAssignment(@NotNull Unit unit, @NotNull OrderType orderType, @NotNull OrderTarget target, boolean queued) {
        requireAttached(this.behaviors);

        return queued && !this.hasQueueRoom() ? ActionVerdict.QUEUE_FULL : ActionVerdict.ALLOWED;
    }

    /**
     * Gives a unit an order chosen by the game's rules, without checking it. The order replaces the unit's orders and becomes current, or with
     * {@code queued} is appended after them by the system's queue rules.
     * <p>
     * A replacing order starts. A queued order is not queued when the pool of queued orders is full.
     *
     * @param unit      the unit
     * @param orderType the order type
     * @param target    what the order is aimed at, with its operand
     * @param queued    whether the order is appended after the unit's orders instead of replacing them
     * @return {@link ActionVerdict#ALLOWED} if the unit took the order, {@link ActionVerdict#QUEUE_FULL} if no queued order is left
     * @throws IllegalArgumentException if the target's operand is not registered in the game content
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public @NotNull ActionVerdict assignOrder(@NotNull Unit unit, @NotNull OrderType orderType, @NotNull OrderTarget target, boolean queued) {
        requireAttached(this.behaviors);

        if (queued) {
            return this.appendOrder(unit, orderType, target) ? ActionVerdict.ALLOWED : ActionVerdict.QUEUE_FULL;
        }

        this.replaceOrders(unit, orderType, target);

        return ActionVerdict.ALLOWED;
    }

    /**
     * Ends a unit's current order; the next queued order, or the idle order of the unit's type, becomes current.
     * <p>
     * The first queued order returns to the pool once it is current; the idle order targets the unit's position, without operand. The new
     * current order starts.
     *
     * @param unit the unit
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void finishOrder(@NotNull Unit unit) {
        requireAttached(this.behaviors);

        EntityPool<QueuedOrder> pool = requireAttached(this.queuedOrders).getPool();
        IntColumn first = requireAttached(this.firstOrders);
        int index = unit.getIndex();
        int firstSlot = first.get(index);

        if (firstSlot == QueuedOrder.NONE) {
            this.setCurrentOrder(unit, this.getIdleOrder(unit),
                                 unit.getPositionX(), unit.getPositionY(), null,
                                 TypeRegistry.NO_INDEX, TypeRegistry.NO_INDEX);
            this.startOrder(unit);

            return;
        }

        QueuedOrder order = pool.get(firstSlot);
        int next = order.getNext();

        first.set(index, next);

        if (next == QueuedOrder.NONE) {
            requireAttached(this.lastOrders).set(index, QueuedOrder.NONE);
        } else {
            pool.get(next).setPrevious(QueuedOrder.NONE);
        }

        this.setCurrentOrder(unit, order.getType(),
                             order.getTargetX(), order.getTargetY(), requireAttached(this.queuedTargetUnits).get(firstSlot),
                             requireAttached(this.queuedOperandKinds).get(firstSlot), requireAttached(this.queuedOperands).get(firstSlot));
        this.freeOrder(order);
        this.startOrder(unit);
    }

    /**
     * Runs the current order of one unit for one tick.
     * <p>
     * Runs the behavior of the unit's current order type, if it has one.
     *
     * @param unit the unit
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void update(@NotNull Unit unit) {
        OrderRegistry<OrderBehavior<OrderContext>> registry = requireAttached(this.behaviors);
        Context dispatch = requireAttached(this.context);
        OrderType orderType = this.getOrderType(unit);

        if (orderType == null) {
            return;
        }

        OrderBehavior<OrderContext> behavior = registry.find(orderType);

        if (behavior == null) {
            return;
        }

        behavior.update(dispatch, unit);
    }

    /**
     * Runs this phase of the current tick.
     * <p>
     * Updates every allocated unit of the pool in ascending pool slot order.
     *
     * @param game the game
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void run(@NotNull Game game) {
        EntityPool<Unit> pool = requireAttached(this.units);

        for (int index = 1; index <= pool.getCapacity(); index++) {
            if (pool.isAllocated(index)) {
                this.update(pool.get(index));
            }
        }
    }

    /**
     * Removes the current and the queued orders of a unit; the queued orders return to the order pool.
     * <p>
     * The current order becomes no order type, target point {@code (0, 0)}, no target unit and no operand.
     *
     * @param unit the unit
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void removeOrders(@NotNull Unit unit) {
        requireAttached(this.behaviors);

        this.clearQueue(unit);
        this.setCurrentOrder(unit, null, 0, 0, null, TypeRegistry.NO_INDEX, TypeRegistry.NO_INDEX);
    }

    /**
     * Called when a unit is complete ({@link UnitLifecycleState#COMPLETE}).
     * <p>
     * Gives the unit its idle order ({@link #finishOrder}).
     *
     * @param unit the completed unit
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void onCompleted(@NotNull Unit unit) {
        this.finishOrder(unit);
    }

    /**
     * Called when a unit leaves the game, before its slot is freed: it still has its owner, its type and the lifecycle state it had.
     * <p>
     * Removes the unit's orders ({@link #removeOrders}).
     *
     * @param unit  the removed unit
     * @param cause why the unit leaves the game
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void onRemoved(@NotNull Unit unit, @NotNull RemovalCause cause) {
        this.removeOrders(unit);
    }

    /**
     * Called when a unit has a new owner: a player of the game, or none ({@link Unit#getOwner()} is {@code null}) for an owner the game has no
     * player for.
     * <p>
     * Replaces the unit's orders with its idle order ({@link #removeOrders}, {@link #finishOrder}).
     *
     * @param unit          the unit with its new owner
     * @param previousOwner the owner the unit had before, or {@code null} if no player owned it
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void onOwnerChanged(@NotNull Unit unit, @Nullable Player previousOwner) {
        this.removeOrders(unit);
        this.finishOrder(unit);
    }

    /**
     * Mixes this part of the simulation state into the hash: the pool of queued orders.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        requireAttached(this.queuedOrders).getPool().contributeStateHash(hash, scope);
    }

    /**
     * Checks whether this part holds state its shared pass leaves out. The game asks its content, pools and systems once, after its systems are
     * attached ({@link Game#hasMachineState()}). A part made of other contributors answers for them too.
     * <p>
     * Checks the pool of queued orders ({@link EntityPool#hasMachineState()}).
     *
     * @return {@code true} if this part holds state its shared pass leaves out, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean hasMachineState() {
        return requireAttached(this.queuedOrders).getPool().hasMachineState();
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes
     * only state that no other part's {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or getter reads, and writes the same
     * values on any thread. It never runs while the game runs a tick or while the same part writes its state for another capture. A part made of
     * other contributors answers for them too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that answers {@code false} is written
     * alone, after every part before it and before every part after it, as a single writer writes it.
     * <p>
     * The pool of queued orders answers; a system that is not attached is written alone.
     *
     * @return {@code true} if this part can write its state concurrently with other parts, {@code false} otherwise
     */
    @Override
    public boolean canCaptureConcurrently() {
        EntityAllocator<QueuedOrder> allocator = this.queuedOrders;

        return allocator != null && allocator.canCaptureConcurrently();
    }

    /**
     * Writes this part of the simulation state: the pool of queued orders.
     *
     * @param writer the writer of the snapshot
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        requireAttached(this.queuedOrders).writeSnapshot(writer);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException           if the snapshot ends early or does not fit the pool of queued orders
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        requireAttached(this.queuedOrders).readSnapshot(reader);
    }

    private void setCurrentOrder(@NotNull Unit unit, @Nullable OrderType orderType,
                                 int targetX, int targetY, @Nullable Unit targetUnit,
                                 int operandKindIndex, int operandIndex) {
        int index = unit.getIndex();

        requireAttached(this.currentTypes).set(index, requireAttached(this.orderTypes).requireIndex(orderType));
        requireAttached(this.targetsX).set(index, targetX);
        requireAttached(this.targetsY).set(index, targetY);
        requireAttached(this.targetUnits).set(index, targetUnit);
        requireAttached(this.operandKinds).set(index, operandKindIndex);
        requireAttached(this.operands).set(index, operandIndex);
    }

    private void replaceOrders(@NotNull Unit unit, @NotNull OrderType orderType, @NotNull OrderTarget target) {
        OrderTargetKind kind = this.getTargetKind(orderType);
        ContentType operand = target.getOperand();
        int operandIndex = requireAttached(this.content).requireIndex(operand);
        int operandKindIndex = this.getOperandKindIndex(operand);

        this.clearQueue(unit);
        this.setCurrentOrder(unit, orderType,
                             getTargetX(kind, unit, target), getTargetY(kind, unit, target), getTargetUnit(kind, target),
                             operandKindIndex, operandIndex);
        this.startOrder(unit);
    }

    private boolean appendOrder(@NotNull Unit unit, @NotNull OrderType orderType, @NotNull OrderTarget target) {
        ContentType operand = target.getOperand();
        int operandIndex = requireAttached(this.content).requireIndex(operand);
        int operandKindIndex = this.getOperandKindIndex(operand);

        EntityAllocator<QueuedOrder> allocator = requireAttached(this.queuedOrders);
        EntityPool<QueuedOrder> pool = allocator.getPool();
        QueuedOrder order = allocator.allocate();

        if (order == null) {
            return false;
        }

        OrderTargetKind kind = this.getTargetKind(orderType);
        IntColumn last = requireAttached(this.lastOrders);
        int index = unit.getIndex();
        int lastSlot = last.get(index);

        order.set(orderType, getTargetX(kind, unit, target), getTargetY(kind, unit, target));
        order.setPrevious(lastSlot);
        requireAttached(this.queuedTargetUnits).set(order.getIndex(), getTargetUnit(kind, target));
        requireAttached(this.queuedOperandKinds).set(order.getIndex(), operandKindIndex);
        requireAttached(this.queuedOperands).set(order.getIndex(), operandIndex);

        if (lastSlot == QueuedOrder.NONE) {
            requireAttached(this.firstOrders).set(index, order.getIndex());
        } else {
            pool.get(lastSlot).setNext(order.getIndex());
        }

        last.set(index, order.getIndex());

        return true;
    }

    /**
     * Checks whether the pool of queued orders has a free slot or grows by itself.
     */
    private boolean hasQueueRoom() {
        EntityPool<QueuedOrder> pool = requireAttached(this.queuedOrders).getPool();

        return pool.getFirstFree() != null || pool.getGrowth().getGrownCapacity(pool.getCapacity()) > pool.getCapacity();
    }

    private @NotNull OrderTargetKind getTargetKind(@NotNull OrderType orderType) {
        return requireAttached(this.targetKinds)[requireAttached(this.orderTypes).requireIndex(orderType)];
    }

    /**
     * Returns the index of an operand's kind among the content's kinds, {@link TypeRegistry#NO_INDEX} for no operand.
     */
    private int getOperandKindIndex(@Nullable ContentType operand) {
        if (operand == null) {
            return TypeRegistry.NO_INDEX;
        }

        int kindIndex = requireAttached(this.content).getKinds().indexOf(operand.getKind());

        if (kindIndex < 0) {
            throw Exceptions.newIllegalArgumentException("The operand {0} is not registered in the game content.", operand);
        }

        return kindIndex;
    }

    private @Nullable ContentType resolveOperand(int operandKindIndex, int operandIndex) {
        if (operandKindIndex == TypeRegistry.NO_INDEX) {
            return null;
        }

        ContentDefinition definition = requireAttached(this.content);
        ContentKind<?> kind = definition.getKinds().get(operandKindIndex);

        return definition.getTypes(kind).get(operandIndex);
    }

    private void startOrder(@NotNull Unit unit) {
        OrderRegistry<OrderBehavior<OrderContext>> registry = requireAttached(this.behaviors);
        Context dispatch = requireAttached(this.context);
        OrderType orderType = this.getOrderType(unit);
        OrderBehavior<OrderContext> behavior = orderType != null ? registry.find(orderType) : null;

        if (behavior == null) {
            return;
        }

        behavior.start(dispatch, unit);
    }

    private void clearQueue(@NotNull Unit unit) {
        EntityPool<QueuedOrder> pool = requireAttached(this.queuedOrders).getPool();
        IntColumn first = requireAttached(this.firstOrders);
        int index = unit.getIndex();
        int slot = first.get(index);

        while (slot != QueuedOrder.NONE) {
            QueuedOrder order = pool.get(slot);

            slot = order.getNext();

            this.freeOrder(order);
        }

        first.set(index, QueuedOrder.NONE);
        requireAttached(this.lastOrders).set(index, QueuedOrder.NONE);
    }

    private void freeOrder(@NotNull QueuedOrder order) {
        order.set(null, 0, 0);
        requireAttached(this.queuedTargetUnits).set(order.getIndex(), null);
        requireAttached(this.queuedOperandKinds).set(order.getIndex(), TypeRegistry.NO_INDEX);
        requireAttached(this.queuedOperands).set(order.getIndex(), TypeRegistry.NO_INDEX);
        requireAttached(this.queuedOrders).free(order);
    }
}
