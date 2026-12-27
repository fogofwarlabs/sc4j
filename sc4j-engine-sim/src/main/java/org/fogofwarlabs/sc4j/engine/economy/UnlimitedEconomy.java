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
 * Lets every player pay everything: the {@link EconomySystem} of a game without economy. Every player holds {@link Integer#MAX_VALUE} of every
 * resource kind, is provided {@link Integer#MAX_VALUE} of every capacity kind and uses none. Changes of amounts, capacities and capacity limits
 * are ignored, so it publishes no {@link ResourceAmountChangedEvent}. It keeps no state.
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
     * Does nothing.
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
     * @return {@link Integer#MAX_VALUE}
     */
    @Override
    public int getAmount(@NotNull Player player, @NotNull ResourceKind resourceKind) {
        return Integer.MAX_VALUE;
    }

    /**
     * Sets the amount of a resource kind a player holds.
     * <p>
     * Does nothing.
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
     * @return {@code true} always
     */
    @Override
    public boolean canAfford(@NotNull Player player, @NotNull ResourceCost cost) {
        return true;
    }

    /**
     * Takes a cost from a player if the player can pay all of it.
     * <p>
     * Takes nothing.
     *
     * @param player the player
     * @param cost   the cost
     * @return {@code true} always
     */
    @Override
    public boolean spend(@NotNull Player player, @NotNull ResourceCost cost) {
        return true;
    }

    /**
     * Gives a cost back to a player, for example when production is cancelled.
     * <p>
     * Does nothing.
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
     * @return {@link Integer#MAX_VALUE}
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
     * @return {@code 0}
     */
    @Override
    public int getCapacityUsed(@NotNull Player player, @NotNull CapacityKind kind, @Nullable Faction faction) {
        return 0;
    }

    /**
     * Returns the most capacity of a kind the units of a player provide.
     *
     * @param player  the player
     * @param kind    the capacity kind
     * @param faction the faction of a kind that counts per faction; ignored for any other kind
     * @return {@link #NO_CAPACITY_LIMIT}
     */
    @Override
    public int getCapacityLimit(@NotNull Player player, @NotNull CapacityKind kind, @Nullable Faction faction) {
        return NO_CAPACITY_LIMIT;
    }

    /**
     * Sets the most capacity of a kind the units of a player provide; the provided capacity counts up to it ({@link #getCapacityProvided},
     * {@link #hasCapacityFor}).
     * <p>
     * Does nothing.
     *
     * @param player  the player
     * @param kind    the capacity kind
     * @param faction the faction of a kind that counts per faction, for which {@code null} changes nothing; ignored for any other kind
     * @param limit   the limit, at least {@code 0}, or {@link #NO_CAPACITY_LIMIT} for none
     */
    @Override
    public void setCapacityLimit(@NotNull Player player, @NotNull CapacityKind kind, @Nullable Faction faction, int limit) {
    }

    /**
     * Changes the capacity of every kind a number of units of a type provide to a player ({@code UnitProperties.CAPACITY_PROVIDED}), in the
     * capacity of the type's faction for a kind that counts per faction.
     * <p>
     * Does nothing.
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
     * Does nothing.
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
     * Does nothing.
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
     * Does nothing.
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
     * @return {@code true} always
     */
    @Override
    public boolean hasCapacityFor(@NotNull Player player, @NotNull UnitType type) {
        return true;
    }
}
