package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Sets how a {@link RollbackSession} takes the ticks between two snapshots of its timeline: a fixed interval ({@link #fixed}), or an interval
 * the session chooses from the measured costs ({@link #adaptive()}, {@link AdaptiveSnapshotInterval}). A setting is immutable.
 */
public abstract class SnapshotIntervalSetting {
    private static final @NotNull SnapshotIntervalSetting ADAPTIVE = new AdaptiveSetting();

    /**
     * Holds a fixed interval.
     */
    private static final class FixedSetting extends SnapshotIntervalSetting {
        private final int ticks;

        private FixedSetting(int ticks) {
            this.ticks = ticks;
        }

        /**
         * Applies the setting to a session when it is set: fixes the session's interval from the next capture on.
         *
         * @param session the session
         */
        @Override
        void apply(@NotNull RollbackSession session) {
            session.fixSnapshotInterval(this.ticks);
        }

        /**
         * Returns the interval of the next captures after a new tick of a session.
         * <p>
         * Returns the current interval, which the setting fixed.
         *
         * @param chooser       the session's chooser of an adaptive interval
         * @param current       the current interval
         * @param presentTick   the present tick of the session's timeline
         * @param confirmedTick the ticks of the session's timeline whose inputs are final
         * @param tickRate      the current tick rate
         * @return the interval, the current one to keep it
         */
        @Override
        int chooseTicks(@NotNull AdaptiveSnapshotInterval chooser, int current, int presentTick, int confirmedTick, @NotNull TickRate tickRate) {
            return current;
        }

        /**
         * @param object the other object
         * @return {@code true} if the other object is a fixed setting of the same interval, {@code false} otherwise
         */
        @Override
        public boolean equals(@Nullable Object object) {
            return object instanceof FixedSetting other && other.ticks == this.ticks;
        }

        /**
         * @return the hash code of the interval
         */
        @Override
        public int hashCode() {
            return Integer.hashCode(this.ticks);
        }

        /**
         * @return the interval, for diagnostics
         */
        @Override
        public @NotNull String toString() {
            return "fixed " + this.ticks;
        }
    }

    /**
     * Holds the interval the session chooses.
     */
    private static final class AdaptiveSetting extends SnapshotIntervalSetting {
        /**
         * Applies the setting to a session when it is set: keeps the session's current interval.
         *
         * @param session the session
         */
        @Override
        void apply(@NotNull RollbackSession session) {
        }

        /**
         * Returns the interval of the next captures after a new tick of a session.
         * <p>
         * Returns the interval the chooser takes from the measured costs.
         *
         * @param chooser       the session's chooser of an adaptive interval
         * @param current       the current interval
         * @param presentTick   the present tick of the session's timeline
         * @param confirmedTick the ticks of the session's timeline whose inputs are final
         * @param tickRate      the current tick rate
         * @return the interval, the current one to keep it
         */
        @Override
        int chooseTicks(@NotNull AdaptiveSnapshotInterval chooser, int current, int presentTick, int confirmedTick, @NotNull TickRate tickRate) {
            return chooser.choose(presentTick, confirmedTick, tickRate);
        }

        /**
         * @return the name of the setting, for diagnostics
         */
        @Override
        public @NotNull String toString() {
            return "adaptive";
        }
    }

    /**
     * Creates a {@link SnapshotIntervalSetting} instance of a fixed interval.
     *
     * @param ticks the ticks between two snapshots, at least {@code 1}
     * @return the created {@link SnapshotIntervalSetting} instance
     * @throws IllegalArgumentException if the ticks are below {@code 1}
     */
    public static @NotNull SnapshotIntervalSetting fixed(int ticks) {
        if (ticks < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid snapshot interval: {0}", ticks);
        }

        return new FixedSetting(ticks);
    }

    /**
     * @return the shared setting of an interval the session chooses from the measured costs, starting at its current interval
     */
    public static @NotNull SnapshotIntervalSetting adaptive() {
        return ADAPTIVE;
    }


    private SnapshotIntervalSetting() {
    }


    /**
     * Applies the setting to a session when it is set.
     *
     * @param session the session
     */
    abstract void apply(@NotNull RollbackSession session);

    /**
     * Returns the interval of the next captures after a new tick of a session.
     *
     * @param chooser       the session's chooser of an adaptive interval
     * @param current       the current interval
     * @param presentTick   the present tick of the session's timeline
     * @param confirmedTick the ticks of the session's timeline whose inputs are final
     * @param tickRate      the current tick rate
     * @return the interval, the current one to keep it
     */
    abstract int chooseTicks(@NotNull AdaptiveSnapshotInterval chooser, int current, int presentTick, int confirmedTick, @NotNull TickRate tickRate);
}
