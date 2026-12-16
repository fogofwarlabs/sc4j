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
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycleListener;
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

/**
 * Holds the resources and capacities of every player in flat arrays: the default {@link EconomySystem}. The arrays are sized on attach from
 * the player count, the resource kinds, the capacity kinds and the factions, and start at {@code 0}.
 * {@snippet :
 * builder.useSystem(EconomySystem.KEY, context -> new StandardEconomySystem());
 *}
 * <p>
 * The capacities of a unit type ({@link UnitProperties#CAPACITY_PROVIDED}, {@link UnitProperties#CAPACITY_USED}) and its faction
 * ({@link UnitProperties#FACTION}) are read from the game's unit type table at every call.
 * <p>
 * A unit uses its type's capacity from its spawn and provides it once complete, until it leaves the game; an owner or type change moves both
 * ({@link UnitLifecycleListener}).
 * <p>
 * Determinism contract: the system mixes the amounts, then the provided and the used capacities into the state hash, each in player order, then
 * capacity kind order, then faction order for a kind that counts per faction.
 */
public final class StandardEconomySystem implements EconomySystem, UnitLifecycleListener, StateHashContributor, SnapshotContributor {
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

    private int playerCount;
    private int resourceKindCount;
    private int capacityKindCount;
    private int capacitySlotCount;
    private int @NotNull [] capacityOffsets;
    private boolean @NotNull [] perFaction;

    private int @NotNull [] amounts;
    private int @NotNull [] provided;
    private int @NotNull [] used;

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

        this.playerCount       = 0;
        this.resourceKindCount = 0;
        this.capacityKindCount = 0;
        this.capacitySlotCount = 0;
        this.capacityOffsets   = new int[0];
        this.perFaction        = new boolean[0];

        this.amounts  = new int[0];
        this.provided = new int[0];
        this.used     = new int[0];
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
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

        this.playerCount       = game.getPlayerCount();
        this.resourceKindCount = content.getTypes(ResourceKind.KIND).getCount();
        this.capacityKindCount = capacities.getCount();
        this.capacitySlotCount = slotCount;
        this.capacityOffsets   = offsets;
        this.perFaction        = factionKinds;

        this.amounts  = new int[this.playerCount * this.resourceKindCount];
        this.provided = new int[this.playerCount * slotCount];
        this.used     = new int[this.playerCount * slotCount];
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
        this.amounts[this.getAmountIndex(player, resourceKind)] = amount;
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

        for (int index = 0; index < cost.getCount(); index++) {
            this.amounts[this.getAmountIndex(player, cost.getKind(index))] -= cost.getAmount(index);
        }

