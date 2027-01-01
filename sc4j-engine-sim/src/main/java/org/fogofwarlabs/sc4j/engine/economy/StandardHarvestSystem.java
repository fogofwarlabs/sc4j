package org.fogofwarlabs.sc4j.engine.economy;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.collision.UnitBlockingEvent;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.ResourceKindProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.property.TypeSetProperty;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.EntityRef;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityRefColumn;
import org.fogofwarlabs.sc4j.engine.event.EventBus;
import org.fogofwarlabs.sc4j.engine.event.EventChannel;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.math.IntegerMathUtils;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.StandardRuleset;
import org.fogofwarlabs.sc4j.engine.spatial.UnitBounds;
import org.fogofwarlabs.sc4j.engine.spatial.UnitFilter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Holds the resources of containers and workers in unit columns and carries out the gathering trip steps: the default {@link HarvestSystem}.
 * The reach is measured between the unit bounds of the game ({@link UnitBounds#getGap}).
 * {@snippet :
 * builder.useSystem(HarvestSystem.KEY, context -> new StandardHarvestSystem(4));
 *}
 * <p>
 * One trip takes the gather time of the container's resource kind in ticks ({@link ResourceKindProperties#GATHER_TIME}, at least one). The
 * worker then carries the worker type's amount of the kind ({@link UnitProperties#GATHER_AMOUNTS}) or else the kind's amount
 * ({@link ResourceKindProperties#GATHER_AMOUNT}), at least one and at most what the container holds. An emptied container leaves the game
 * ({@link UnitLifecycle#remove} with {@link RemovalCause#DEPLETED}).
 * <p>
 * A drop-off is a completed unit of the worker's owner whose type has the tag {@link UnitTag#RESOURCE_DEPOT} and accepts the carried kind
 * ({@link UnitProperties#ACCEPTED_RESOURCES}, every kind if it names none). A delivery adds to the owner's amount
 * ({@link EconomySystem#setAmount}). Searches use the Euclidean distance between unit positions and visit the unit pool in allocation order
 * ({@link EntityPool#findFirstUsed()}); the first of equally near units is found. A unit in the game off the map ({@link Unit#isInWorld()}) is
 * skipped by the searches and reaches nothing.
 * <p>
 * The events ({@link ResourcesGatheredEvent}, {@link ResourcesDeliveredEvent}) are filled only while they have a listener.
 * <p>
 * The system listens to {@link UnitBlockingEvent} ({@link #onUnitBlocking}): it lets two harvesting workers pass each other and leaves any
 * other pair as it is.
 * <p>
 * Determinism contract: the system draws no random value and allocates nothing after it is attached. Its state is in its unit columns.
 */
public class StandardHarvestSystem implements HarvestSystem {
    /**
     * The gap in world units within which a worker gathers and delivers in {@link StandardRuleset}.
     */
    public static final int DEFAULT_REACH = 6;

    /**
     * The unit column holding the resource kind index of a container plus one, {@code 0} for a unit without resources.
     */
    private static final @NotNull ColumnKey<IntColumn> RESOURCE_KIND = ColumnKey.ofInt("harvest.resource-kind", 0, ColumnReset.ON_ALLOCATE);
    /**
     * The unit column holding the amount a container holds.
     */
    private static final @NotNull ColumnKey<IntColumn> RESOURCE_AMOUNT = ColumnKey.ofInt("harvest.resource-amount", 0, ColumnReset.ON_ALLOCATE);
    /**
     * The unit column holding the resource kind index a worker carries plus one, {@code 0} for none.
     */
    private static final @NotNull ColumnKey<IntColumn> CARRIED_KIND = ColumnKey.ofInt("harvest.carried-kind", 0, ColumnReset.ON_ALLOCATE);
    /**
     * The unit column holding the amount a worker carries.
     */
    private static final @NotNull ColumnKey<IntColumn> CARRIED_AMOUNT = ColumnKey.ofInt("harvest.carried-amount", 0, ColumnReset.ON_ALLOCATE);
    /**
     * The unit column holding the reference to the container a worker gathers from.
     */
    private static final @NotNull ColumnKey<EntityRefColumn<Unit>> GATHER_TARGET = EntityRefColumn.key("harvest.gather-target", Unit.KIND,
                                                                                                       ColumnReset.ON_ALLOCATE);
    /**
     * The unit column holding the ticks a worker's gathering trip still needs, {@code 0} when it gathers nothing.
     */
    private static final @NotNull ColumnKey<IntColumn> GATHER_REMAINING_TIME = ColumnKey.ofInt("harvest.gather-remaining-time", 0,
                                                                                               ColumnReset.ON_ALLOCATE);

    /**
     * The column value of no kind.
     */
    private static final int NONE = 0;

    /**
     * The shortest gathering trip in ticks.
     */
    private static final int MINIMUM_GATHER_TIME = 1;
    /**
     * The smallest amount of one gathering trip.
     */
    private static final int MINIMUM_GATHER_AMOUNT = 1;

    private static <T> @NotNull T requireAttached(@Nullable T value) {
        if (value == null) {
            throw Exceptions.newIllegalStateException("The standard harvest system is not attached.");
        }

        return value;
    }

    /**
     * Checks whether a unit is in the game off the map, so harvesting skips it.
     */
    private static boolean isOffMap(@NotNull Unit unit) {
        return unit.isInGame() && !unit.isInWorld();
    }


    private final int reach;

    private @Nullable UnitBounds bounds;
    private @Nullable Game game;
    private @Nullable EntityPool<Unit> units;
    private @Nullable TypeTable<UnitType> unitTypes;
    private @Nullable TypeRegistry<ResourceKind> resourceKinds;

    private @Nullable IntColumn gatherAmounts;
    private @Nullable IntColumn gatherTimes;
    private @Nullable IntColumn workerGatherAmounts;

    private @Nullable IntColumn tags;
    private @Nullable IntColumn acceptedResources;
    private int tagWordCount;
    private int resourceWordCount;
    private int depotTagIndex;

    private @Nullable IntColumn resourceKindColumn;
    private @Nullable IntColumn resourceAmounts;
    private @Nullable IntColumn carriedKinds;
    private @Nullable IntColumn carriedAmounts;
    private @Nullable EntityRefColumn<Unit> gatherTargets;
    private @Nullable IntColumn gatherRemainingTimes;

    private @Nullable EventChannel<ResourcesGatheredEvent> gathered;
    private @Nullable EventChannel<ResourcesDeliveredEvent> delivered;

    /**
     * Creates a {@link StandardHarvestSystem} instance that serves nothing until it is attached.
     *
     * @param reach the largest gap in world units between the bounds of a worker and its target, at least {@code 0}
     * @throws IllegalArgumentException if the reach is negative
     */
    public StandardHarvestSystem(int reach) {
        if (reach < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid gathering reach: {0}", reach);
        }

        this.reach = reach;

        this.bounds        = null;
        this.game          = null;
        this.units         = null;
        this.unitTypes     = null;
        this.resourceKinds = null;

        this.gatherAmounts       = null;
        this.gatherTimes         = null;
        this.workerGatherAmounts = null;

        this.tags              = null;
        this.acceptedResources = null;
        this.tagWordCount      = 0;
        this.resourceWordCount = 0;
        this.depotTagIndex     = TypeRegistry.NO_INDEX;

        this.resourceKindColumn   = null;
        this.resourceAmounts      = null;
        this.carriedKinds         = null;
        this.carriedAmounts       = null;
        this.gatherTargets        = null;
        this.gatherRemainingTimes = null;

        this.gathered  = null;
        this.delivered = null;
    }

    /**
     * Declares the columns this system keeps per entity; the game creates them in its pools after the columns of the game definition, in system
     * registration order. Called once per game, after every system is created and before the pools exist.
     * <p>
     * Declares the unit columns of this system: the resource and carried kinds and amounts, the gather target and the gathering time.
     *
     * @param registrar receives the columns
     */
    @Override
    public void declareColumns(@NotNull ColumnRegistrar registrar) {
        for (ColumnKey<?> key : List.of(RESOURCE_KIND, RESOURCE_AMOUNT, CARRIED_KIND, CARRIED_AMOUNT, GATHER_TARGET, GATHER_REMAINING_TIME)) {
            registrar.addColumn(Unit.KIND, key);
        }
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Binds the unit bounds, the unit pool and its columns, the unit type table, the resource kinds, the table columns this system reads and the
     * channels of its events, then registers its listener of {@link UnitBlockingEvent}.
     *
     * @param game the game
     * @throws IllegalArgumentException if the unit pool lacks a column of this system ({@link #declareColumns})
     */
    @Override
    public void attach(@NotNull Game game) {
        EntityPool<Unit> pool = game.getPool(Unit.KIND);
        TypeTable<UnitType> unitTable = game.getContent().getTable(UnitType.KIND);
        TypeTable<ResourceKind> kindTable = game.getContent().getTable(ResourceKind.KIND);

        this.bounds        = game.getUnitBounds();
        this.game          = game;
        this.units         = pool;
        this.unitTypes     = unitTable;
        this.resourceKinds = game.getContent().getDefinition().getTypes(ResourceKind.KIND);

        this.gatherAmounts       = kindTable.getColumn(ResourceKindProperties.GATHER_AMOUNT);
        this.gatherTimes         = kindTable.getColumn(ResourceKindProperties.GATHER_TIME);
        this.workerGatherAmounts = unitTable.getColumn(UnitProperties.GATHER_AMOUNTS);

        this.tags              = unitTable.getColumn(UnitProperties.TAGS);
        this.acceptedResources = unitTable.getColumn(UnitProperties.ACCEPTED_RESOURCES);
        this.tagWordCount      = UnitProperties.TAGS.getWidth(game.getContent().getDefinition());
        this.resourceWordCount = UnitProperties.ACCEPTED_RESOURCES.getWidth(game.getContent().getDefinition());
        this.depotTagIndex     = game.getContent().getDefinition().getTypes(UnitTag.KIND).indexOf(UnitTag.RESOURCE_DEPOT);

        this.resourceKindColumn   = pool.getColumn(RESOURCE_KIND);
        this.resourceAmounts      = pool.getColumn(RESOURCE_AMOUNT);
        this.carriedKinds         = pool.getColumn(CARRIED_KIND);
        this.carriedAmounts       = pool.getColumn(CARRIED_AMOUNT);
        this.gatherTargets        = pool.getColumn(GATHER_TARGET);
        this.gatherRemainingTimes = pool.getColumn(GATHER_REMAINING_TIME);

        EventBus events = game.getEvents();

        this.gathered  = events.getChannel(ResourcesGatheredEvent.TYPE);
        this.delivered = events.getChannel(ResourcesDeliveredEvent.TYPE);

        events.addListener(UnitBlockingEvent.TYPE, this::onUnitBlocking);
    }

    /**
     * Fills a resource container.
     *
     * @param container the container unit
     * @param kind      the kind of resource it holds
     * @param amount    the amount it holds, at least {@code 0}
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void setResources(@NotNull Unit container, @NotNull ResourceKind kind, int amount) {
        requireAttached(this.resourceKindColumn).set(container.getIndex(), requireAttached(this.resourceKinds).requireIndex(kind) + 1);
        requireAttached(this.resourceAmounts).set(container.getIndex(), amount);
    }

    /**
     * Sets what a worker carries.
     *
     * @param worker the worker unit
     * @param kind   the kind of resource it carries, or {@code null} for none
     * @param amount the amount it carries, at least {@code 0}; {@code 0} or no kind carries nothing
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void setCarried(@NotNull Unit worker, @Nullable ResourceKind kind, int amount) {
        boolean carrying = kind != null && amount > 0;
        int index = worker.getIndex();

        requireAttached(this.carriedKinds).set(index, carrying ? requireAttached(this.resourceKinds).requireIndex(kind) + 1 : NONE);
        requireAttached(this.carriedAmounts).set(index, carrying ? amount : 0);
    }

    /**
     * Returns the kind of resource a container holds.
     *
     * @param container the container unit
     * @return the kind, or {@code null} if the unit is no resource container; an emptied container (amount {@code 0}) keeps its kind
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @Nullable ResourceKind findResourceKind(@NotNull Unit container) {
        return this.findKind(requireAttached(this.resourceKindColumn).get(container.getIndex()));
    }

    /**
     * Returns the amount a container holds.
     *
     * @param container the container unit
     * @return the amount, {@code 0} if the unit is no resource container or is emptied
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getResourceAmount(@NotNull Unit container) {
        return requireAttached(this.resourceAmounts).get(container.getIndex());
    }

    /**
     * Returns the kind of resource a worker carries.
     *
     * @param worker the worker unit
     * @return the kind, or {@code null} if the worker carries nothing
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @Nullable ResourceKind findCarriedKind(@NotNull Unit worker) {
        return this.findKind(requireAttached(this.carriedKinds).get(worker.getIndex()));
    }

    /**
     * Returns the amount a worker carries.
     *
     * @param worker the worker unit
     * @return the amount, {@code 0} if the worker carries nothing
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getCarriedAmount(@NotNull Unit worker) {
        return requireAttached(this.carriedAmounts).get(worker.getIndex());
    }

    /**
     * Finds the resource container nearest to a point that holds resources and that a filter accepts.
     * <p>
     * The search visits the units in the allocation order of the unit pool and skips the units in the game off the map.
     *
     * @param kind   the kind of resource, or {@code null} for any
     * @param x      the x coordinate of the point
     * @param y      the y coordinate of the point
     * @param range  the largest distance in world units from the point
     * @param filter selects the candidate containers, {@link UnitFilter#ANY} for every container
     * @return the container, the first the search visits among equally near ones, or {@code null} if none is within the range
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @Nullable Unit findResourceContainer(@Nullable ResourceKind kind, int x, int y, int range, @NotNull UnitFilter filter) {
        EntityPool<Unit> pool = requireAttached(this.units);
        IntColumn kinds = requireAttached(this.resourceKindColumn);
        IntColumn amounts = requireAttached(this.resourceAmounts);
        int kindValue = kind != null ? requireAttached(this.resourceKinds).requireIndex(kind) + 1 : NONE;
        Unit nearest = null;
        long nearestDistance = (long) range * range;

        for (Unit candidate = pool.findFirstUsed(); candidate != null; candidate = pool.findNextUsed(candidate)) {
            int index = candidate.getIndex();

            if (kinds.get(index) == NONE || amounts.get(index) <= 0 || kind != null && kinds.get(index) != kindValue || isOffMap(candidate)) {
                continue;
            }

            long distance = IntegerMathUtils.getSquaredDistance(candidate.getPositionX(), candidate.getPositionY(), x, y);

            if (distance <= nearestDistance && (nearest == null || distance < nearestDistance) && filter.accepts(candidate)) {
                nearest         = candidate;
                nearestDistance = distance;
            }
        }

        return nearest;
    }

    /**
     * Lets two harvesting workers pass each other; any other pair keeps the answer it has.
     *
     * @param event the event of two colliding units
     * @throws IllegalStateException if the system is not attached
     */
    protected void onUnitBlocking(@NotNull UnitBlockingEvent event) {
        if (this.isHarvesting(event.getUnit()) && this.isHarvesting(event.getOtherUnit())) {
            event.setBlocking(false);
        }
    }

    /**
     * Checks whether a worker is close enough to a container or drop-off to gather or deliver.
     * <p>
     * Compares the gap between the bounds of the two units with the reach.
     *
     * @param worker the worker
     * @param target the container or drop-off
     * @return {@code true} if both units are on the map and the gap between their bounds is at most the reach, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean isInReach(@NotNull Unit worker, @NotNull Unit target) {
        return !isOffMap(worker) && !isOffMap(target) && requireAttached(this.bounds).getGap(worker, target) <= this.reach;
    }

    /**
     * Returns the container a worker gathers from.
     *
     * @param worker the worker
     * @return the container, or {@code null} if the worker has none, or its container left the game or the map, or holds nothing
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @Nullable Unit findGatherTarget(@NotNull Unit worker) {
        Unit container = requireAttached(this.gatherTargets).get(worker.getIndex());

        return container != null && this.getResourceAmount(container) > 0 && !isOffMap(container) ? container : null;
    }

    /**
     * Sets the container a worker gathers from, and restarts its gathering trip.
     *
     * @param worker    the worker
     * @param container the container, or {@code null} for none
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void setGatherTarget(@NotNull Unit worker, @Nullable Unit container) {
        int index = worker.getIndex();

        requireAttached(this.gatherTargets).set(index, container);
        requireAttached(this.gatherRemainingTimes).set(index, 0);
    }

    /**
     * Runs one tick of a worker's gathering at a container in reach. A completed trip publishes a {@link ResourcesGatheredEvent}.
     * <p>
     * Once the gather time of the container's kind has passed, the worker adds its gather amount, or what is left, to what it carries. An
     * emptied container leaves the game after the event.
     *
     * @param worker    the worker, which carries nothing of another kind
     * @param container the container, which holds resources
     * @return {@code true} if the trip is complete and the worker carries resources, {@code false} if it goes on
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean gather(@NotNull Unit worker, @NotNull Unit container) {
        IntColumn remainingTimes = requireAttached(this.gatherRemainingTimes);
        IntColumn amounts = requireAttached(this.resourceAmounts);
        int index = worker.getIndex();
        int remaining = remainingTimes.get(index);
        int kindIndex = requireAttached(this.resourceKindColumn).get(container.getIndex()) - 1;

        if (remaining == 0) {
            remaining = kindIndex >= 0 ? Math.max(MINIMUM_GATHER_TIME, requireAttached(this.gatherTimes).get(kindIndex)) : MINIMUM_GATHER_TIME;
        }

        remainingTimes.set(index, --remaining);

        if (remaining > 0) {
            return false;
        }

        int containerIndex = container.getIndex();
        int taken = Math.min(this.getGatherAmount(worker, kindIndex), amounts.get(containerIndex));
        IntColumn carried = requireAttached(this.carriedAmounts);
        EventChannel<ResourcesGatheredEvent> channel = requireAttached(this.gathered);

        amounts.set(containerIndex, amounts.get(containerIndex) - taken);
        requireAttached(this.carriedKinds).set(index, requireAttached(this.resourceKindColumn).get(containerIndex));
        carried.set(index, carried.get(index) + taken);

        if (channel.isListened() && kindIndex >= 0) {
            ResourcesGatheredEvent event = channel.prepare();

            event.set(worker, container, requireAttached(this.resourceKinds).get(kindIndex), taken);
            channel.publish(event);
        }

        if (amounts.get(containerIndex) == 0) {
            requireAttached(this.game).getUnitLifecycle().remove(container, RemovalCause.DEPLETED);
        }

        return true;
    }

    /**
     * Delivers what a worker carries to its owner at a drop-off. A delivery of a positive amount publishes a {@link ResourcesDeliveredEvent}.
     * <p>
     * Adds the carried amount to the owner's amount in the game's {@link EconomySystem}; the worker carries nothing afterwards.
     *
     * @param worker  the worker
     * @param dropOff the drop-off the worker delivers to
     * @return the delivered amount, {@code 0} if the worker carried nothing or has no owner
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int deliver(@NotNull Unit worker, @NotNull Unit dropOff) {
        IntColumn kinds = requireAttached(this.carriedKinds);
        IntColumn amounts = requireAttached(this.carriedAmounts);
        int index = worker.getIndex();
        ResourceKind kind = this.findKind(kinds.get(index));
        int amount = amounts.get(index);
        Player owner = worker.findOwner();
        Game attachedGame = requireAttached(this.game);

        kinds.set(index, NONE);
        amounts.set(index, 0);

        if (kind == null || owner == null || amount == 0) {
            return 0;
        }

        EconomySystem economy = attachedGame.getSystem(EconomySystem.KEY);
        EventChannel<ResourcesDeliveredEvent> channel = requireAttached(this.delivered);

        economy.setAmount(owner, kind, economy.getAmount(owner, kind) + amount);

        if (channel.isListened()) {
            ResourcesDeliveredEvent event = channel.prepare();

            event.set(worker, dropOff, kind, amount);
            channel.publish(event);
        }

        return amount;
    }

    /**
     * Finds where a worker delivers what it carries.
     * <p>
     * Finds the nearest completed unit on the map of the worker's owner whose type has the tag {@link UnitTag#RESOURCE_DEPOT} and accepts the
     * carried kind.
     *
     * @param worker the worker
     * @return the drop-off, the first in allocation order among equally near ones, or {@code null} if the owner has none
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @Nullable Unit findDropOff(@NotNull Unit worker) {
        EntityPool<Unit> pool = requireAttached(this.units);
        TypeTable<UnitType> table = requireAttached(this.unitTypes);
        IntColumn tagColumn = requireAttached(this.tags);
        IntColumn acceptedColumn = requireAttached(this.acceptedResources);
        int carriedKindIndex = requireAttached(this.carriedKinds).get(worker.getIndex()) - 1;
        Player owner = worker.findOwner();
        Unit nearest = null;
        long nearestDistance = Long.MAX_VALUE;

        if (owner == null) {
            return null;
        }

        for (Unit candidate = pool.findFirstUsed(); candidate != null; candidate = pool.findNextUsed(candidate)) {
            UnitType type = candidate.findType();
            int typeIndex = type != null ? table.indexOf(type) : TypeRegistry.NO_INDEX;

            if (candidate.findOwner() != owner || typeIndex == TypeRegistry.NO_INDEX ||
                !TypeSetProperty.contains(tagColumn, this.tagWordCount, typeIndex, this.depotTagIndex) ||
                !this.accepts(acceptedColumn, typeIndex, carriedKindIndex) || !candidate.isComplete() || isOffMap(candidate)) {
                continue;
            }

            long distance = IntegerMathUtils.getSquaredDistance(candidate.getPositionX(), candidate.getPositionY(),
                                                                worker.getPositionX(), worker.getPositionY());

            if (distance < nearestDistance) {
                nearest         = candidate;
                nearestDistance = distance;
            }
        }

        return nearest;
    }

    private boolean isHarvesting(@NotNull Unit unit) {
        int index = unit.getIndex();

        return requireAttached(this.gatherTargets).getEncoded(index) != EntityRef.NONE || requireAttached(this.carriedAmounts).get(index) > 0;
    }

    /**
     * Returns the amount of one trip of a kind: the worker type's amount of the kind or else the kind's amount, at least one.
     */
    private int getGatherAmount(@NotNull Unit worker, int kindIndex) {
        if (kindIndex < 0) {
            return MINIMUM_GATHER_AMOUNT;
        }

        UnitType type = worker.findType();
        int typeIndex = type != null ? requireAttached(this.unitTypes).indexOf(type) : TypeRegistry.NO_INDEX;
        int kindCount = requireAttached(this.resourceKinds).getCount();
        int amount = typeIndex != TypeRegistry.NO_INDEX ? requireAttached(this.workerGatherAmounts).get(typeIndex * kindCount + kindIndex) : 0;

        return Math.max(MINIMUM_GATHER_AMOUNT, amount > 0 ? amount : requireAttached(this.gatherAmounts).get(kindIndex));
    }

    /**
     * Checks whether a drop-off type accepts a resource kind: it names the kind, or it names none.
     */
    private boolean accepts(@NotNull IntColumn acceptedColumn, int typeIndex, int kindIndex) {
        for (int word = 0; word < this.resourceWordCount; word++) {
            if (acceptedColumn.get(typeIndex * this.resourceWordCount + word) != 0) {
                return kindIndex >= 0 && TypeSetProperty.contains(acceptedColumn, this.resourceWordCount, typeIndex, kindIndex);
            }
        }

        return true;
    }

    private @Nullable ResourceKind findKind(int value) {
        return value != NONE ? requireAttached(this.resourceKinds).get(value - 1) : null;
    }
}
