package org.fogofwarlabs.sc4j.engine.economy;

import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Lets every player pay everything: the {@link EconomySystem} of a game without economy, which the game definition registers when the mod
 * registers none. Every player holds the most of every resource kind ({@link Integer#MAX_VALUE}) and is provided the most of every capacity kind,
 * uses none of it, can afford every cost and has the capacity for every unit; spending takes nothing, and the changes of amounts and capacities
 * are ignored. It keeps no state.
 */
public final class UnlimitedEconomy implements EconomySystem {
    /**
     * Creates an {@link UnlimitedEconomy} instance.
     */
    public UnlimitedEconomy() {
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * The unlimited economy uses nothing.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
    }

    /**
     * Returns the amount of a resource kind a player holds.
     *
     * @param player       the player
     * @param resourceKind the resource kind
     * @return {@link Integer#MAX_VALUE}: every player holds the most of every resource kind
     */
    @Override
    public int getAmount(@NotNull Player player, @NotNull ResourceKind resourceKind) {
        return Integer.MAX_VALUE;
    }

    /**
     * Sets the amount of a resource kind a player holds.
     * <p>
     * The unlimited economy ignores it.
     *
     * @param player       the player
     * @param resourceKind the resource kind
     * @param amount       the amount
     */
    @Override
    public void setAmount(@NotNull Player player, @NotNull ResourceKind resourceKind, int amount) {
    }

    /**
     * Checks whether a player holds every amount of a cost.
     *
     * @param player the player
     * @param cost   the cost
     * @return {@code true}: every player can pay every cost
     */
    @Override
    public boolean canAfford(@NotNull Player player, @NotNull ResourceCost cost) {
        return true;
    }

    /**
     * Takes a cost from a player if the player can pay all of it.
     * <p>
     * The unlimited economy takes nothing.
     *
     * @param player the player
     * @param cost   the cost
     * @return {@code true}: the cost counts as taken
     */
    @Override
    public boolean spend(@NotNull Player player, @NotNull ResourceCost cost) {
        return true;
    }

    /**
     * Gives a cost back to a player, for example when production is cancelled.
     * <p>
     * The unlimited economy ignores it.
     *
     * @param player the player
     * @param cost   the cost
     */
    @Override
    public void refund(@NotNull Player player, @NotNull ResourceCost cost) {
    }

    /**
     * Returns the capacity of a kind the units of a player provide.
     *
     * @param player  the player
     * @param kind    the capacity kind
     * @param faction the faction of a kind that counts per faction; ignored for any other kind
     * @return {@link Integer#MAX_VALUE}: every player has the most of every capacity kind
     */
    @Override
    public int getCapacityProvided(@NotNull Player player, @NotNull CapacityKind kind, @Nullable Faction faction) {
        return Integer.MAX_VALUE;
    }

    /**
     * Returns the capacity of a kind the units of a player use.
     *
     * @param player  the player
     * @param kind    the capacity kind
     * @param faction the faction of a kind that counts per faction; ignored for any other kind
     * @return {@code 0}: no player uses any capacity
     */
    @Override
    public int getCapacityUsed(@NotNull Player player, @NotNull CapacityKind kind, @Nullable Faction faction) {
        return 0;
    }

    /**
     * Changes the capacity of every kind a number of units of a type provide to a player ({@code UnitProperties.CAPACITY_PROVIDED}), in the
     * capacity of the type's faction for a kind that counts per faction.
     * <p>
     * The unlimited economy ignores it.
     *
     * @param player the player
     * @param type   the unit type
     * @param count  the number of units, negative when they are lost
     */
    @Override
    public void addCapacityProvided(@NotNull Player player, @NotNull UnitType type, int count) {
    }

    /**
     * Changes the capacity of a kind the units of a player provide.
     * <p>
     * The unlimited economy ignores it.
     *
     * @param player  the player
     * @param kind    the capacity kind
     * @param faction the faction of a kind that counts per faction, for which {@code null} changes nothing; ignored for any other kind
     * @param change  the change, negative when a provider is lost
     */
    @Override
    public void addCapacityProvided(@NotNull Player player, @NotNull CapacityKind kind, @Nullable Faction faction, int change) {
    }

    /**
     * Changes the capacity of every kind a number of units of a type use for a player ({@code UnitProperties.CAPACITY_USED}), in the capacity
     * of the type's faction for a kind that counts per faction.
     * <p>
     * The unlimited economy ignores it.
     *
     * @param player the player
     * @param type   the unit type
     * @param count  the number of units, negative when they are lost
     */
    @Override
    public void addCapacityUsed(@NotNull Player player, @NotNull UnitType type, int count) {
    }

    /**
     * Changes the capacity of a kind the units of a player use.
     * <p>
     * The unlimited economy ignores it.
     *
     * @param player  the player
     * @param kind    the capacity kind
     * @param faction the faction of a kind that counts per faction, for which {@code null} changes nothing; ignored for any other kind
     * @param change  the change, negative when a unit is lost
     */
    @Override
    public void addCapacityUsed(@NotNull Player player, @NotNull CapacityKind kind, @Nullable Faction faction, int change) {
    }

    /**
     * Checks whether a player has the free capacity of every kind one more unit of a type uses.
     *
     * @param player the player
     * @param type   the unit type
     * @return {@code true}: every player has the capacity for every unit
     */
    @Override
    public boolean hasCapacityFor(@NotNull Player player, @NotNull UnitType type) {
        return true;
    }
}
