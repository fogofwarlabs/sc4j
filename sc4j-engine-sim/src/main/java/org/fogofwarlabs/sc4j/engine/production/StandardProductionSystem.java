package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.collision.CollisionSystem;
import org.fogofwarlabs.sc4j.engine.column.BooleanColumn;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.economy.TypeAmounts;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityRefColumn;
import org.fogofwarlabs.sc4j.engine.event.EventBus;
import org.fogofwarlabs.sc4j.engine.event.EventChannel;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitOwnerChangedEvent;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitPlacement;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitRemovedEvent;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.fogofwarlabs.sc4j.engine.order.MutableOrderTarget;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.StandardRuleset;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementAction;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Trains units in a queue of each producer: the engine default {@link ProductionSystem}. A mod registers it under {@link ProductionSystem#KEY} and
 * lists it as a tick phase; the system declares its unit columns ({@link #declareColumns}) and spawns units through the game's unit lifecycle
 * ({@link UnitLifecycle}).
 * {@snippet :
 * builder.useSystem(ProductionSystem.KEY, context -> new StandardProductionSystem.Builder(5).build())
 *        .addTickPhase(ProductionSystem.KEY);
 *}
 * <p>
 * A producer queues up to the queue capacity ({@link Builder#Builder(int)}) entries, one set of unit columns per slot: the unit type, the target
 * the entry is aimed at and a stamp, so an entry read from the queue ({@link #getQueueEntries}) stays the same entry while it is in the queue
 * and an entry that left it is no longer found. An entry is accepted ({@link #checkTraining}) when the producer has an owner and is complete,
 * the queue has room, the requirement system allows {@link RequirementAction#BUILD_UNIT}, and the owner can pay the unit type's
 * {@link UnitProperties#COST}, which is spent at once. The checks and the payment use the game's {@link ProductionRules}. A producer offers
 * ({@link #isOffered}) the unit types its type trains ({@link UnitProperties#TRAINS}) whose requirement can be met.
 * <p>
 * The capacity of the unit type ({@link UnitProperties#CAPACITY_USED}) is held from the start of the front entry, which waits until the owner has
 * it ({@link #isWaitingForCapacity}); the tick the entry first finds the owner lacking it announces the wait ({@link ProductionWaitStartedEvent}).
 * With {@link Builder#setCapacityHeldWhenQueued} it is held from the enqueue, which then requires it. An added entry is announced
 * ({@link QueueEntryAddedEvent}).
 * <p>
 * Each tick the queue of a producer with entries asks before it advances ({@link ProductionAdvancingEvent}, one tick without an answer); a held
 * queue neither starts nor advances its front entry. The front entry takes the unit type's build time, at least one tick. Then the unit is spawned
 * at the free position the collision system finds around the producer ({@link CollisionSystem#findFreePosition(Unit, int, int, Unit, MutablePoint)})
 * and completed ({@link UnitLifecycle#spawn}, {@link UnitLifecycle#complete}), the held capacity passes to the unit, the slot is announced
 * ({@link QueueEntryClearedEvent} with {@link ClearCause#PRODUCED}), the next entry moves up and the made unit is announced
 * ({@link UnitProducedEvent}), on which {@link StandardRallyPoints} sends it to the rally point. A unit without a free position is tried again the
 * next tick. Cancelling an entry ({@link #cancelTraining}) refunds the refund share of its cost ({@link Builder#setQueueRefundPercent}, the whole
 * cost by default) and its held capacity, announces the slot ({@link QueueEntryClearedEvent} with {@link ClearCause#CANCELLED}) and moves each
 * later entry up one slot ({@link QueueEntryMovedEvent}). An entry moved to another slot ({@link #moveQueueEntry}) moves the entries between by
 * one slot, each announced; a started front entry that leaves the front, or loses it to the moved entry, stops: it starts again from the
 * beginning when it comes to the front, and the capacity it held from its start is given back.
 * <p>
 * A producer that leaves the game ({@link UnitRemovedEvent}) loses its queue and the spent cost and gives back the held capacity. A producer
 * that changes owner keeps its queue; the held capacity moves to the new owner.
 * <p>
 * Determinism contract: the phase visits the producers that are on the map ({@link Unit#isInWorld()}) and not under construction in pool order;
 * the system draws no random value, and its operations and phase allocate nothing after it is attached; the entry reads
 * ({@link #getQueueEntries}) create the entries they return. Its state is in its unit columns, which the unit pool mixes into the state hash.
 */
public class StandardProductionSystem implements ProductionSystem, TickPhase {
    /**
     * The number of entries of a producer's queue in the {@link StandardRuleset}.
     */
    public static final int DEFAULT_QUEUE_CAPACITY = 5;
    /**
     * The largest number of entries a producer's queue can hold.
     */
    public static final int MAXIMUM_QUEUE_CAPACITY = 16;

    /**
     * The unit column holding the number of entries of a producer's queue.
     */
    private static final @NotNull ColumnKey<IntColumn> QUEUE_LENGTH = ColumnKey.ofInt("production.queue-length", 0, ColumnReset.ON_ALLOCATE);
    /**
     * The unit column holding whether the front entry of a producer's queue has started.
     */
    private static final @NotNull ColumnKey<BooleanColumn> QUEUE_STARTED = ColumnKey.ofBoolean("production.queue-started", false,
                                                                                               ColumnReset.ON_ALLOCATE);
    /**
     * The unit column holding the ticks the front entry of a producer's queue still needs.
     */
    private static final @NotNull ColumnKey<IntColumn> QUEUE_REMAINING_TIME = ColumnKey.ofInt("production.queue-remaining-time", 0,
                                                                                              ColumnReset.ON_ALLOCATE);
    /**
     * The unit columns of the queue slots, one set per slot up to {@link #MAXIMUM_QUEUE_CAPACITY}; the system declares those of its queue
     * capacity.
     */
    private static final @NotNull List<@NotNull SlotKeys> QUEUE_SLOTS;
    /**
     * The unit column holding whether the front entry of a producer's queue waits; the start of a wait is recorded once.
     */
    private static final @NotNull ColumnKey<BooleanColumn> QUEUE_WAITING = ColumnKey.ofBoolean("production.queue-waiting", false,
                                                                                               ColumnReset.ON_ALLOCATE);
    /**
     * The unit column holding the stamp of the latest entry added to a producer's queue; kept when the unit's pool slot is used again, so an entry
     * of an earlier unit never matches one of a later unit.
     */
    private static final @NotNull ColumnKey<IntColumn> QUEUE_LAST_STAMP = ColumnKey.ofInt("production.queue-last-stamp", 0, ColumnReset.KEEP);

    /**
     * The smallest number of ticks a production entry takes.
     */
    private static final int MINIMUM_TIME = 1;
    /**
     * The whole in percent.
     */
    private static final int PERCENT = 100;
    /**
     * The column value of an empty queue slot.
     */
    private static final int NONE = 0;
    /**
     * The name of the columns of the queue slots before their field and slot.
     */
    private static final @NotNull String QUEUE_SLOT_NAME = "production.queue-";

    /**
     * Builds {@link StandardProductionSystem} instances.
     */
    public static final class Builder {
        private final int queueCapacity;
        private int queueRefundPercent;
        private boolean capacityHeldWhenQueued;

        /**
         * Creates a {@link Builder} instance for a queue capacity, with the whole cost refunded for a cancelled entry and the capacity held from the
         * start of an entry.
         *
         * @param queueCapacity the number of entries a producer's queue holds, {@code 1} up to {@link StandardProductionSystem#MAXIMUM_QUEUE_CAPACITY}
         * @throws IllegalArgumentException if the number is outside {@code 1} to {@link StandardProductionSystem#MAXIMUM_QUEUE_CAPACITY}
         */
        public Builder(int queueCapacity) {
            this.queueCapacity          = requireQueueCapacity(queueCapacity);
            this.queueRefundPercent     = PERCENT;
            this.capacityHeldWhenQueued = false;
        }

        /**
         * Sets the share of its cost a cancelled queue entry refunds.
         *
         * @param queueRefundPercent the share in percent, {@code 0} up to {@code 100}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the share is outside {@code 0} to {@code 100}
         */
        public @NotNull Builder setQueueRefundPercent(int queueRefundPercent) {
            this.queueRefundPercent = requirePercent(queueRefundPercent);

            return this;
        }

        /**
         * Sets when a queue entry holds the capacity of its unit type: from the enqueue, which requires the owner's free capacity, or from the
         * start of the front entry, which waits until the owner has the capacity.
         *
         * @param capacityHeldWhenQueued {@code true} to hold the capacity from the enqueue, {@code false} from the start
         * @return this instance for chaining
         */
        public @NotNull Builder setCapacityHeldWhenQueued(boolean capacityHeldWhenQueued) {
            this.capacityHeldWhenQueued = capacityHeldWhenQueued;

            return this;
        }

        /**
         * Builds a {@link StandardProductionSystem} instance with these settings.
         *
         * @return the built {@link StandardProductionSystem} instance
         */
        public @NotNull StandardProductionSystem build() {
            return new StandardProductionSystem(this);
        }
    }

    /**
     * Finds the free position of a made unit around the outline of its producer, through the collision system.
     */
    private static final class ProducerPlacement implements UnitPlacement {
        private @Nullable CollisionSystem collision;
        private @Nullable Unit producer;

        private ProducerPlacement() {
            this.collision = null;
            this.producer  = null;
        }

        @Override
        public boolean findFreePosition(@NotNull Unit unit, int x, int y, @NotNull MutablePoint position) {
            return requireAttached(this.collision).findFreePosition(unit, x, y, this.producer, position);
        }
    }

    /**
     * Names the unit columns of one queue slot.
     */
    private static final class SlotKeys {
        /**
         * The unit type index of the entry plus one, {@code 0} for an empty slot.
         */
        private final @NotNull ColumnKey<IntColumn> type;
        /**
         * The stamp that tells the entry from every other entry of the producer, {@code 0} for an empty slot.
         */
        private final @NotNull ColumnKey<IntColumn> stamp;

        /**
         * Whether the target of the entry names a point.
         */
        private final @NotNull ColumnKey<BooleanColumn> targetPoint;
        private final @NotNull ColumnKey<IntColumn> targetX;
        private final @NotNull ColumnKey<IntColumn> targetY;
        private final @NotNull ColumnKey<EntityRefColumn<Unit>> targetUnit;

        /**
         * The index of the target operand's kind among the content's kinds, {@link TypeRegistry#NO_INDEX} for no operand.
         */
        private final @NotNull ColumnKey<IntColumn> operandKind;
        /**
         * The index of the target operand in its kind, {@link TypeRegistry#NO_INDEX} for no operand.
         */
        private final @NotNull ColumnKey<IntColumn> operand;

        private SlotKeys(int slot) {
            this.type  = ColumnKey.ofInt(QUEUE_SLOT_NAME + "entry-" + slot, NONE, ColumnReset.ON_ALLOCATE);
            this.stamp = ColumnKey.ofInt(QUEUE_SLOT_NAME + "stamp-" + slot, NONE, ColumnReset.ON_ALLOCATE);

            this.targetPoint = ColumnKey.ofBoolean(QUEUE_SLOT_NAME + "target-point-" + slot, false, ColumnReset.ON_ALLOCATE);
            this.targetX     = ColumnKey.ofInt(QUEUE_SLOT_NAME + "target-x-" + slot, 0, ColumnReset.ON_ALLOCATE);
            this.targetY     = ColumnKey.ofInt(QUEUE_SLOT_NAME + "target-y-" + slot, 0, ColumnReset.ON_ALLOCATE);
            this.targetUnit  = EntityRefColumn.key(QUEUE_SLOT_NAME + "target-unit-" + slot, Unit.KIND, ColumnReset.ON_ALLOCATE);

            this.operandKind = ColumnKey.ofInt(QUEUE_SLOT_NAME + "operand-kind-" + slot, TypeRegistry.NO_INDEX, ColumnReset.ON_ALLOCATE);
            this.operand     = ColumnKey.ofInt(QUEUE_SLOT_NAME + "operand-" + slot, TypeRegistry.NO_INDEX, ColumnReset.ON_ALLOCATE);
        }

        private void declare(@NotNull ColumnRegistrar registrar) {
            for (ColumnKey<?> key : List.of(this.type, this.stamp, this.targetPoint, this.targetX, this.targetY, this.targetUnit,
                                            this.operandKind, this.operand)) {
                registrar.addColumn(Unit.KIND, key);
            }
        }
    }

    /**
     * Holds the unit columns of one queue slot of the game.
     */
    private static final class Slot {
        private final @NotNull IntColumn types;
        private final @NotNull IntColumn stamps;

        private final @NotNull BooleanColumn targetPoints;
        private final @NotNull IntColumn targetsX;
        private final @NotNull IntColumn targetsY;
        private final @NotNull EntityRefColumn<Unit> targetUnits;

        private final @NotNull IntColumn operandKinds;
        private final @NotNull IntColumn operands;

        private Slot(@NotNull EntityPool<Unit> pool, @NotNull SlotKeys keys) {
            this.types  = pool.getColumn(keys.type);
            this.stamps = pool.getColumn(keys.stamp);

            this.targetPoints = pool.getColumn(keys.targetPoint);
            this.targetsX     = pool.getColumn(keys.targetX);
            this.targetsY     = pool.getColumn(keys.targetY);
            this.targetUnits  = pool.getColumn(keys.targetUnit);

            this.operandKinds = pool.getColumn(keys.operandKind);
            this.operands     = pool.getColumn(keys.operand);

            this.targetUnits.bind(pool);
        }

        /**
         * Copies the entry of a unit in another slot into this slot.
         */
        private void copy(int index, @NotNull Slot source) {
            this.types.set(index, source.types.get(index));
            this.stamps.set(index, source.stamps.get(index));
            this.targetPoints.set(index, source.targetPoints.get(index));
            this.targetsX.set(index, source.targetsX.get(index));
            this.targetsY.set(index, source.targetsY.get(index));
            this.targetUnits.set(index, source.targetUnits.get(index));
            this.operandKinds.set(index, source.operandKinds.get(index));
            this.operands.set(index, source.operands.get(index));
        }

        /**
         * Swaps the entries of a unit in this slot and another.
         */
        private void swap(int index, @NotNull Slot other) {
            int type = this.types.get(index);
            int stamp = this.stamps.get(index);
            boolean targetPoint = this.targetPoints.get(index);
            int targetX = this.targetsX.get(index);
            int targetY = this.targetsY.get(index);
            Unit targetUnit = this.targetUnits.get(index);
            int operandKind = this.operandKinds.get(index);
            int operand = this.operands.get(index);

            this.copy(index, other);

            other.types.set(index, type);
            other.stamps.set(index, stamp);
            other.targetPoints.set(index, targetPoint);
            other.targetsX.set(index, targetX);
            other.targetsY.set(index, targetY);
            other.targetUnits.set(index, targetUnit);
            other.operandKinds.set(index, operandKind);
            other.operands.set(index, operand);
        }

        /**
         * Empties the slot of a unit.
         */
        private void clear(int index) {
            this.types.set(index, NONE);
            this.stamps.set(index, NONE);
            this.targetPoints.set(index, false);
            this.targetsX.set(index, 0);
            this.targetsY.set(index, 0);
            this.targetUnits.set(index, null);
            this.operandKinds.set(index, TypeRegistry.NO_INDEX);
            this.operands.set(index, TypeRegistry.NO_INDEX);
        }
    }

    static {
        List<SlotKeys> slots = new ArrayList<>(MAXIMUM_QUEUE_CAPACITY);

        for (int slot = 0; slot < MAXIMUM_QUEUE_CAPACITY; slot++) {
            slots.add(new SlotKeys(slot));
        }

        QUEUE_SLOTS = List.copyOf(slots);
    }

    /**
     * Checks a share in percent, {@code 0} up to {@code 100}.
     *
     * @param percent the share
     * @return the share
     * @throws IllegalArgumentException if the share is outside {@code 0} to {@code 100}
     */
    static int requirePercent(int percent) {
        if (percent < 0 || percent > PERCENT) {
            throw Exceptions.newIllegalArgumentException("Invalid share in percent: {0}", percent);
        }

        return percent;
    }

    private static int requireQueueCapacity(int queueCapacity) {
        if (queueCapacity < 1 || queueCapacity > MAXIMUM_QUEUE_CAPACITY) {
            throw Exceptions.newIllegalArgumentException("Invalid queue capacity: {0}", queueCapacity);
        }

        return queueCapacity;
    }

    private static <T> @NotNull T requireAttached(@Nullable T value) {
        if (value == null) {
            throw Exceptions.newIllegalStateException("The standard production system is not attached.");
        }

        return value;
    }

    private final int queueCapacity;
    private final int queueRefundPercent;
    private final boolean capacityHeldWhenQueued;

    private @Nullable UnitLifecycle lifecycle;
    private @Nullable ProductionRules rules;

    private @Nullable ContentDefinition content;
    private @Nullable TypeTable<UnitType> unitTypes;
    private @Nullable TypeRegistry<UnitType> unitRegistry;

    private @Nullable EntityPool<Unit> units;

    private @Nullable EventChannel<ProductionAdvancingEvent> advancing;
    private @Nullable EventChannel<QueueEntryAddedEvent> entryAdded;
    private @Nullable EventChannel<QueueEntryClearedEvent> entryCleared;
    private @Nullable EventChannel<QueueEntryMovedEvent> entryMoved;
    private @Nullable EventChannel<UnitProducedEvent> produced;
    private @Nullable EventChannel<ProductionWaitStartedEvent> waitStarted;

    private @Nullable IntColumn lengths;
    private @Nullable BooleanColumn started;
    private @Nullable BooleanColumn waiting;
    private @Nullable IntColumn remainingTimes;
    private @Nullable IntColumn lastStamps;
    private final @Nullable Slot @NotNull [] slots;

    private final @NotNull ProducerPlacement placement;

    /**
     * Creates a {@link StandardProductionSystem} instance with the settings of a builder.
     *
     * @param builder the builder
     */
    protected StandardProductionSystem(@NotNull Builder builder) {
        this.queueCapacity          = builder.queueCapacity;
        this.queueRefundPercent     = builder.queueRefundPercent;
        this.capacityHeldWhenQueued = builder.capacityHeldWhenQueued;

        this.lifecycle = null;
        this.rules     = null;

        this.content      = null;
        this.unitTypes    = null;
        this.unitRegistry = null;

        this.units = null;

        this.advancing    = null;
        this.entryAdded   = null;
        this.entryCleared = null;
        this.entryMoved   = null;
        this.produced     = null;
        this.waitStarted  = null;

        this.lengths        = null;
        this.started        = null;
        this.waiting        = null;
        this.remainingTimes = null;
        this.lastStamps     = null;
        this.slots          = new Slot[builder.queueCapacity];

        this.placement = new ProducerPlacement();
    }

    /**
     * @return {@code true} if an entry holds its capacity from the enqueue, {@code false} if from the start of the front entry
     */
    public boolean isCapacityHeldWhenQueued() {
        return this.capacityHeldWhenQueued;
    }

    /**
     * Returns how many entries a producer's queue holds at most.
     *
     * @param producer the producing unit
     * @return the queue capacity of the settings, the same for every producer
     */
    @Override
    public int getQueueCapacity(@NotNull Unit producer) {
        return this.queueCapacity;
    }

    /**
     * Returns the length of a producer's queue.
     *
     * @param producer the producing unit
     * @return the number of entries in the producer's queue
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getQueueLength(@NotNull Unit producer) {
        return requireAttached(this.lengths).get(producer.getIndex());
    }

    /**
     * Returns the entries of a producer's queue, front to back. The list is a new read-only list; each entry stays the same entry while it is in
     * the queue, whatever slot it moves to, and two reads of one entry are equal.
     *
     * @param producer the producing unit
     * @return the entries, empty if the queue is
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull List<@NotNull QueueEntry> getQueueEntries(@NotNull Unit producer) {
        int length = this.getQueueLength(producer);
        List<QueueEntry> queued = new ArrayList<>(length);

        for (int slot = 0; slot < length; slot++) {
            queued.add(new StandardQueueEntry(this, producer, this.requireSlot(slot).stamps.get(producer.getIndex())));
        }

        return Collections.unmodifiableList(queued);
    }

    /**
     * Checks whether the front entry of a producer's queue has started.
     *
     * @param producer the producing unit
     * @return {@code true} if the front entry has started, {@code false} otherwise or for an empty queue
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean isQueueStarted(@NotNull Unit producer) {
        return requireAttached(this.started).get(producer.getIndex());
    }

    /**
     * Returns the ticks the front entry of a producer's queue still needs.
     *
     * @param producer the producing unit
     * @return the remaining ticks, {@code 0} if the front entry has not started or the queue is empty
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getQueueRemainingTime(@NotNull Unit producer) {
        return requireAttached(this.remainingTimes).get(producer.getIndex());
    }

    /**
     * Sets the ticks the started front entry of a producer's queue still needs; the unit is made in the next run of the phase once they reach
     * {@code 0}. Changes nothing for a producer whose front entry has not started.
     *
     * @param producer the producing unit
     * @param time     the remaining ticks, {@code 0} or more
     * @throws IllegalArgumentException if the ticks are negative
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public void setQueueRemainingTime(@NotNull Unit producer, int time) {
        if (time < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid remaining time of a production queue: {0}", time);
        }

        int index = producer.getIndex();

        if (requireAttached(this.started).get(index)) {
            requireAttached(this.remainingTimes).set(index, time);
        }
    }

    /**
     * Returns the total ticks of the front entry of a producer's queue.
     * <p>
     * The time is the build time of the front entry's unit type, at least one tick.
     *
     * @param producer the producing unit
     * @return the ticks of the front entry, {@code 0} for an empty queue
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getQueueTotalTime(@NotNull Unit producer) {
        return this.getQueueLength(producer) > 0 ? this.getBuildTime(this.getQueuedType(producer, 0)) : 0;
    }

    /**
     * Checks whether the front entry of a producer's queue waits for its owner's capacity before it starts.
     * <p>
     * The front entry waits when it has not started, the capacity is held from the start ({@link Builder#setCapacityHeldWhenQueued} not set),
     * the producer is complete and the owner lacks the capacity of its unit type.
     *
     * @param producer the producing unit
     * @return {@code true} if the front entry waits for capacity, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean isWaitingForCapacity(@NotNull Unit producer) {
        Player owner = producer.findOwner();
        int index = producer.getIndex();

        if (owner == null || this.capacityHeldWhenQueued || requireAttached(this.lengths).get(index) == 0 ||
            requireAttached(this.started).get(index) || !producer.isComplete()) {
            return false;
        }

        return !requireAttached(this.rules).checkCapacity(owner, this.getQueuedType(producer, 0)).isAllowed();
    }

    /**
     * Returns what training a unit type costs.
     *
     * @param type the unit type
     * @return the cost of the type in the content
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull ResourceCost getCost(@NotNull UnitType type) {
        return requireAttached(this.rules).getCost(type);
    }

    /**
     * Returns the capacity of each kind a trained unit of a type uses.
     *
     * @param type the unit type
     * @return the capacity amounts, of the kinds the type uses any of
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull TypeAmounts<CapacityKind> getCapacityCost(@NotNull UnitType type) {
        return requireAttached(this.rules).getCapacityCost(type);
    }


    /**
     * Declares the columns this system keeps per entity; the game creates them in its pools after the columns of the game definition, in system
     * registration order. Called once per game, after every system is created and before the pools exist.
     * <p>
     * Declares the unit columns of this system: the queue length, start and wait flags, remaining time, the stamp of the latest entry and the
     * columns of each queue slot of the queue capacity: the unit type, the stamp and the target of its entry.
     *
     * @param registrar receives the columns
     */
    @Override
    public void declareColumns(@NotNull ColumnRegistrar registrar) {
        registrar.addColumn(Unit.KIND, QUEUE_LENGTH);
        registrar.addColumn(Unit.KIND, QUEUE_STARTED);
        registrar.addColumn(Unit.KIND, QUEUE_WAITING);
        registrar.addColumn(Unit.KIND, QUEUE_REMAINING_TIME);
        registrar.addColumn(Unit.KIND, QUEUE_LAST_STAMP);

        for (int slot = 0; slot < this.queueCapacity; slot++) {
            QUEUE_SLOTS.get(slot).declare(registrar);
        }
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Binds the unit lifecycle, the production rules of the game ({@link ProductionRules}), the channels of the production events, the unit pool
     * with this system's columns ({@link #declareColumns}) and the collision system.
     *
     * @param game the game
     * @throws IllegalArgumentException if the unit pool lacks a column of this system or a slot column of its queue capacity
     */
    @Override
    public void attach(@NotNull Game game) {
        EntityPool<Unit> pool = game.getPool(Unit.KIND);

        this.lifecycle = game.getUnitLifecycle();
        this.rules     = new ProductionRules(game);

        this.content      = game.getContent().getDefinition();
        this.unitTypes    = game.getContent().getTable(UnitType.KIND);
        this.unitRegistry = game.getContent().getDefinition().getTypes(UnitType.KIND);

        this.units = pool;

        this.advancing    = game.getEvents().getChannel(ProductionAdvancingEvent.TYPE);
        this.entryAdded   = game.getEvents().getChannel(QueueEntryAddedEvent.TYPE);
        this.entryCleared = game.getEvents().getChannel(QueueEntryClearedEvent.TYPE);
        this.entryMoved   = game.getEvents().getChannel(QueueEntryMovedEvent.TYPE);
        this.produced     = game.getEvents().getChannel(UnitProducedEvent.TYPE);
        this.waitStarted  = game.getEvents().getChannel(ProductionWaitStartedEvent.TYPE);

        this.lengths        = pool.getColumn(QUEUE_LENGTH);
        this.started        = pool.getColumn(QUEUE_STARTED);
        this.waiting        = pool.getColumn(QUEUE_WAITING);
        this.remainingTimes = pool.getColumn(QUEUE_REMAINING_TIME);
        this.lastStamps     = pool.getColumn(QUEUE_LAST_STAMP);

        this.placement.collision = game.getSystem(CollisionSystem.KEY);

        for (int slot = 0; slot < this.queueCapacity; slot++) {
            this.slots[slot] = new Slot(pool, QUEUE_SLOTS.get(slot));
        }

        EventBus events = game.getEvents();

        events.addListener(UnitOwnerChangedEvent.TYPE, this::onUnitOwnerChanged);
        events.addListener(UnitRemovedEvent.TYPE, this::onUnitRemoved);
    }

    /**
     * Checks whether a producer offers the training of a unit type, now or once its requirement is met.
     * <p>
     * The producer has an owner, a queue ({@link #getQueueCapacity}) and a type that lists the type among its trainings
     * ({@link UnitProperties#TRAINS}), and the requirement system's result for {@link RequirementAction#BUILD_UNIT} can be met.
     *
     * @param producer the producing unit
     * @param type     the unit type to make
     * @return {@code true} if the producer offers the type, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean isOffered(@NotNull Unit producer, @NotNull UnitType type) {
        Player owner = producer.findOwner();
        UnitType producerType = producer.findType();

        if (owner == null || producerType == null || this.getQueueCapacity(producer) <= 0) {
            return false;
        }

        List<UnitType> trainings = requireAttached(this.content).getDefinition(producerType).get(UnitProperties.TRAINS);

        return trainings != null && trainings.contains(type) &&
               requireAttached(this.rules).checkRequirement(RequirementAction.BUILD_UNIT, type, owner, producer).isAttainable();
    }

    /**
     * Checks whether a producer may queue a unit type for its owner, by the rules {@link #enqueue} applies.
     * <p>
     * In this order: the producer has an owner and is complete, the queue has room, the requirement, the cost, and the capacity when it is held
     * from the enqueue.
     *
     * @param producer the producing unit
     * @param type     the unit type to make
     * @return {@link ActionVerdict#ALLOWED} if the entry would be accepted, else why not
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull ActionVerdict checkTraining(@NotNull Unit producer, @NotNull UnitType type) {
        ProductionRules attachedRules = requireAttached(this.rules);
        Player owner = producer.findOwner();

        if (owner == null) {
            return ActionVerdict.NOT_OWNED;
        }

        if (!producer.isComplete()) {
            return ActionVerdict.NOT_COMPLETE;
        }

        if (this.getQueueLength(producer) >= this.queueCapacity) {
            return ActionVerdict.QUEUE_FULL;
        }

        ActionVerdict verdict = attachedRules.checkRequirement(RequirementAction.BUILD_UNIT, type, owner, producer);

        if (verdict.isAllowed()) {
            verdict = attachedRules.checkCost(owner, attachedRules.getCost(type));
        }

        if (verdict.isAllowed() && this.capacityHeldWhenQueued) {
            verdict = attachedRules.checkCapacity(owner, type);
        }

        return verdict;
    }

    /**
     * Checks whether an accepted entry of a unit type would wait for its owner's capacity when it comes to the front.
     * <p>
     * An entry that holds its capacity from the start waits when the owner lacks the capacity now; one that holds it from the enqueue never waits.
     *
     * @param producer the producing unit
     * @param type     the unit type to make
     * @return {@link ActionVerdict#ALLOWED} if the entry would not wait, else the verdict of the capacity it would wait for
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull ActionVerdict checkWaiting(@NotNull Unit producer, @NotNull UnitType type) {
        Player owner = producer.findOwner();

        if (owner == null || this.capacityHeldWhenQueued) {
            return ActionVerdict.ALLOWED;
        }

        return requireAttached(this.rules).checkCapacity(owner, type);
    }

    /**
     * Adds an entry that makes a unit type at the end of a producer's queue for the request of an action after checking it
     * ({@link #checkTraining}); its cost is spent at once. A preview request is only checked and changes nothing.
     * <p>
     * With {@link Builder#setCapacityHeldWhenQueued}, the entry holds its capacity at once. The entry keeps the target's point, unit and operand.
     * The added entry is announced ({@link QueueEntryAddedEvent}).
     *
     * @param request  the request of the action: the issuing player, the command that carries it and whether it is a preview
     * @param producer the producing unit
     * @param type     the unit type to make
     * @param target   what the entry is aimed at, {@link OrderTarget#NONE} for nothing; the system copies it
     * @return {@link ActionVerdict#ALLOWED} if the entry was added (or would be, for a preview), else why not, and nothing changed
     * @throws IllegalArgumentException if the target's operand is not registered in the game content
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public @NotNull ActionVerdict enqueue(@NotNull ActionRequest request, @NotNull Unit producer, @NotNull UnitType type,
                                          @NotNull OrderTarget target) {
        ActionVerdict verdict = this.checkTraining(producer, type);
        Player owner = producer.findOwner();

        if (request.isPreview() || !verdict.isAllowed() || owner == null) {
            return verdict;
        }

        ContentType operand = target.findOperand();
        int operandKindIndex = requireAttached(this.content).requireKindIndex(operand);
        int operandIndex = requireAttached(this.content).requireIndex(operand);

        ProductionRules attachedRules = requireAttached(this.rules);
        IntColumn queueLengths = requireAttached(this.lengths);
        int index = producer.getIndex();
        int length = queueLengths.get(index);
        Slot columns = this.requireSlot(length);

        attachedRules.spend(owner, attachedRules.getCost(type));

        if (this.capacityHeldWhenQueued) {
            attachedRules.addCapacityUsed(owner, type, 1);
        }

        columns.types.set(index, requireAttached(this.unitTypes).indexOf(type) + 1);
        columns.stamps.set(index, this.nextStamp(producer));
        columns.targetPoints.set(index, target.hasPoint());
        columns.targetsX.set(index, target.hasPoint() ? target.getX() : 0);
        columns.targetsY.set(index, target.hasPoint() ? target.getY() : 0);
        columns.targetUnits.set(index, target.findUnit());
        columns.operandKinds.set(index, operandKindIndex);
        columns.operands.set(index, operandIndex);
        queueLengths.set(index, length + 1);

        EventChannel<QueueEntryAddedEvent> channel = requireAttached(this.entryAdded);

        if (channel.isListened()) {
            QueueEntryAddedEvent event = channel.prepare();

            event.set(producer, length);
            channel.publish(event);
        }

        return verdict;
    }

    /**
     * Cancels an entry of a producer's queue for the request of an action; the slot is announced ({@link QueueEntryClearedEvent} with
     * {@link ClearCause#CANCELLED}) and the later entries move up, each announced ({@link QueueEntryMovedEvent}). A preview request is only
     * checked and changes nothing.
     * <p>
     * Refunds the queue refund share of the entry's cost and the capacity the entry holds.
     *
     * @param request the request of the action: the issuing player, the command that carries it and whether it is a preview
     * @param entry   the entry, read from this system
     * @return {@link ActionVerdict#ALLOWED} if the entry was cancelled (or would be), {@link ActionVerdict#INVALID_TARGET} for an entry that is not in the queue
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull ActionVerdict cancelTraining(@NotNull ActionRequest request, @NotNull QueueEntry entry) {
        if (!this.isQueued(entry)) {
            return ActionVerdict.INVALID_TARGET;
        }

        if (request.isPreview()) {
            return ActionVerdict.ALLOWED;
        }

        ProductionRules attachedRules = requireAttached(this.rules);
        Unit producer = entry.getProducer();
        int slot = entry.getSlot();
        UnitType type = this.getQueuedType(producer, slot);
        Player owner = producer.findOwner();
        int index = producer.getIndex();

        if (owner != null) {
            attachedRules.refund(owner, attachedRules.getCost(type), this.queueRefundPercent);

            if (this.holdsCapacity(producer, slot)) {
                attachedRules.addCapacityUsed(owner, type, -1);
            }
        }

        if (slot == 0) {
            requireAttached(this.started).set(index, false);
            requireAttached(this.remainingTimes).set(index, 0);
        }

        this.publishCleared(producer, slot, ClearCause.CANCELLED);
        this.removeEntry(producer, slot);

        return ActionVerdict.ALLOWED;
    }

    /**
     * Moves an entry of a producer's queue to another slot; the entries between move by one slot toward the old slot. Each entry that changes its
     * slot is announced ({@link QueueEntryMovedEvent}), front to back, once the queue is in its new order.
     * <p>
     * A started front entry that leaves the front, or loses it to the moved entry, stops: its remaining time is dropped and the capacity it held
     * from its start is given back; it starts again from the beginning when it comes to the front.
     *
     * @param entry the entry, read from this system
     * @param slot  the new slot, below the queue length
     * @throws IllegalArgumentException  if the entry is not in the queue
     * @throws IndexOutOfBoundsException if the slot is not below the queue length
     * @throws IllegalStateException     if the system is not attached
     */
    @Override
    public void moveQueueEntry(@NotNull QueueEntry entry, int slot) {
        if (!this.isQueued(entry)) {
            throw Exceptions.newIllegalArgumentException("The entry {0} is not in a queue of the production system.", entry);
        }

        Unit producer = entry.getProducer();
        int from = entry.getSlot();
        int length = this.getQueueLength(producer);

        if (slot < 0 || slot >= length) {
            throw Exceptions.newIndexOutOfBoundsException("No queue slot {0}; the queue holds {1}.", slot, length);
        }

        if (slot == from) {
            return;
        }

        if (from == 0 || slot == 0) {
            this.stopFront(producer);
        }

        int index = producer.getIndex();
        int step = slot > from ? 1 : -1;

        for (int current = from; current != slot; current += step) {
            this.requireSlot(current).swap(index, this.requireSlot(current + step));
        }

        EventChannel<QueueEntryMovedEvent> channel = requireAttached(this.entryMoved);

        if (!channel.isListened()) {
            return;
        }

        for (int moved = Math.min(from, slot); moved <= Math.max(from, slot); moved++) {
            QueueEntryMovedEvent event = channel.prepare();

            event.set(producer, moved, moved == slot ? from : moved + step);
            channel.publish(event);
        }
    }

    /**
     * Ends the queue of the unit without announcing the emptied slots; the capacity its entries hold is given back and their spent cost is lost.
     *
     * @param event the event of the removed unit
     * @throws IllegalStateException if the system is not attached
     */
    protected void onUnitRemoved(@NotNull UnitRemovedEvent event) {
        Unit unit = event.getUnit();
        IntColumn queueLengths = requireAttached(this.lengths);
        Player owner = unit.findOwner();
        int index = unit.getIndex();
        int length = queueLengths.get(index);

        if (owner != null) {
            this.addHeldCapacity(unit, owner, -1);
        }

        for (int slot = 0; slot < length; slot++) {
            this.requireSlot(slot).clear(index);
        }

        queueLengths.set(index, 0);
        requireAttached(this.started).set(index, false);
        requireAttached(this.remainingTimes).set(index, 0);
    }

    /**
     * Moves the capacity the unit's queue entries hold from the previous owner to the new one; the queue goes on. A unit without owner holds none.
     *
     * @param event the event of the unit with its new owner
     * @throws IllegalStateException if the system is not attached
     */
    protected void onUnitOwnerChanged(@NotNull UnitOwnerChangedEvent event) {
        Unit unit = event.getUnit();
        Player previousOwner = event.findPreviousOwner();
        Player owner = unit.findOwner();

        if (previousOwner != null) {
            this.addHeldCapacity(unit, previousOwner, -1);
        }

        if (owner != null) {
            this.addHeldCapacity(unit, owner, 1);
        }
    }

    /**
     * Runs this phase of the current tick.
     * <p>
     * Advances the queue of every unit on the map that is not under construction, in pool order.
     *
     * @param game the game
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void run(@NotNull Game game) {
        EntityPool<Unit> pool = requireAttached(this.units);
        Unit producer = pool.findFirstUsed();

        while (producer != null) {
            Unit next = pool.findNextUsed(producer);

            if (producer.isInWorld() && producer.getLifecycleState() != UnitLifecycleState.UNDER_CONSTRUCTION) {
                this.updateQueue(producer);
            }

            producer = next;
        }
    }

    /**
     * Marks the front entry of a producer waiting and announces the start of the wait, once per wait.
     */
    private void startWaiting(@NotNull Unit producer, @NotNull ActionVerdict verdict) {
        BooleanColumn waitingEntries = requireAttached(this.waiting);
        EventChannel<ProductionWaitStartedEvent> channel = requireAttached(this.waitStarted);

        if (waitingEntries.get(producer.getIndex())) {
            return;
        }

        waitingEntries.set(producer.getIndex(), true);

        if (channel.isListened()) {
            ProductionWaitStartedEvent event = channel.prepare();

            event.set(producer, verdict);
            channel.publish(event);
        }
    }

    private void updateQueue(@NotNull Unit producer) {
        int index = producer.getIndex();
        Player owner = producer.findOwner();
        BooleanColumn waitingEntries = requireAttached(this.waiting);

        if (owner == null || requireAttached(this.lengths).get(index) == 0) {
            waitingEntries.set(index, false);

            return;
        }

        int amount = this.askAdvance(producer);

        if (amount < 0) {
            return;
        }

        ProductionRules attachedRules = requireAttached(this.rules);
        BooleanColumn startedEntries = requireAttached(this.started);
        IntColumn remaining = requireAttached(this.remainingTimes);
        UnitType type = this.getQueuedType(producer, 0);

        if (!startedEntries.get(index)) {
            if (!this.capacityHeldWhenQueued) {
                ActionVerdict capacity = attachedRules.checkCapacity(owner, type);

                if (!capacity.isAllowed()) {
                    this.startWaiting(producer, capacity);

                    return;
                }

                attachedRules.addCapacityUsed(owner, type, 1);
            }

            startedEntries.set(index, true);
            waitingEntries.set(index, false);
            remaining.set(index, this.getBuildTime(type));
        }

        remaining.set(index, Math.max(0, remaining.get(index) - amount));

        if (remaining.get(index) != 0) {
            return;
        }

        Unit unit = this.spawnQueuedUnit(producer, owner, type);

        if (unit == null) {
            return;
        }

        EventChannel<UnitProducedEvent> channel = requireAttached(this.produced);

        startedEntries.set(index, false);

        this.publishCleared(producer, 0, ClearCause.PRODUCED);
        this.removeEntry(producer, 0);

        if (channel.isListened()) {
            UnitProducedEvent event = channel.prepare();

            event.set(producer, unit);
            channel.publish(event);
        }
    }

    /**
     * Asks the listeners how many ticks the queue of a producer advances by; one tick without an enabled listener.
     *
     * @return the ticks, or {@code -1} if a listener holds the queue
     */
    private int askAdvance(@NotNull Unit producer) {
        EventChannel<ProductionAdvancingEvent> channel = requireAttached(this.advancing);

        if (!channel.isListened()) {
            return 1;
        }

        ProductionAdvancingEvent event = channel.prepare();

        event.reset(producer, 1);
        channel.publish(event);

        return event.isCancelled() ? -1 : event.getAmount();
    }

    /**
     * Spawns and completes the unit of a queue's front entry at the free position the collision system finds around the producer; the capacity
     * the entry held passes to the unit.
     */
    private @Nullable Unit spawnQueuedUnit(@NotNull Unit producer, @NotNull Player owner, @NotNull UnitType type) {
        UnitLifecycle attachedLifecycle = requireAttached(this.lifecycle);

        this.placement.producer = producer;

        Unit unit = attachedLifecycle.spawn(owner, type, producer.getPositionX(), producer.getPositionY(), this.placement);

        this.placement.producer = null;

        if (unit == null) {
            return null;
        }

        requireAttached(this.rules).addCapacityUsed(owner, type, -1);
        attachedLifecycle.complete(unit);

        return unit;
    }

    private void publishCleared(@NotNull Unit producer, int slot, @NotNull ClearCause cause) {
        EventChannel<QueueEntryClearedEvent> channel = requireAttached(this.entryCleared);

        if (channel.isListened()) {
            QueueEntryClearedEvent event = channel.prepare();

            event.set(producer, slot, cause);
            channel.publish(event);
        }
    }

    private void removeEntry(@NotNull Unit producer, int slot) {
        IntColumn queueLengths = requireAttached(this.lengths);
        EventChannel<QueueEntryMovedEvent> channel = requireAttached(this.entryMoved);
        int index = producer.getIndex();
        int length = queueLengths.get(index);

        for (int moved = slot + 1; moved < length; moved++) {
            this.requireSlot(moved - 1).copy(index, this.requireSlot(moved));

            if (channel.isListened()) {
                QueueEntryMovedEvent event = channel.prepare();

                event.set(producer, moved - 1, moved);
                channel.publish(event);
            }
        }

        this.requireSlot(length - 1).clear(index);
        queueLengths.set(index, length - 1);
    }

    /**
     * Checks whether an entry is one of this system's and still in its producer's queue.
     */
    private boolean isQueued(@NotNull QueueEntry entry) {
        return entry instanceof StandardQueueEntry standard && standard.isOf(this) && this.findSlot(entry.getProducer(), standard.getStamp()) >= 0;
    }

    /**
     * Returns the stamp of a new entry of a producer's queue and records it as the latest; the stamps of a producer's unit pool slot count up and
     * skip {@code 0}.
     */
    private int nextStamp(@NotNull Unit producer) {
        IntColumn stamps = requireAttached(this.lastStamps);
        int index = producer.getIndex();
        int stamp = stamps.get(index) + 1;

        if (stamp == NONE) {
            stamp = 1;
        }

        stamps.set(index, stamp);

        return stamp;
    }

    /**
     * Finds the slot of the entry with a stamp in a producer's queue ({@link StandardQueueEntry#getSlot()}).
     *
     * @return the slot, or {@code -1} if no entry of the queue has the stamp
     */
    int findSlot(@NotNull Unit producer, int stamp) {
        int index = producer.getIndex();
        int length = this.getQueueLength(producer);

        for (int slot = 0; slot < length; slot++) {
            if (this.requireSlot(slot).stamps.get(index) == stamp) {
                return slot;
            }
        }

        return -1;
    }

    /**
     * Stops the started front entry of a producer: drops its remaining time and gives back the capacity it held from its start.
     */
    private void stopFront(@NotNull Unit producer) {
        int index = producer.getIndex();
        BooleanColumn startedEntries = requireAttached(this.started);
        Player owner = producer.findOwner();

        requireAttached(this.waiting).set(index, false);

        if (!startedEntries.get(index)) {
            return;
        }

        if (owner != null && !this.capacityHeldWhenQueued) {
            requireAttached(this.rules).addCapacityUsed(owner, this.getQueuedType(producer, 0), -1);
        }

        startedEntries.set(index, false);
        requireAttached(this.remainingTimes).set(index, 0);
    }

    /**
     * Checks whether a queue entry holds the capacity of its unit type: every entry when the capacity is held when queued, else a started front
     * entry.
     */
    private boolean holdsCapacity(@NotNull Unit producer, int slot) {
        return this.capacityHeldWhenQueued || slot == 0 && requireAttached(this.started).get(producer.getIndex());
    }

    /**
     * Adds the capacity of every queue entry of a producer that holds its capacity to a player, or takes it away with a negative count.
     */
    private void addHeldCapacity(@NotNull Unit producer, @NotNull Player player, int count) {
        int length = requireAttached(this.lengths).get(producer.getIndex());

        for (int slot = 0; slot < length; slot++) {
            if (this.holdsCapacity(producer, slot)) {
                requireAttached(this.rules).addCapacityUsed(player, this.getQueuedType(producer, slot), count);
            }
        }
    }

    /**
     * Returns the unit type of one queue entry ({@link StandardQueueEntry#getType()}).
     *
     * @throws IndexOutOfBoundsException if the slot is not below the queue length
     */
    @NotNull UnitType getQueuedType(@NotNull Unit producer, int slot) {
        int length = this.getQueueLength(producer);

        if (slot < 0 || slot >= length) {
            throw Exceptions.newIndexOutOfBoundsException("No queue entry {0}; the queue holds {1}.", slot, length);
        }

        return requireAttached(this.unitRegistry).get(this.requireSlot(slot).types.get(producer.getIndex()) - 1);
    }

    /**
     * Returns what one queue entry is aimed at ({@link StandardQueueEntry#getTarget()}): a new target, or {@link OrderTarget#NONE} for nothing.
     *
     * @throws IndexOutOfBoundsException if the slot is not below the queue length
     */
    @NotNull OrderTarget getQueuedTarget(@NotNull Unit producer, int slot) {
        int length = this.getQueueLength(producer);

        if (slot < 0 || slot >= length) {
            throw Exceptions.newIndexOutOfBoundsException("No queue entry {0}; the queue holds {1}.", slot, length);
        }

        Slot columns = this.requireSlot(slot);
        int index = producer.getIndex();
        Unit targetUnit = columns.targetUnits.get(index);
        ContentType operand = requireAttached(this.content).findType(columns.operandKinds.get(index), columns.operands.get(index));
        boolean point = columns.targetPoints.get(index);

        if (!point && targetUnit == null && operand == null) {
            return OrderTarget.NONE;
        }

        MutableOrderTarget target = new MutableOrderTarget();

        if (point) {
            target.set(columns.targetsX.get(index), columns.targetsY.get(index), targetUnit);
        } else if (targetUnit != null) {
            target.setUnit(targetUnit);
        }

        return target.setOperand(operand);
    }

    private @NotNull Slot requireSlot(int slot) {
        return requireAttached(this.slots[slot]);
    }

    /**
     * Returns the ticks an entry of a unit type takes: the type's build time, at least one tick.
     */
    private int getBuildTime(@NotNull UnitType type) {
        return Math.max(MINIMUM_TIME, requireAttached(this.unitTypes).get(UnitProperties.BUILD_TIME, type));
    }
}
