package org.fogofwarlabs.sc4j.engine.economy;

import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds what each player owns and may spend: the amount of every resource kind of the content, and the capacity of every capacity kind
 * ({@link CapacityKind}: supply, power, population ...) the player's units provide and use. Production, harvesting, triggers and computer players
 * read and change it here.
 * <p>
 * Resource kinds, capacity kinds and factions are the identities registered in the game content. A capacity kind that counts per faction
 * ({@code CapacityKindProperties.PER_FACTION}) has one capacity per faction: the units of a faction provide and use only it, and units without
 * faction none; any other capacity kind has one capacity per player, whatever the faction.
 * <p>
 * Determinism contract: every operation changes only the named player's values, draws no random value and allocates nothing; {@link #spend}
 * changes all amounts of a cost or none. An implementation that holds the values mixes them into the state hash in player order, then kind order.
 * <p>
 * A game without economy system gets {@link UnlimitedEconomy}, under which everything is free.
 */
public interface EconomySystem extends GameSystem {
    /**
     * The key of the economy system.
     */
    @NotNull SystemKey<EconomySystem> KEY = SystemKey.of("economy", EconomySystem.class);

    /**
     * Returns the amount of a resource kind a player holds.
     *
     * @param player       the player
     * @param resourceKind the resource kind
     * @return the amount
     */
    int getAmount(@NotNull Player player, @NotNull ResourceKind resourceKind);

    /**
     * Sets the amount of a resource kind a player holds.
     *
     * @param player       the player
     * @param resourceKind the resource kind
     * @param amount       the amount
     */
    void setAmount(@NotNull Player player, @NotNull ResourceKind resourceKind, int amount);

    /**
     * Checks whether a player holds every amount of a cost.
     *
     * @param player the player
     * @param cost   the cost
     * @return {@code true} if the player can pay the cost, {@code false} otherwise
     */
    boolean canAfford(@NotNull Player player, @NotNull ResourceCost cost);

    /**
     * Takes a cost from a player if the player can pay all of it.
     *
     * @param player the player
     * @param cost   the cost
     * @return {@code true} if the cost was taken, {@code false} if nothing changed
     */
    boolean spend(@NotNull Player player, @NotNull ResourceCost cost);

    /**
     * Gives a cost back to a player, for example when production is cancelled.
     *
     * @param player the player
     * @param cost   the cost
     */
    void refund(@NotNull Player player, @NotNull ResourceCost cost);

    /**
     * Returns the capacity of a kind the units of a player provide.
     *
     * @param player  the player
     * @param kind    the capacity kind
     * @param faction the faction of a kind that counts per faction; ignored for any other kind
     * @return the provided capacity, {@code 0} for a kind that counts per faction without a faction
     */
    int getCapacityProvided(@NotNull Player player, @NotNull CapacityKind kind, @Nullable Faction faction);

    /**
     * Returns the capacity of a kind the units of a player use.
     *
     * @param player  the player
     * @param kind    the capacity kind
     * @param faction the faction of a kind that counts per faction; ignored for any other kind
     * @return the used capacity, {@code 0} for a kind that counts per faction without a faction
     */
    int getCapacityUsed(@NotNull Player player, @NotNull CapacityKind kind, @Nullable Faction faction);

    /**
     * Changes the capacity of every kind a number of units of a type provide to a player ({@code UnitProperties.CAPACITY_PROVIDED}), in the
     * capacity of the type's faction for a kind that counts per faction.
     *
     * @param player the player
     * @param type   the unit type
     * @param count  the number of units, negative when they are lost
     */
    void addCapacityProvided(@NotNull Player player, @NotNull UnitType type, int count);

    /**
     * Changes the capacity of a kind the units of a player provide.
     *
     * @param player  the player
     * @param kind    the capacity kind
     * @param faction the faction of a kind that counts per faction, for which {@code null} changes nothing; ignored for any other kind
     * @param change  the change, negative when a provider is lost
     */
    void addCapacityProvided(@NotNull Player player, @NotNull CapacityKind kind, @Nullable Faction faction, int change);

    /**
     * Changes the capacity of every kind a number of units of a type use for a player ({@code UnitProperties.CAPACITY_USED}), in the capacity
     * of the type's faction for a kind that counts per faction.
     *
     * @param player the player
     * @param type   the unit type
     * @param count  the number of units, negative when they are lost
     */
    void addCapacityUsed(@NotNull Player player, @NotNull UnitType type, int count);

    /**
     * Changes the capacity of a kind the units of a player use.
     *
     * @param player  the player
     * @param kind    the capacity kind
     * @param faction the faction of a kind that counts per faction, for which {@code null} changes nothing; ignored for any other kind
     * @param change  the change, negative when a unit is lost
     */
    void addCapacityUsed(@NotNull Player player, @NotNull CapacityKind kind, @Nullable Faction faction, int change);

    /**
     * Checks whether a player has the free capacity of every kind one more unit of a type uses.
     *
     * @param player the player
     * @param type   the unit type
     * @return {@code true} if the used capacity of every kind the type uses stays within the provided capacity with one more unit, {@code false} otherwise
     */
    boolean hasCapacityFor(@NotNull Player player, @NotNull UnitType type);
}
