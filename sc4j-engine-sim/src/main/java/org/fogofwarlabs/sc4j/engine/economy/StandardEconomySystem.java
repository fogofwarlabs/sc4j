package org.fogofwarlabs.sc4j.engine.economy;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.CapacityKindProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventBus;
import org.fogofwarlabs.sc4j.engine.event.EventChannel;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.lifecycle.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Arrays;

/**
 * Holds the resources and capacities of every player in flat arrays: the default {@link EconomySystem}. The arrays are sized on attach from
 * the player count, the resource kinds, the capacity kinds and the factions, and start at {@code 0}, the capacity limits at
 * {@link EconomySystem#NO_CAPACITY_LIMIT}.
 * {@snippet :
 * builder.useSystem(EconomySystem.KEY, context -> new StandardEconomySystem());
 *}
 * <p>
 * The capacities of a unit type ({@link UnitProperties#CAPACITY_PROVIDED}, {@link UnitProperties#CAPACITY_USED}) and its faction
 * ({@link UnitProperties#FACTION}) are read from the game's unit type table at every call.
 * <p>
 * A unit uses its type's capacity from its spawn and provides it once complete, until it leaves the game; an owner or type change moves both.
 * The system follows the unit lifecycle events ({@link UnitSpawnedEvent}, {@link UnitCompletedEvent}, {@link UnitConstructionRestartedEvent},
 * {@link UnitOwnerChangedEvent}, {@link UnitTypeChangedEvent}, {@link UnitRemovedEvent}).
 * <p>
 * A change of an amount publishes a {@link ResourceAmountChangedEvent} only while the event has a listener.
 * <p>
 * Determinism contract: the system mixes the amounts, then the provided capacities, the used capacities and the capacity limits into the state
 * hash, each in player order, then capacity kind order, then faction order for a kind that counts per faction. The provided capacities are mixed
 * as counted, without the limit.
 */
public class StandardEconomySystem implements EconomySystem, StateHashContributor, SnapshotContributor {
    /**
     * The capacity slot of a kind that counts per faction for a unit without faction.
     */
    private static final int NO_SLOT = -1;

    private static <T> @NotNull T requireAttached(@Nullable T value) {
        if (value == null) {
            throw Exceptions.newIllegalStateException("The standard economy system is not attached.");
        }

        return value;
    }


    private @Nullable TypeRegistry<ResourceKind> resourceKinds;
    private @Nullable TypeRegistry<CapacityKind> capacityKinds;
    private @Nullable TypeRegistry<Faction> factions;
    private @Nullable TypeRegistry<UnitType> unitTypes;

    private @Nullable IntColumn unitFactions;
    private @Nullable IntColumn capacitiesProvided;
    private @Nullable IntColumn capacitiesUsed;

    private @Nullable EventChannel<ResourceAmountChangedEvent> amountChanged;

    private int playerCount;
    private int resourceKindCount;
    private int capacityKindCount;
    private int capacitySlotCount;
    private int @NotNull [] capacityOffsets;
    private boolean @NotNull [] perFaction;

    private int @NotNull [] amounts;
    private int @NotNull [] provided;
    private int @NotNull [] used;
    private int @NotNull [] limits;

