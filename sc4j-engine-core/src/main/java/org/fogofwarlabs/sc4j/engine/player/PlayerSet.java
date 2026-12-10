package org.fogofwarlabs.sc4j.engine.player;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/**
 * Holds a set of the players of one game: one bit per player slot index, sized to the player count of the game. A set is an immutable value;
 * the operations that change it return a new set and leave this one as it is. Two sets are equal when they have the same player count and the
 * same players.
 * <p>
 * Determinism contract: the queries read the bits only and allocate nothing; players are visited in ascending slot index order
 * ({@link #findNextIndex}).
 */
public final class PlayerSet {
    /**
     * The number of players one word of the set holds.
     */
    public static final int WORD_SIZE = Long.SIZE;
    /**
     * The shift that gives the word of a player index.
     */
    private static final int WORD_SHIFT = 6;
    /**
     * The mask that gives the bit of a player index in its word.
     */
    private static final int BIT_MASK = WORD_SIZE - 1;

    /**
     * The multiplier of the hash code.
     */
    private static final int HASH_MULTIPLIER = 31;

    /**
     * Creates a {@link PlayerSet} instance without players.
     *
     * @param playerCount the number of players of the game, at least {@code 0}
     * @return the created {@link PlayerSet} instance
     * @throws IllegalArgumentException if the player count is negative
     */
    public static @NotNull PlayerSet none(int playerCount) {
        return new PlayerSet(playerCount, new long[getWordCount(playerCount)]);
    }

    /**
     * Creates a {@link PlayerSet} instance with every player of a game.
     *
     * @param playerCount the number of players of the game, at least {@code 0}
     * @return the created {@link PlayerSet} instance
     * @throws IllegalArgumentException if the player count is negative
     */
    public static @NotNull PlayerSet all(int playerCount) {
        long[] words = new long[getWordCount(playerCount)];

        for (int index = 0; index < playerCount; index++) {
            words[index >>> WORD_SHIFT] |= 1L << (index & BIT_MASK);
        }

        return new PlayerSet(playerCount, words);
    }

    /**
     * Creates a {@link PlayerSet} instance with the given players.
     *
     * @param playerCount the number of players of the game, at least {@code 0}
     * @param players     the players, each with a slot index below the player count
     * @return the created {@link PlayerSet} instance
     * @throws IllegalArgumentException  if the player count is negative
     * @throws IndexOutOfBoundsException if a player's slot index is not below the player count
     */
    public static @NotNull PlayerSet of(int playerCount, @NotNull Player @NotNull ... players) {
        long[] words = new long[getWordCount(playerCount)];

        for (Player player : players) {
            int index = checkIndex(playerCount, player.getIndex());

            words[index >>> WORD_SHIFT] |= 1L << (index & BIT_MASK);
        }

        return new PlayerSet(playerCount, words);
    }

    /**
     * Returns the number of words a set of a player count holds.
     *
     * @param playerCount the number of players of the game, at least {@code 0}
     * @return the word count
     * @throws IllegalArgumentException if the player count is negative
     */
    public static int getWordCount(int playerCount) {
        if (playerCount < 0) {
            throw Exceptions.newIllegalArgumentException("A player set needs a player count of at least 0: {0}", playerCount);
        }

        return (playerCount + BIT_MASK) >>> WORD_SHIFT;
    }

    private static int checkIndex(int playerCount, int index) {
        if (index < 0 || index >= playerCount) {
            throw Exceptions.newIndexOutOfBoundsException("No player {0}; the set holds {1}.", index, playerCount);
        }

        return index;
    }


    private final int playerCount;
    private final long @NotNull [] words;

    private PlayerSet(int playerCount, long @NotNull [] words) {
        this.playerCount = playerCount;
        this.words       = words;
    }

    /**
     * @return the number of players of the game the set is sized to
     */
    public int getPlayerCount() {
        return this.playerCount;
    }

    /**
     * @return the number of players in the set
     */
    public int getSize() {
        int size = 0;

        for (long word : this.words) {
            size += Long.bitCount(word);
        }

        return size;
    }

    /**
     * @return {@code true} if the set holds no player, {@code false} otherwise
     */
    public boolean isEmpty() {
        for (long word : this.words) {
            if (word != 0L) {
                return false;
            }
        }

        return true;
    }

    /**
     * @return the number of words of the set
     */
    public int getWordCount() {
        return this.words.length;
    }

