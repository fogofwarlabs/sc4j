package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.session.InputMode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the input delay and the mode a machine of a tick-stamped network game chose for its own inputs ({@link DelayPolicy}): its local
 * commands run that many ticks after the tick they were given in, and a missing remote input is waited for or predicted.
 */
public final class DelayChoice {
    private final int delay;
    private final @NotNull InputMode mode;

    /**
     * Creates a {@link DelayChoice} instance.
     *
     * @param delay the input delay in ticks, {@code 0} or more
     * @param mode  the mode
     * @throws IllegalArgumentException if the delay is negative
     */
    public DelayChoice(int delay, @NotNull InputMode mode) {
        if (delay < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid input delay: {0}", delay);
        }

        this.delay = delay;
        this.mode  = mode;
    }

    /**
     * @return the input delay in ticks
     */
    public int getDelay() {
        return this.delay;
    }

    /**
     * @return the mode
     */
    public @NotNull InputMode getMode() {
        return this.mode;
    }


    /**
     * Tests whether another choice has the same delay and mode.
     *
     * @param other the other object
     * @return {@code true} if the other object is a choice of the same delay and mode, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof DelayChoice choice && choice.delay == this.delay && choice.mode == this.mode;
    }

    /**
     * @return the hash code of the delay and the mode
     */
    @Override
    public int hashCode() {
        return this.delay * InputMode.values().length + this.mode.ordinal();
    }

    /**
     * @return the delay and the mode, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.mode + " " + this.delay;
    }
}