    /**
     * Creates a {@link StandardEconomySystem} instance that holds no value until it is attached.
     */
    public StandardEconomySystem() {
        this.resourceKinds = null;
        this.capacityKinds = null;
        this.factions      = null;
        this.unitTypes     = null;

        this.unitFactions       = null;
        this.capacitiesProvided = null;
        this.capacitiesUsed     = null;

        this.amountChanged = null;

        this.playerCount       = 0;
        this.resourceKindCount = 0;
        this.capacityKindCount = 0;
        this.capacitySlotCount = 0;
        this.capacityOffsets   = new int[0];
        this.perFaction        = new boolean[0];

        this.amounts  = new int[0];
        this.provided = new int[0];
        this.used     = new int[0];
        this.limits   = new int[0];
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Registers this system as a part of the game's state under the name of its key, then its listeners of the unit lifecycle events.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
        ContentDefinition content = game.getContent().getDefinition();
        TypeTable<UnitType> unitTable = game.getContent().getTable(UnitType.KIND);
        TypeRegistry<CapacityKind> capacities = content.getTypes(CapacityKind.KIND);
        int factionCount = content.getTypes(Faction.KIND).getCount();
        int[] offsets = new int[capacities.getCount()];
        boolean[] factionKinds = new boolean[capacities.getCount()];
        int slotCount = 0;

        for (int kind = 0; kind < offsets.length; kind++) {
            Boolean scoped = content.getDefinition(CapacityKind.KIND, kind).get(CapacityKindProperties.PER_FACTION);

            factionKinds[kind] = scoped != null && scoped;
            offsets[kind]      = slotCount;

            slotCount += factionKinds[kind] ? factionCount : 1;
        }

        this.resourceKinds = content.getTypes(ResourceKind.KIND);
        this.capacityKinds = capacities;
        this.factions      = content.getTypes(Faction.KIND);
        this.unitTypes     = content.getTypes(UnitType.KIND);

        this.unitFactions       = unitTable.getColumn(UnitProperties.FACTION);
        this.capacitiesProvided = unitTable.getColumn(UnitProperties.CAPACITY_PROVIDED);
        this.capacitiesUsed     = unitTable.getColumn(UnitProperties.CAPACITY_USED);

        this.amountChanged = game.getEvents().getChannel(ResourceAmountChangedEvent.TYPE);

        this.playerCount       = game.getPlayerCount();
        this.resourceKindCount = content.getTypes(ResourceKind.KIND).getCount();
        this.capacityKindCount = capacities.getCount();
        this.capacitySlotCount = slotCount;
        this.capacityOffsets   = offsets;
        this.perFaction        = factionKinds;

        this.amounts  = new int[this.playerCount * this.resourceKindCount];
        this.provided = new int[this.playerCount * slotCount];
        this.used     = new int[this.playerCount * slotCount];
        this.limits   = new int[this.playerCount * slotCount];

        Arrays.fill(this.limits, NO_CAPACITY_LIMIT);

        game.addStateContributor(EconomySystem.KEY.getName(), this, StateScope.SHARED);

        EventBus events = game.getEvents();

        events.addListener(UnitSpawnedEvent.TYPE, this::onUnitSpawned);
        events.addListener(UnitCompletedEvent.TYPE, this::onUnitCompleted);
        events.addListener(UnitConstructionRestartedEvent.TYPE, this::onUnitConstructionRestarted);
        events.addListener(UnitOwnerChangedEvent.TYPE, this::onUnitOwnerChanged);
        events.addListener(UnitTypeChangedEvent.TYPE, this::onUnitTypeChanged);
        events.addListener(UnitRemovedEvent.TYPE, this::onUnitRemoved);
    }

    /**
     * Returns the amount of a resource kind a player holds.
     *
     * @param player       the player
     * @param resourceKind the resource kind
     * @return the amount
     */
    @Override
    public int getAmount(@NotNull Player player, @NotNull ResourceKind resourceKind) {
        return this.amounts[this.getAmountIndex(player, resourceKind)];
    }

    /**
     * Sets the amount of a resource kind a player holds.
     *
     * @param player       the player
     * @param resourceKind the resource kind
     * @param amount       the amount
     */
    @Override
    public void setAmount(@NotNull Player player, @NotNull ResourceKind resourceKind, int amount) {
        this.changeAmount(player, resourceKind, amount);
    }

    /**
     * Checks whether a player holds every amount of a cost.
     *
     * @param player the player
     * @param cost   the cost
     * @return {@code true} if the player can pay the cost, {@code false} otherwise
     */
    @Override
    public boolean canAfford(@NotNull Player player, @NotNull ResourceCost cost) {
        for (int index = 0; index < cost.getCount(); index++) {
            if (this.getAmount(player, cost.getKind(index)) < cost.getAmount(index)) {
                return false;
            }
        }

        return true;
    }

