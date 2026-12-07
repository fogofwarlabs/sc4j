package org.fogofwarlabs.sc4j.engine.lockstep;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds why a participant departed from a lockstep session, as a code that travels with its departure ({@link PeerDeparture},
 * {@link LockstepTransport#leave}). The engine names two codes: {@link #NONE} for a departure without a reason of the participant's own,
 * such as a drop, and {@link #LEAVE} for a person who left the game. A game names its own reasons with any other code ({@link #of}); two
 * reasons with the same code are equal.
 */
public final class DepartureReason {
    /**
     * The reason of a departure without a reason of the participant's own, such as a drop; code {@code 0}.
     */
    public static final @NotNull DepartureReason NONE = new DepartureReason(0);
    /**
     * The reason of a participant whose person left the game; code {@code 1}.
     */
    public static final @NotNull DepartureReason LEAVE = new DepartureReason(1);

    /**
     * Returns the reason of a code: {@link #NONE} or {@link #LEAVE} for their codes, otherwise a reason of a game's own code.
     *
     * @param code the code
     * @return the reason
     */
    public static @NotNull DepartureReason of(int code) {
        if (code == NONE.code) {
            return NONE;
        }

        if (code == LEAVE.code) {
            return LEAVE;
        }

        return new DepartureReason(code);
    }

    private final int code;

    private DepartureReason(int code) {
        this.code = code;
    }

    /**
     * @return the code of the reason, as the transports carry it
     */
    public int getCode() {
        return this.code;
    }


    /**
     * Compares the codes of two reasons.
     *
     * @param other the other object
     * @return {@code true} if the other object is a {@link DepartureReason} of the same code, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof DepartureReason reason && this.code == reason.code;
    }

    /**
     * @return the hash code of the code
     */
    @Override
    public int hashCode() {
        return Integer.hashCode(this.code);
    }

    /**
     * @return the code, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return Integer.toString(this.code);
    }
}