        return true;
    }

    /**
     * Gives a cost back to a player, for example when production is cancelled.
     *
     * @param player the player
     * @param cost   the cost
     */
    @Override
    public void refund(@NotNull Player player, @NotNull ResourceCost cost) {
        for (int index = 0; index < cost.getCount(); index++) {
            this.amounts[this.getAmountIndex(player, cost.getKind(index))] += cost.getAmount(index);
        }
    }

    /**
     * Returns the capacity of a kind the units of a player provide.
     *
     * @param player  the player
     * @param kind    the capacity kind
     * @param faction the faction of a kind that counts per faction; ignored for any other kind
     * @return the provided capacity, {@code 0} for a kind that counts per faction without a faction
     */
    @Override
    public int getCapacityProvided(@NotNull Player player, @NotNull CapacityKind kind, @Nullable Faction faction) {
        int slot = this.getCapacitySlot(player, this.requireCapacityKindIndex(kind), this.getFactionIndex(faction));

        return slot != NO_SLOT ? this.provided[slot] : 0;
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
     * @return {@code true} if one more unit stays within the provided capacity of every kind, {@code false} otherwise
     */
    @Override
    public boolean hasCapacityFor(@NotNull Player player, @NotNull UnitType type) {
        IntColumn amounts = requireAttached(this.capacitiesUsed);
        int typeIndex = requireAttached(this.unitTypes).requireIndex(type);
        int factionIndex = requireAttached(this.unitFactions).get(typeIndex);

        for (int kind = 0; kind < this.capacityKindCount; kind++) {
            int amount = amounts.get(typeIndex * this.capacityKindCount + kind);
            int slot = amount > 0 ? this.getCapacitySlot(player, kind, factionIndex) : NO_SLOT;

            if (slot != NO_SLOT && this.used[slot] + amount > this.provided[slot]) {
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
     * Called when a unit is spawned: it has its owner, type and position and is
     * {@link org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState#SPAWNED}; its pool columns hold their reset values.
     * <p>
     * Adds the capacity the unit's type uses to its owner.
     *
     * @param unit the spawned unit
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void onSpawned(@NotNull Unit unit) {
        this.addCapacities(unit.getOwner(), unit.getType(), false, 1);
    }

    /**
     * Called when a unit is complete ({@link org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState#COMPLETE}).
     * <p>
     * Adds the capacity the unit's type provides to its owner.
     *
     * @param unit the completed unit
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void onCompleted(@NotNull Unit unit) {
        Player owner = unit.getOwner();
        UnitType type = unit.getType();

        if (owner != null && type != null) {
            this.addCapacityProvided(owner, type, 1);
        }
    }

    /**
     * Called when a complete unit is under construction again
     * ({@link org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState#UNDER_CONSTRUCTION}), for example one that morphs into a building: it no
     * longer counts as completed nor provides its capacity.
     * <p>
     * Takes the capacity the unit's type provides from its owner.
     *
     * @param unit the unit under construction again
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void onConstructionRestarted(@NotNull Unit unit) {
        Player owner = unit.getOwner();
        UnitType type = unit.getType();

        if (owner != null && type != null) {
            this.addCapacityProvided(owner, type, -1);
        }
    }

    /**
     * Called when a unit leaves the game, before its slot is freed: it still has its owner, its type and the lifecycle state it had.
     * <p>
     * Takes the capacity the unit uses, and the capacity it provides if it is complete, from its owner.
     *
     * @param unit  the removed unit
     * @param cause why the unit leaves the game
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void onRemoved(@NotNull Unit unit, @NotNull RemovalCause cause) {
        this.addCapacities(unit.getOwner(), unit.getType(), unit.isComplete(), -1);
    }

    /**
     * Called when a unit has a new owner: a player of the game, or none ({@link Unit#getOwner()} is {@code null}) for an owner the game has no
     * player for.
     * <p>
     * Moves the capacity the unit uses, and the capacity it provides if it is complete, from the previous owner to the new one; a unit without
     * owner uses and provides none.
     *
     * @param unit          the unit with its new owner
     * @param previousOwner the owner the unit had before, or {@code null} if no player owned it
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void onOwnerChanged(@NotNull Unit unit, @Nullable Player previousOwner) {
        this.addCapacities(previousOwner, unit.getType(), unit.isComplete(), -1);
        this.addCapacities(unit.getOwner(), unit.getType(), unit.isComplete(), 1);
    }

    /**
     * Called when a unit in the game has a new type, for example one that morphs into another, or moves to or from no type
     * ({@link org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle#setType}): the new type ({@link Unit#getType()}) is {@code null} for no type.
     * <p>
     * Moves the capacity the unit uses, and the capacity it provides if it is complete, from the previous type to the new one; no type uses
     * and provides none.
     *
     * @param unit         the unit with its new type
     * @param previousType the type the unit had before, or {@code null} if it had none
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void onTypeChanged(@NotNull Unit unit, @Nullable UnitType previousType) {
        this.addCapacities(unit.getOwner(), previousType, unit.isComplete(), -1);
        this.addCapacities(unit.getOwner(), unit.getType(), unit.isComplete(), 1);
    }

    /**
     * Mixes this part of the simulation state into the hash: the amounts, the provided and the used capacities.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        hash.mixArray(this.amounts);
        hash.mixArray(this.provided);
        hash.mixArray(this.used);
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
     * Writes this part of the simulation state: the resource amounts, then the capacities provided and used.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInts(this.amounts);
        writer.writeInts(this.provided);
        writer.writeInts(this.used);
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