    /**
     * Takes a cost from a player if the player can pay all of it.
     * <p>
     * Takes every amount of the cost first, then publishes the changes in the order of the cost's entries.
     *
     * @param player the player
     * @param cost   the cost
     * @return {@code true} if the cost was taken, {@code false} if nothing changed
     */
    @Override
    public boolean spend(@NotNull Player player, @NotNull ResourceCost cost) {
        if (!this.canAfford(player, cost)) {
            return false;
        }

        this.addCost(player, cost, -1);

        return true;
    }

    /**
     * Gives a cost back to a player, for example when production is cancelled.
     * <p>
     * Gives every amount of the cost back first, then publishes the changes in the order of the cost's entries.
     *
     * @param player the player
     * @param cost   the cost
     */
    @Override
    public void refund(@NotNull Player player, @NotNull ResourceCost cost) {
        this.addCost(player, cost, 1);
    }

    /**
     * Returns the capacity of a kind the units of a player provide, counted up to the limit of the capacity.
     *
     * @param player  the player
     * @param kind    the capacity kind
     * @param faction the faction of a kind that counts per faction; ignored for any other kind
     * @return the provided capacity, at most the limit, {@code 0} for a kind that counts per faction without a faction
     */
    @Override
    public int getCapacityProvided(@NotNull Player player, @NotNull CapacityKind kind, @Nullable Faction faction) {
        int slot = this.getCapacitySlot(player, this.requireCapacityKindIndex(kind), this.getFactionIndex(faction));

        return slot != NO_SLOT ? Math.min(this.provided[slot], this.limits[slot]) : 0;
    }

    /**
     * Returns the capacity of a kind the units of a player use.
     *
     * @param player  the player
     * @param kind    the capacity kind
     * @param faction the faction of a kind that counts per faction; ignored for any other kind
     * @return the used capacity, {@code 0} for a kind that counts per faction without a faction
     */
    @Override
    public int getCapacityUsed(@NotNull Player player, @NotNull CapacityKind kind, @Nullable Faction faction) {
        int slot = this.getCapacitySlot(player, this.requireCapacityKindIndex(kind), this.getFactionIndex(faction));

        return slot != NO_SLOT ? this.used[slot] : 0;
    }

    /**
     * Returns the most capacity of a kind the units of a player provide.
     *
     * @param player  the player
     * @param kind    the capacity kind
     * @param faction the faction of a kind that counts per faction; ignored for any other kind
     * @return the limit, {@link #NO_CAPACITY_LIMIT} for a capacity without limit or a kind that counts per faction without a faction
     */
    @Override
    public int getCapacityLimit(@NotNull Player player, @NotNull CapacityKind kind, @Nullable Faction faction) {
        int slot = this.getCapacitySlot(player, this.requireCapacityKindIndex(kind), this.getFactionIndex(faction));

        return slot != NO_SLOT ? this.limits[slot] : NO_CAPACITY_LIMIT;
    }

    /**
     * Sets the most capacity of a kind the units of a player provide; the provided capacity counts up to it ({@link #getCapacityProvided},
     * {@link #hasCapacityFor}).
     *
     * @param player  the player
     * @param kind    the capacity kind
     * @param faction the faction of a kind that counts per faction, for which {@code null} changes nothing; ignored for any other kind
     * @param limit   the limit, at least {@code 0}, or {@link #NO_CAPACITY_LIMIT} for none
     * @throws IllegalArgumentException if the limit is negative
     */
    @Override
    public void setCapacityLimit(@NotNull Player player, @NotNull CapacityKind kind, @Nullable Faction faction, int limit) {
        if (limit < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid capacity limit: {0}", limit);
        }

        int slot = this.getCapacitySlot(player, this.requireCapacityKindIndex(kind), this.getFactionIndex(faction));

        if (slot != NO_SLOT) {
            this.limits[slot] = limit;
        }
    }

    /**
     * Changes the capacity of every kind a number of units of a type provide to a player ({@code UnitProperties.CAPACITY_PROVIDED}), in the
     * capacity of the type's faction for a kind that counts per faction.
     *
     * @param player the player
     * @param type   the unit type
     * @param count  the number of units, negative when they are lost
     */
    @Override
    public void addCapacityProvided(@NotNull Player player, @NotNull UnitType type, int count) {
        this.addUnitCapacity(this.provided, requireAttached(this.capacitiesProvided), player, type, count);
    }

