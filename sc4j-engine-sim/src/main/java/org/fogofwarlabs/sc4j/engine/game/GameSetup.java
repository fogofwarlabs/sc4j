package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.pool.PoolCapacities;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds the inputs a game is created from: the map, the player slots and the player count, the seed of the random generator, the options and
 * the pool sizes when they differ from the definition. The player count, the size of every per-player table of the game, comes only from
 * the setup: the highest slot index plus one, or a fixed count a mod's rules use for every game ({@link Builder#setPlayerCount}). Two
 * machines that create a game from the same definition and the same setup get the same game. A setup is an immutable value; what a game
 * draws or builds before its first tick belongs to the definition's initializers ({@link GameInitializer}), and a resumed game restores a
 * state snapshot.
 */
public final class GameSetup {
    /**
     * Builds {@link GameSetup} instances.
     */
    public static final class Builder {
        /**
         * The player count of a builder that takes it from the highest slot index.
         */
        private static final int PLAYER_COUNT_FROM_SLOTS = 0;

        private final @NotNull MapReference map;

        private final @NotNull List<@NotNull PlayerSlot> players;
        private int playerCount;

        private long seed;

        private @NotNull GameOptions options;
        private @NotNull PoolCapacities poolCapacities;

        /**
         * Creates a {@link Builder} instance without players, with seed {@code 0}, the default options and the pool capacities of the definition.
         *
         * @param map the map
         */
        public Builder(@NotNull MapReference map) {
            this.map = map;

            this.players     = new ArrayList<>();
            this.playerCount = PLAYER_COUNT_FROM_SLOTS;

            this.seed = 0L;

            this.options        = GameOptions.DEFAULTS;
            this.poolCapacities = PoolCapacities.EMPTY;
        }

        /**
         * Adds a player slot; slots are added in ascending slot index order.
         *
         * @param player the slot
         * @return this instance for chaining
         * @throws IllegalArgumentException if the slot index is not higher than the index of the previous slot
         */
        public @NotNull Builder addPlayer(@NotNull PlayerSlot player) {
            if (!this.players.isEmpty() && player.getSlotIndex() <= this.players.getLast().getSlotIndex()) {
                throw Exceptions.newIllegalArgumentException("Player slots are added in ascending order: {0} after {1}", player.getSlotIndex(),
                                                             this.players.getLast().getSlotIndex());
            }

            this.players.add(player);

            return this;
        }

        /**
         * Sets a fixed player count, for a mod whose rules use the same number of player slots in every game; every slot index must be below
         * it. Without it the player count is the highest slot index plus one.
         *
         * @param playerCount the player count, at least {@code 1}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the count is below {@code 1}
         */
        public @NotNull Builder setPlayerCount(int playerCount) {
            if (playerCount < 1) {
                throw Exceptions.newIllegalArgumentException("Invalid player count: {0}", playerCount);
            }

            this.playerCount = playerCount;

            return this;
        }

        /**
         * Sets the seed the random generator is created with.
         *
         * @param seed the seed
         * @return this instance for chaining
         */
        public @NotNull Builder setSeed(long seed) {
            this.seed = seed;

            return this;
        }

        /**
         * Sets the options.
         *
         * @param options the options
         * @return this instance for chaining
         */
        public @NotNull Builder setOptions(@NotNull GameOptions options) {
            this.options = options;

            return this;
        }

        /**
         * Sets pool capacities that replace those of the definition, for example for a map that needs larger pools; a pool capacity these
         * do not set keeps the definition's value.
         *
         * @param poolCapacities the pool capacities, {@link PoolCapacities#EMPTY} for those of the definition
         * @return this instance for chaining
         */
        public @NotNull Builder setPoolCapacities(@NotNull PoolCapacities poolCapacities) {
            this.poolCapacities = poolCapacities;

            return this;
        }


        /**
         * Builds a {@link GameSetup} instance.
         *
         * @return the built {@link GameSetup} instance
         * @throws IllegalArgumentException if a slot index is not below the fixed player count
         */
        public @NotNull GameSetup build() {
            int slotCount = this.players.isEmpty() ? 0 : this.players.getLast().getSlotIndex() + 1;

            if (this.playerCount != PLAYER_COUNT_FROM_SLOTS && slotCount > this.playerCount) {
                throw Exceptions.newIllegalArgumentException("The player slot {0} is not below the player count {1}.",
                                                             slotCount - 1, this.playerCount);
            }

            int resolvedPlayerCount = this.playerCount != PLAYER_COUNT_FROM_SLOTS ? this.playerCount : slotCount;

            return new GameSetup(this.map, List.copyOf(this.players), resolvedPlayerCount, this.seed, this.options, this.poolCapacities);
        }
    }

    private final @NotNull MapReference map;

    private final @NotNull List<@NotNull PlayerSlot> players;
    private final int playerCount;

    private final long seed;

    private final @NotNull GameOptions options;
    private final @NotNull PoolCapacities poolCapacities;

    private GameSetup(@NotNull MapReference map, @NotNull List<@NotNull PlayerSlot> players, int playerCount, long seed,
                      @NotNull GameOptions options, @NotNull PoolCapacities poolCapacities) {
        this.map = map;

        this.players     = players;
        this.playerCount = playerCount;

        this.seed = seed;

        this.options        = options;
        this.poolCapacities = poolCapacities;
    }

    /**
     * @return the map
     */
    public @NotNull MapReference getMap() {
        return this.map;
    }

    /**
     * @return the player slots in ascending slot index order
     */
    public @NotNull List<@NotNull PlayerSlot> getPlayers() {
        return this.players;
    }

    /**
     * @return the player count: the size of the per-player tables, above every slot index
     */
    public int getPlayerCount() {
        return this.playerCount;
    }

    /**
     * @return the seed the random generator is created with
     */
    public long getSeed() {
        return this.seed;
    }

    /**
     * @return the options
     */
    public @NotNull GameOptions getOptions() {
        return this.options;
    }

    /**
     * @return the pool capacities that replace those of the definition, {@link PoolCapacities#EMPTY} for none
     */
    public @NotNull PoolCapacities getPoolCapacities() {
        return this.poolCapacities;
    }
}