    /**
     * Returns one word of the set: the players of slot indices {@code wordIndex * 64} up to {@code wordIndex * 64 + 63}, the lowest index in the
     * lowest bit.
     *
     * @param wordIndex the word index, below {@link #getWordCount()}
     * @return the word
     * @throws IndexOutOfBoundsException if the word index is out of range
     */
    public long getWord(int wordIndex) {
        if (wordIndex < 0 || wordIndex >= this.words.length) {
            throw Exceptions.newIndexOutOfBoundsException("No word {0}; the set has {1}.", wordIndex, this.words.length);
        }

        return this.words[wordIndex];
    }


    /**
     * Checks whether the set holds a player.
     *
     * @param player the player
     * @return {@code true} if the player is in the set, {@code false} otherwise or if its slot index is not below the player count
     */
    public boolean contains(@NotNull Player player) {
        int index = player.getIndex();

        return index < this.playerCount && (this.words[index >>> WORD_SHIFT] & 1L << (index & BIT_MASK)) != 0L;
    }

    /**
     * Finds the next player of the set from a slot index on.
     *
     * @param fromIndex the first slot index to look at, at least {@code 0}
     * @return the slot index of the next player in the set, or {@code -1} if none follows
     */
    public int findNextIndex(int fromIndex) {
        int index = Math.max(fromIndex, 0);

        while (index < this.playerCount) {
            long word = this.words[index >>> WORD_SHIFT] >>> (index & BIT_MASK);

            if (word != 0L) {
                return index + Long.numberOfTrailingZeros(word);
            }

            index = (index | BIT_MASK) + 1;
        }

        return -1;
    }

    /**
     * Creates a {@link PlayerSet} instance with the players of this set and one more.
     *
     * @param player the added player
     * @return the created {@link PlayerSet} instance, or this set if it holds the player already
     * @throws IndexOutOfBoundsException if the player's slot index is not below the player count
     */
    public @NotNull PlayerSet with(@NotNull Player player) {
        int index = checkIndex(this.playerCount, player.getIndex());

        if (this.contains(player)) {
            return this;
        }

        long[] changed = this.words.clone();

        changed[index >>> WORD_SHIFT] |= 1L << (index & BIT_MASK);

        return new PlayerSet(this.playerCount, changed);
    }

    /**
     * Creates a {@link PlayerSet} instance with the players of this set but one.
     *
     * @param player the removed player
     * @return the created {@link PlayerSet} instance, or this set if it does not hold the player
     */
    public @NotNull PlayerSet without(@NotNull Player player) {
        if (!this.contains(player)) {
            return this;
        }

        int index = player.getIndex();
        long[] changed = this.words.clone();

        changed[index >>> WORD_SHIFT] &= ~(1L << (index & BIT_MASK));

        return new PlayerSet(this.playerCount, changed);
    }

    /**
     * Creates a {@link PlayerSet} instance with the players of this set and of another set of the same player count.
     *
     * @param other the other set
     * @return the created {@link PlayerSet} instance
     * @throws IllegalArgumentException if the other set has another player count
     */
    public @NotNull PlayerSet union(@NotNull PlayerSet other) {
        if (other.playerCount != this.playerCount) {
            throw Exceptions.newIllegalArgumentException("The player sets hold {0} and {1} players.", this.playerCount, other.playerCount);
        }

        long[] changed = this.words.clone();

        for (int index = 0; index < changed.length; index++) {
            changed[index] |= other.words[index];
        }

        return new PlayerSet(this.playerCount, changed);
    }


    /**
     * Indicates whether some other object is "equal to" this one.
     *
     * @param other the reference object with which to compare
     * @return {@code true} if this object is the same as the other argument, {@code false} otherwise
     * @implSpec Equal to any {@link PlayerSet} with the same player count and the same players.
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof PlayerSet set && this.playerCount == set.playerCount && Arrays.equals(this.words, set.words);
    }

    /**
     * Returns a hash code value for the object.
     *
     * @return a hash code value for this object
     * @implSpec Combines the player count and the players, consistent with {@link #equals(Object)}.
     */
    @Override
    public int hashCode() {
        return HASH_MULTIPLIER * this.playerCount + Arrays.hashCode(this.words);
    }

    /**
     * {@return a string representation of the object}
     *
     * @implSpec Lists the slot indices of the players in ascending order, for diagnostics.
     */
    @Override
    public @NotNull String toString() {
        StringBuilder text = new StringBuilder("PlayerSet[");

        for (int index = this.findNextIndex(0); index >= 0; index = this.findNextIndex(index + 1)) {
            if (text.charAt(text.length() - 1) != '[') {
                text.append(", ");
            }

            text.append(index);
        }

        return text.append(']').toString();
    }
}