    /**
     * Changes the capacity of a kind the units of a player provide.
     *
     * @param player  the player
     * @param kind    the capacity kind
     * @param faction the faction of a kind that counts per faction, for which {@code null} changes nothing; ignored for any other kind
     * @param change  the change, negative when a provider is lost
     */
    @Override
    public void addCapacityProvided(@NotNull Player player, @NotNull CapacityKind kind, @Nullable Faction faction, int change) {
        int slot = this.getCapacitySlot(player, this.requireCapacityKindIndex(kind), this.getFactionIndex(faction));

        if (slot != NO_SLOT) {
            this.provided[slot] += change;
        }
    }

    /**
     * Changes the capacity of every kind a number of units of a type use for a player ({@code UnitProperties.CAPACITY_USED}), in the capacity
     * of the type's faction for a kind that counts per faction.
     *
     * @param player the player
     * @param type   the unit type
     * @param count  the number of units, negative when they are lost
     */
    @Override
    public void addCapacityUsed(@NotNull Player player, @NotNull UnitType type, int count) {
        this.addUnitCapacity(this.used, requireAttached(this.capacitiesUsed), player, type, count);
    }

    /**
     * Changes the capacity of a kind the units of a player use.
     *
     * @param player  the player
     * @param kind    the capacity kind
     * @param faction the faction of a kind that counts per faction, for which {@code null} changes nothing; ignored for any other kind
     * @param change  the change, negative when a unit is lost
     */
    @Override
    public void addCapacityUsed(@NotNull Player player, @NotNull CapacityKind kind, @Nullable Faction faction, int change) {
        int slot = this.getCapacitySlot(player, this.requireCapacityKindIndex(kind), this.getFactionIndex(faction));

        if (slot != NO_SLOT) {
            this.used[slot] += change;
        }
    }

    /**
     * Checks whether a player has the free capacity of every kind one more unit of a type uses.
     *
     * @param player the player
     * @param type   the unit type
     * @return {@code true} if one more unit stays within the provided capacity of every kind, counted up to its limit, {@code false} otherwise
     */
    @Override
    public boolean hasCapacityFor(@NotNull Player player, @NotNull UnitType type) {
        IntColumn amounts = requireAttached(this.capacitiesUsed);
        int typeIndex = requireAttached(this.unitTypes).requireIndex(type);
        int factionIndex = requireAttached(this.unitFactions).get(typeIndex);

        for (int kind = 0; kind < this.capacityKindCount; kind++) {
            int amount = amounts.get(typeIndex * this.capacityKindCount + kind);
            int slot = amount > 0 ? this.getCapacitySlot(player, kind, factionIndex) : NO_SLOT;

            if (slot != NO_SLOT && this.used[slot] + amount > Math.min(this.provided[slot], this.limits[slot])) {
                return false;
            }
        }

        return true;
    }

    private void addUnitCapacity(int @NotNull [] values, @NotNull IntColumn amounts, @NotNull Player player, @NotNull UnitType type, int count) {
        int typeIndex = requireAttached(this.unitTypes).requireIndex(type);
        int factionIndex = requireAttached(this.unitFactions).get(typeIndex);

        for (int kind = 0; kind < this.capacityKindCount; kind++) {
            int amount = amounts.get(typeIndex * this.capacityKindCount + kind);
            int slot = amount != 0 ? this.getCapacitySlot(player, kind, factionIndex) : NO_SLOT;

            if (slot != NO_SLOT) {
                values[slot] += count * amount;
            }
        }
    }

    /**
     * Adds a cost to the amounts of a player, {@code -1} times to take it and {@code 1} times to give it back, then publishes the change of each
     * entry with an amount other than {@code 0}.
     */
    private void addCost(@NotNull Player player, @NotNull ResourceCost cost, int sign) {
        EventChannel<ResourceAmountChangedEvent> channel = requireAttached(this.amountChanged);

        for (int index = 0; index < cost.getCount(); index++) {
            this.amounts[this.getAmountIndex(player, cost.getKind(index))] += sign * cost.getAmount(index);
        }

        for (int index = 0; index < cost.getCount() && channel.isListened(); index++) {
            ResourceKind kind = cost.getKind(index);
            int change = sign * cost.getAmount(index);

            if (change != 0) {
                int amount = this.getAmount(player, kind);
                ResourceAmountChangedEvent event = channel.prepare();

                event.set(player, kind, amount - change, amount);
                channel.publish(event);
            }
        }
    }

