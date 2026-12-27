package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the team of a player slot ({@link PlayerSlot#getTeam}), as a number that travels with the setup and the room. The players of one team
 * start as allies ({@link #isAlliedWith}); {@link #NONE} is no team, whose player is allied with no one. A game keeps the teams a slot can
 * choose in its own rules. Two teams with the same number are equal.
 */
public final class Team {
    /**
     * No team; its player is allied with no one. Number {@code -1}.
     */
    public static final @NotNull Team NONE = new Team(-1);

    /**
     * Returns the team of a number.
     *
     * @param number the team number, at least {@code 0}, or {@code -1} for {@link #NONE}
     * @return the team, {@link #NONE} for {@code -1}
     * @throws IllegalArgumentException if the number is below {@code -1}
     */
    public static @NotNull Team of(int number) {
        if (number == NONE.number) {
            return NONE;
        }

        if (number < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid team: {0}", number);
        }

        return new Team(number);
    }


    private final int number;

    private Team(int number) {
        this.number = number;
    }

    /**
     * @return the team number, as the setup and the room carry it: at least {@code 0}, {@code -1} for {@link #NONE}
     */
    public int getNumber() {
        return this.number;
    }

    /**
     * Checks whether the players of this team and of another team are allies by their teams.
     *
     * @param other the other team
     * @return {@code true} if both are the same team other than {@link #NONE}, {@code false} otherwise
     */
    public boolean isAlliedWith(@NotNull Team other) {
        return this != NONE && this.number == other.number;
    }


    /**
     * Compares the numbers of two teams.
     *
     * @param other the other object
     * @return {@code true} if the other object is a {@link Team} of the same number, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof Team team && this.number == team.number;
    }

    /**
     * @return the hash code of the number
     */
    @Override
    public int hashCode() {
        return Integer.hashCode(this.number);
    }

    /**
     * @return the number, or {@code none} for {@link #NONE}, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this == NONE ? "none" : Integer.toString(this.number);
    }
}
