package org.fogofwarlabs.sc4j.engine.cargo;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.collision.CollisionSystem;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.property.ConstantProperty;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.Stat;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityRefColumn;
import org.fogofwarlabs.sc4j.engine.event.EventBus;
import org.fogofwarlabs.sc4j.engine.event.EventChannel;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitExitedContainerEvent;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitPlacement;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitRemovedEvent;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.ContentRules;
import org.fogofwarlabs.sc4j.engine.rules.modifier.StatQuery;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Holds the passengers of each container in passenger slots of the unit pool and carries units in containers: the default {@link CargoSystem}.
 * {@snippet :
 * builder.useSystem(CargoSystem.KEY, context -> new StandardCargoSystem.Builder().build());
 *}
 * <p>
 * The capacity of a container is the cargo capacity of its type ({@link UnitProperties#CARGO_CAPACITY}) after its owner's
 * {@link Stat#CARGO_CAPACITY} modifiers, the size of a unit the cargo size of its type ({@link UnitProperties#CARGO_SIZE}) after its owner's
 * {@link Stat#CARGO_SIZE} modifiers ({@link #getSize}); the load is the sum of the sizes of the passengers. Every container has the same number
 * of passenger slots ({@link Builder#setSlotCount}); the passengers fill them in boarding order, and a passenger that leaves moves each later
 * one up a slot.
 * <p>
 * A check refuses, in this order: a container without capacity or off the map ({@link ActionVerdict#UNSUPPORTED}); a unit that is the
 * container, not in the game, off the map, without size or of another owner, or a container without owner ({@link ActionVerdict#INVALID_TARGET});
 * a unit or container that is not complete ({@link ActionVerdict#NOT_COMPLETE}); a unit whose size exceeds the free space, or a container
 * whose slots are all taken ({@link ActionVerdict#NO_ROOM}). A check these rules allow asks {@link UnitLoadingEvent}.
 * <p>
 * A unit that boards takes its slot, its orders are replaced with its idle order ({@link OrderSystem#removeOrders},
 * {@link OrderSystem#finishOrder}), and then it leaves the map into the container ({@link UnitLifecycle#enterContainer}). A container on the
 * map sets a passenger down at the free position the collision system finds around it
 * ({@link CollisionSystem#findFreePosition(Unit, int, int, Unit, MutablePoint)}); a container off the map sets none down. A container keeps
 * its passengers when its capacity drops or its owner changes.
 * <p>
 * The system listens to {@link UnitExitedContainerEvent} ({@link #onUnitExitedContainer}) and {@link UnitRemovedEvent}
 * ({@link #onUnitRemoved}): a passenger that leaves its container by any way, or leaves the game, frees its slot.
 * <p>
 * Determinism contract: the system draws no random value and allocates nothing after it is attached, except the list of
 * {@link #getPassengers}. Its state is in its unit columns, which the unit pool mixes into the state hash.
 */
public class StandardCargoSystem implements CargoSystem {
    /**
     * The number of passenger slots of a container in the default settings.
     */
    public static final int DEFAULT_SLOT_COUNT = 8;
    /**
     * The largest number of passenger slots of a container.
     */
    public static final int MAXIMUM_SLOT_COUNT = 16;

    /**
     * The unit columns holding the reference to the passenger in each slot of a container, one per slot up to {@link #MAXIMUM_SLOT_COUNT}; the
     * system declares those of its slot count.
     */
    private static final @NotNull List<@NotNull ColumnKey<EntityRefColumn<Unit>>> PASSENGERS;

    /**
     * The name of a passenger column before its slot.
     */
    private static final @NotNull String PASSENGER_NAME = "cargo.passenger-";

    /**
     * Builds {@link StandardCargoSystem} instances.
     */
    public static final class Builder {
        private int slotCount;

        /**
         * Creates a {@link Builder} instance with {@value StandardCargoSystem#DEFAULT_SLOT_COUNT} passenger slots per container.
         */
        public Builder() {
            this.slotCount = DEFAULT_SLOT_COUNT;
        }

        /**
         * Sets the number of passenger slots of every container.
         *
         * @param slotCount the number of slots, {@code 1} up to {@link StandardCargoSystem#MAXIMUM_SLOT_COUNT}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the number is outside {@code 1} to {@link StandardCargoSystem#MAXIMUM_SLOT_COUNT}
         */
        public @NotNull Builder setSlotCount(int slotCount) {
            if (slotCount < 1 || slotCount > MAXIMUM_SLOT_COUNT) {
                throw Exceptions.newIllegalArgumentException("Invalid passenger slot count: {0}", slotCount);
            }

            this.slotCount = slotCount;

            return this;
        }

        /**
         * Builds a {@link StandardCargoSystem} instance with these settings.
         *
         * @return the built {@link StandardCargoSystem} instance
         */
        public @NotNull StandardCargoSystem build() {
            return new StandardCargoSystem(this);
        }
    }

    /**
     * Finds the free position of a passenger around the outline of its container, through the collision system.
     */
    private static final class ContainerPlacement implements UnitPlacement {
        private @Nullable CollisionSystem collision;
        private @Nullable Unit container;

        private ContainerPlacement() {
            this.collision = null;
            this.container = null;
        }

        @Override
        public boolean findFreePosition(@NotNull Unit unit, int x, int y, @NotNull MutablePoint position) {
            return requireAttached(this.collision).findFreePosition(unit, x, y, this.container, position);
        }
    }

    static {
        List<ColumnKey<EntityRefColumn<Unit>>> passengers = new ArrayList<>(MAXIMUM_SLOT_COUNT);

        for (int slot = 0; slot < MAXIMUM_SLOT_COUNT; slot++) {
            passengers.add(EntityRefColumn.key(PASSENGER_NAME + slot, Unit.KIND, ColumnReset.ON_ALLOCATE));
        }

        PASSENGERS = List.copyOf(passengers);
    }

    private static <T> @NotNull T requireAttached(@Nullable T value) {
        if (value == null) {
            throw Exceptions.newIllegalStateException("The standard cargo system is not attached.");
        }

        return value;
    }

    private final int slotCount;

    private @Nullable UnitLifecycle lifecycle;
    private @Nullable OrderSystem orders;

    private @Nullable TypeTable<UnitType> unitTypes;
    private @Nullable ContentRules rules;
    private @Nullable StatQuery<UnitType> statQuery;

    private final @Nullable EntityRefColumn<Unit> @NotNull [] passengers;

    private @Nullable EventChannel<UnitLoadingEvent> loading;

    private final @NotNull ContainerPlacement placement;

    /**
     * Creates a {@link StandardCargoSystem} instance with the settings of a builder.
     *
     * @param builder the builder
     */
    @SuppressWarnings("unchecked")
    protected StandardCargoSystem(@NotNull Builder builder) {
        this.slotCount = builder.slotCount;

        this.lifecycle = null;
        this.orders    = null;

        this.unitTypes = null;
        this.rules     = null;
        this.statQuery = null;

        this.passengers = (EntityRefColumn<Unit>[]) new EntityRefColumn<?>[builder.slotCount];

        this.loading = null;

        this.placement = new ContainerPlacement();
    }

    /**
     * @return the number of passenger slots of every container
     */
    public int getSlotCount() {
        return this.slotCount;
    }

    /**
     * Returns the space a container has for passengers: the cargo capacity of its type after its owner's {@link Stat#CARGO_CAPACITY}
     * modifiers.
     *
     * @param container the container
     * @return the space, {@code 0} for a unit that carries no units
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getCapacity(@NotNull Unit container) {
        return this.computeSpace(container, UnitProperties.CARGO_CAPACITY, Stat.CARGO_CAPACITY);
    }

    /**
     * Returns the space a unit takes in a container: the cargo size of its type after its owner's {@link Stat#CARGO_SIZE} modifiers.
     *
     * @param unit the unit
     * @return the space, {@code 0} for a unit that boards no container
     * @throws IllegalStateException if the system is not attached
     */
    public int getSize(@NotNull Unit unit) {
        return this.computeSpace(unit, UnitProperties.CARGO_SIZE, Stat.CARGO_SIZE);
    }

    /**
     * Returns the space the passengers of a container take.
     *
     * @param container the container
     * @return the space taken, {@code 0} for a container without passengers
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getLoad(@NotNull Unit container) {
        int load = 0;

        for (int slot = 0; slot < this.slotCount; slot++) {
            Unit passenger = this.findPassenger(container, slot);

            if (passenger == null) {
                break;
            }

            load += this.getSize(passenger);
        }

        return load;
    }

    /**
     * Returns the number of passengers of a container.
     *
     * @param container the container
     * @return the number of passengers, {@code 0} for a container without passengers
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getPassengerCount(@NotNull Unit container) {
        int count = 0;

        while (count < this.slotCount && this.findPassenger(container, count) != null) {
            count++;
        }

        return count;
    }

    /**
     * Returns the passengers of a container, in the order they boarded. The list is a new read-only list.
     *
     * @param container the container
     * @return the passengers, empty if the container has none
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull List<@NotNull Unit> getPassengers(@NotNull Unit container) {
        List<Unit> found = new ArrayList<>();

        for (int slot = 0; slot < this.slotCount; slot++) {
            Unit passenger = this.findPassenger(container, slot);

            if (passenger == null) {
                break;
            }

            found.add(passenger);
        }

        return Collections.unmodifiableList(found);
    }

    /**
     * Finds the passenger in a slot of a container.
     *
     * @param container the container
     * @param slot      the slot, from {@code 0} to the slot count exclusive
     * @return the passenger, or {@code null} for an empty slot
     * @throws IndexOutOfBoundsException if the slot is outside the slots
     * @throws IllegalStateException     if the system is not attached
     */
    public @Nullable Unit findPassenger(@NotNull Unit container, int slot) {
        return requireAttached(this.passengers[slot]).get(container.getIndex());
    }


    /**
     * Declares the columns this system keeps per entity; the game creates them in its pools after the columns of the game definition, in system
     * registration order. Called once per game, after every system is created and before the pools exist.
     * <p>
     * Declares the unit columns of this system: one passenger column per slot.
     *
     * @param registrar receives the columns
     */
    @Override
    public void declareColumns(@NotNull ColumnRegistrar registrar) {
        for (int slot = 0; slot < this.slotCount; slot++) {
            registrar.addColumn(Unit.KIND, PASSENGERS.get(slot));
        }
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Binds the unit lifecycle, the order and collision systems, the unit type table, the content rules, the passenger columns and the channel
     * of {@link UnitLoadingEvent}, then registers its listeners of {@link UnitExitedContainerEvent} and {@link UnitRemovedEvent}.
     *
     * @param game the game
     * @throws IllegalArgumentException if the unit pool lacks a column of this system ({@link #declareColumns})
     */
    @Override
    public void attach(@NotNull Game game) {
        EntityPool<Unit> pool = game.getPool(Unit.KIND);

        this.lifecycle = game.getUnitLifecycle();
        this.orders    = game.getSystem(OrderSystem.KEY);

        this.unitTypes = game.getContent().getTable(UnitType.KIND);
        this.rules     = game.getContent().getDefinition().getRules();
        this.statQuery = new StatQuery<>(game);

        for (int slot = 0; slot < this.slotCount; slot++) {
            this.passengers[slot] = pool.getColumn(PASSENGERS.get(slot));
        }

        this.placement.collision = game.getSystem(CollisionSystem.KEY);

        EventBus events = game.getEvents();

        this.loading = events.getChannel(UnitLoadingEvent.TYPE);

        events.addListener(UnitExitedContainerEvent.TYPE, this::onUnitExitedContainer);
        events.addListener(UnitRemovedEvent.TYPE, this::onUnitRemoved);
    }

    /**
     * Checks whether a unit may board a container now, without loading it. A check the system's rules allow asks the listeners of
     * {@link UnitLoadingEvent}.
     *
     * @param unit      the unit that would board
     * @param container the container
     * @return {@link ActionVerdict#ALLOWED} if the unit may board, else why not
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull ActionVerdict checkLoad(@NotNull Unit unit, @NotNull Unit container) {
        int capacity = this.getCapacity(container);

        if (capacity <= 0 || !container.isInWorld()) {
            return ActionVerdict.UNSUPPORTED;
        }

        Player owner = container.findOwner();
        int size = this.getSize(unit);

        if (unit == container || !unit.isInGame() || !unit.isInWorld() || size <= 0 || owner == null || unit.findOwner() != owner) {
            return ActionVerdict.INVALID_TARGET;
        }

        if (!unit.isComplete() || !container.isComplete()) {
            return ActionVerdict.NOT_COMPLETE;
        }

        if (this.getLoad(container) + size > capacity || this.findPassenger(container, this.slotCount - 1) != null) {
            return ActionVerdict.NO_ROOM;
        }

        return UnitLoadingEvent.askListeners(requireAttached(this.loading), unit, container);
    }

    /**
     * Takes a unit into a container if it may board ({@link #checkLoad}): the unit becomes the container's last passenger, gets its idle order in
     * place of its orders and then leaves the map into the container ({@link UnitLifecycle#enterContainer}), whose event sees it loaded.
     *
     * @param unit      the unit that boards
     * @param container the container
     * @return {@code true} if the unit is a passenger of the container, {@code false} if it may not board
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean load(@NotNull Unit unit, @NotNull Unit container) {
        if (!this.checkLoad(unit, container).isAllowed()) {
            return false;
        }

        OrderSystem attachedOrders = requireAttached(this.orders);

        requireAttached(this.passengers[this.getPassengerCount(container)]).set(container.getIndex(), unit);

        attachedOrders.removeOrders(unit);
        attachedOrders.finishOrder(unit);

        requireAttached(this.lifecycle).enterContainer(unit, container);

        return true;
    }

    /**
     * Sets one passenger down at a free position around its container, which is on the map.
     *
     * @param unit the passenger
     * @return {@code true} if the unit is on the map again, {@code false} if it is no passenger, its container is off the map or no place is free
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean unload(@NotNull Unit unit) {
        Unit container = unit.findContainer();

        if (container == null || !container.isInWorld() || this.findSlot(container, unit) < 0) {
            return false;
        }

        return this.setDown(unit, container, container.getPositionX(), container.getPositionY());
    }

    /**
     * Sets the passengers of a container on the map down around a point, in the order they boarded, each at a free position near the point and
     * around the container. A passenger without free position stays inside.
     *
     * @param container the container
     * @param x         the x coordinate of the point
     * @param y         the y coordinate of the point
     * @return the number of passengers set down, {@code 0} for a container off the map
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int unloadAll(@NotNull Unit container, int x, int y) {
        if (!container.isInWorld()) {
            return 0;
        }

        int count = 0;
        int slot = 0;

        while (slot < this.slotCount) {
            Unit passenger = this.findPassenger(container, slot);

            if (passenger == null) {
                break;
            }

            if (this.setDown(passenger, container, x, y)) {
                count++;
            } else {
                slot++;
            }
        }

        return count;
    }

    /**
     * Frees the slot of a passenger that left its container.
     *
     * @param event the event of the unit that came back onto the map
     * @throws IllegalStateException if the system is not attached
     */
    protected void onUnitExitedContainer(@NotNull UnitExitedContainerEvent event) {
        Unit container = event.findContainer();

        if (container != null) {
            this.removePassenger(container, event.getUnit());
        }
    }

    /**
     * Frees the slot of a passenger that left the game inside its container.
     *
     * @param event the event of the removed unit
     * @throws IllegalStateException if the system is not attached
     */
    protected void onUnitRemoved(@NotNull UnitRemovedEvent event) {
        Unit unit = event.getUnit();
        Unit container = unit.findContainer();

        if (container != null) {
            this.removePassenger(container, unit);
        }
    }

    /**
     * Brings a passenger out of its container at the free position found near a point around the container and frees its slot.
     */
    private boolean setDown(@NotNull Unit unit, @NotNull Unit container, int x, int y) {
        ContainerPlacement containerPlacement = this.placement;

        containerPlacement.container = container;

        try {
            if (!requireAttached(this.lifecycle).exitContainer(unit, x, y, containerPlacement)) {
                return false;
            }
        } finally {
            containerPlacement.container = null;
        }

        this.removePassenger(container, unit);

        return true;
    }

    /**
     * Takes a unit out of the slots of a container, if it is there, and moves each later passenger up a slot.
     */
    private void removePassenger(@NotNull Unit container, @NotNull Unit unit) {
        int index = container.getIndex();
        int slot = this.findSlot(container, unit);

        if (slot < 0) {
            return;
        }

        for (; slot < this.slotCount - 1; slot++) {
            requireAttached(this.passengers[slot]).set(index, requireAttached(this.passengers[slot + 1]).get(index));
        }

        requireAttached(this.passengers[this.slotCount - 1]).set(index, null);
    }

    /**
     * Finds the slot of a passenger in a container, or {@code -1} if it is not there.
     */
    private int findSlot(@NotNull Unit container, @NotNull Unit unit) {
        for (int slot = 0; slot < this.slotCount; slot++) {
            Unit passenger = this.findPassenger(container, slot);

            if (passenger == null) {
                return -1;
            }

            if (passenger == unit) {
                return slot;
            }
        }

        return -1;
    }

    /**
     * Computes a cargo space of a unit: the value of its type after its owner's modifiers of the stat, at least {@code 0}.
     */
    private int computeSpace(@NotNull Unit unit, @NotNull ConstantProperty<Integer> property, @NotNull Stat<UnitType> stat) {
        UnitType type = unit.findType();

        if (type == null) {
            return 0;
        }

        int space = requireAttached(this.unitTypes).get(property, type);
        Player owner = unit.findOwner();

        if (owner == null) {
            return space;
        }

        return Math.max(requireAttached(this.rules).apply(stat, requireAttached(this.statQuery).set(owner, type, type, unit), space), 0);
    }
}