    /**
     * Sets the amount of a resource kind a player holds and publishes the change if the amount differs.
     */
    private void changeAmount(@NotNull Player player, @NotNull ResourceKind resourceKind, int amount) {
        int index = this.getAmountIndex(player, resourceKind);
        int previousAmount = this.amounts[index];
        EventChannel<ResourceAmountChangedEvent> channel = requireAttached(this.amountChanged);

        this.amounts[index] = amount;

        if (previousAmount != amount && channel.isListened()) {
            ResourceAmountChangedEvent event = channel.prepare();

            event.set(player, resourceKind, previousAmount, amount);
            channel.publish(event);
        }
    }

    private int getAmountIndex(@NotNull Player player, @NotNull ResourceKind resourceKind) {
        int playerIndex = player.getIndex();
        TypeRegistry<ResourceKind> kinds = this.resourceKinds;
        int kindIndex = kinds != null ? kinds.indexOf(resourceKind) : TypeRegistry.NO_INDEX;

        if (playerIndex < 0 || playerIndex >= this.playerCount || kindIndex < 0 || kindIndex >= this.resourceKindCount) {
            throw Exceptions.newIndexOutOfBoundsException("No resource {0} of {1} in this game.", resourceKind, player);
        }

        return playerIndex * this.resourceKindCount + kindIndex;
    }

    private int requireCapacityKindIndex(@NotNull CapacityKind kind) {
        TypeRegistry<CapacityKind> kinds = this.capacityKinds;
        int kindIndex = kinds != null ? kinds.indexOf(kind) : TypeRegistry.NO_INDEX;

        if (kindIndex == TypeRegistry.NO_INDEX) {
            throw Exceptions.newIndexOutOfBoundsException("No capacity {0} in this game.", kind);
        }

        return kindIndex;
    }

    private int getFactionIndex(@Nullable Faction faction) {
        if (faction == null) {
            return TypeRegistry.NO_INDEX;
        }

        int factionIndex = requireAttached(this.factions).indexOf(faction);

        if (factionIndex == TypeRegistry.NO_INDEX) {
            throw Exceptions.newIndexOutOfBoundsException("No faction {0} in this game.", faction);
        }

        return factionIndex;
    }

    /**
     * Returns the index of a player's capacity of a kind in the capacity arrays.
     *
     * @param player       the player
     * @param kind         the capacity kind index
     * @param factionIndex the faction index, or {@link TypeRegistry#NO_INDEX} for none
     * @return the index, or {@link #NO_SLOT} for a kind that counts per faction without a faction
     */
    private int getCapacitySlot(@NotNull Player player, int kind, int factionIndex) {
        int playerIndex = player.getIndex();

        if (playerIndex < 0 || playerIndex >= this.playerCount) {
            throw Exceptions.newIndexOutOfBoundsException("No capacity of {0} in this game.", player);
        }

        if (!this.perFaction[kind]) {
            return playerIndex * this.capacitySlotCount + this.capacityOffsets[kind];
        }

        return factionIndex != TypeRegistry.NO_INDEX ? playerIndex * this.capacitySlotCount + this.capacityOffsets[kind] + factionIndex : NO_SLOT;
    }

    /**
     * Adds the capacity the unit's type uses to its owner.
     *
     * @param event the event of the spawned unit
     * @throws IllegalStateException if the system is not attached
     */
    protected void onUnitSpawned(@NotNull UnitSpawnedEvent event) {
        Unit unit = event.getUnit();

        this.addCapacities(unit.findOwner(), unit.findType(), false, 1);
    }

    /**
     * Adds the capacity the unit's type provides to its owner.
     *
     * @param event the event of the completed unit
     * @throws IllegalStateException if the system is not attached
     */
    protected void onUnitCompleted(@NotNull UnitCompletedEvent event) {
        Unit unit = event.getUnit();
        Player owner = unit.findOwner();
        UnitType type = unit.findType();

        if (owner != null && type != null) {
            this.addCapacityProvided(owner, type, 1);
        }
    }

    /**
     * Takes the capacity the unit's type provides from its owner.
     *
     * @param event the event of the unit under construction again
     * @throws IllegalStateException if the system is not attached
     */
    protected void onUnitConstructionRestarted(@NotNull UnitConstructionRestartedEvent event) {
        Unit unit = event.getUnit();
        Player owner = unit.findOwner();
        UnitType type = unit.findType();

        if (owner != null && type != null) {
            this.addCapacityProvided(owner, type, -1);
        }
    }

    /**
     * Takes the capacity the unit uses, and the capacity it provides if it is complete, from its owner.
     *
     * @param event the event of the removed unit
     * @throws IllegalStateException if the system is not attached
     */
    protected void onUnitRemoved(@NotNull UnitRemovedEvent event) {
        Unit unit = event.getUnit();

        this.addCapacities(unit.findOwner(), unit.findType(), unit.isComplete(), -1);
    }

    /**
     * Moves the capacity the unit uses, and the capacity it provides if it is complete, from the previous owner to the new one; a unit without
     * owner uses and provides none.
     *
     * @param event the event of the unit with its new owner
     * @throws IllegalStateException if the system is not attached
     */
    protected void onUnitOwnerChanged(@NotNull UnitOwnerChangedEvent event) {
        Unit unit = event.getUnit();
        Player previousOwner = event.findPreviousOwner();

        this.addCapacities(previousOwner, unit.findType(), unit.isComplete(), -1);
        this.addCapacities(unit.findOwner(), unit.findType(), unit.isComplete(), 1);
    }

    /**
     * Moves the capacity the unit uses, and the capacity it provides if it is complete, from the previous type to the new one; no type uses
     * and provides none.
     *
     * @param event the event of the unit with its new type
     * @throws IllegalStateException if the system is not attached
     */
    protected void onUnitTypeChanged(@NotNull UnitTypeChangedEvent event) {
        Unit unit = event.getUnit();
        UnitType previousType = event.findPreviousType();

        this.addCapacities(unit.findOwner(), previousType, unit.isComplete(), -1);
        this.addCapacities(unit.findOwner(), unit.findType(), unit.isComplete(), 1);
    }

    /**
     * Mixes this part of the simulation state into the hash: the amounts, the provided and the used capacities, and the capacity limits.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        hash.mixArray(this.amounts);
        hash.mixArray(this.provided);
        hash.mixArray(this.used);
        hash.mixArray(this.limits);
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes
     * only state that no other part's {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or getter reads, and writes the same
     * values on any thread. It never runs while the game runs a tick or while the same part writes its state for another capture. A part made of
     * other contributors answers for them too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that answers {@code false} is written
     * alone, after every part before it and before every part after it, as a single writer writes it.
     * <p>
     * Writing reads only this part's own state.
     *
     * @return {@code true}
     */
    @Override
    public boolean canCaptureConcurrently() {
        return true;
    }

    /**
     * Writes this part of the simulation state: the resource amounts, then the capacities provided and used, then the capacity limits.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInts(this.amounts);
        writer.writeInts(this.provided);
        writer.writeInts(this.used);
        writer.writeInts(this.limits);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or its values do not fit this part
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        reader.readInts(this.amounts);
        reader.readInts(this.provided);
        reader.readInts(this.used);
        reader.readInts(this.limits);
    }

    /**
     * Adds the capacity one unit of a type uses, and the capacity it provides if it is complete, to an owner; a negative count takes them away.
     * Does nothing without owner or type.
     */
    private void addCapacities(@Nullable Player owner, @Nullable UnitType type, boolean completed, int count) {
        if (owner == null || type == null) {
            return;
        }

        this.addCapacityUsed(owner, type, count);

        if (completed) {
            this.addCapacityProvided(owner, type, count);
        }
    }
}
