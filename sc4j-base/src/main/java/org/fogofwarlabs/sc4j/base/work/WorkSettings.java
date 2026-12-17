package org.fogofwarlabs.sc4j.base.work;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.time.Duration;

/**
 * Holds the sizes and timeouts of a work service: the number of threads of the background pool, the number of threads of the compute pool
 * (the caller of a compute call also takes part) and the time a scope waits at its close for the work that still runs.
 */
public final class WorkSettings {
    /**
     * The time a scope waits at its close by default.
     */
    public static final @NotNull Duration DEFAULT_STOP_TIMEOUT = Duration.ofSeconds(2);

    private static final int MINIMUM_BACKGROUND_THREADS = 2;
    private static final int MAXIMUM_BACKGROUND_THREADS = 12;
    private static final int BACKGROUND_DIVISOR = 2;

    /**
     * Builds {@link WorkSettings} instances, starting from the defaults of this computer.
     */
    public static final class Builder {
        private int backgroundThreads;
        private int computeThreads;

        private @NotNull Duration stopTimeout;

        /**
         * Creates a {@link Builder} instance with the defaults of a computer.
         *
         * @param processors the processors of the computer
         */
        private Builder(int processors) {
            this.backgroundThreads = Math.clamp(processors / BACKGROUND_DIVISOR, MINIMUM_BACKGROUND_THREADS, MAXIMUM_BACKGROUND_THREADS);
            this.computeThreads    = Math.max(1, processors - 1);

            this.stopTimeout = DEFAULT_STOP_TIMEOUT;
        }

        /**
         * Sets the number of threads of the background pool.
         *
         * @param backgroundThreads the thread count, at least {@code 1}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the count is less than {@code 1}
         */
        public @NotNull Builder setBackgroundThreads(int backgroundThreads) {
            if (backgroundThreads < 1) {
                throw Exceptions.newIllegalArgumentException("Invalid background thread count: {0}", backgroundThreads);
            }

            this.backgroundThreads = backgroundThreads;

            return this;
        }

        /**
         * Sets the number of threads of the compute pool; the caller of a compute call also takes part.
         *
         * @param computeThreads the thread count, at least {@code 1}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the count is less than {@code 1}
         */
        public @NotNull Builder setComputeThreads(int computeThreads) {
            if (computeThreads < 1) {
                throw Exceptions.newIllegalArgumentException("Invalid compute thread count: {0}", computeThreads);
            }

            this.computeThreads = computeThreads;

            return this;
        }

        /**
         * Sets the time a scope waits at its close for the work that still runs.
         *
         * @param stopTimeout the time, not negative
         * @return this instance for chaining
         * @throws IllegalArgumentException if the time is negative
         */
        public @NotNull Builder setStopTimeout(@NotNull Duration stopTimeout) {
            if (stopTimeout.isNegative()) {
                throw Exceptions.newIllegalArgumentException("Invalid stop timeout: {0}", stopTimeout);
            }

            this.stopTimeout = stopTimeout;

            return this;
        }

        /**
         * Builds a {@link WorkSettings} instance with the values set.
         *
         * @return the created {@link WorkSettings} instance
         */
        public @NotNull WorkSettings build() {
            return new WorkSettings(this);
        }
    }

    /**
     * Creates a {@link Builder} instance with the defaults of this computer: the background threads half the processors, at least
     * {@value #MINIMUM_BACKGROUND_THREADS} and at most {@value #MAXIMUM_BACKGROUND_THREADS}, the compute threads one less than the processors,
     * at least {@code 1}, and the stop timeout {@link #DEFAULT_STOP_TIMEOUT}.
     *
     * @return the created {@link Builder} instance
     */
    public static @NotNull Builder builder() {
        return new Builder(Runtime.getRuntime().availableProcessors());
    }

    /**
     * Creates a {@link WorkSettings} instance with the defaults of this computer ({@link #builder()}).
     *
     * @return the created {@link WorkSettings} instance
     */
    public static @NotNull WorkSettings createDefault() {
        return builder().build();
    }


    private final int backgroundThreads;
    private final int computeThreads;

    private final @NotNull Duration stopTimeout;

    private WorkSettings(@NotNull Builder builder) {
        this.backgroundThreads = builder.backgroundThreads;
        this.computeThreads    = builder.computeThreads;

        this.stopTimeout = builder.stopTimeout;
    }

    /**
     * @return the number of threads of the background pool
     */
    public int getBackgroundThreads() {
        return this.backgroundThreads;
    }

    /**
     * @return the number of threads of the compute pool, without the caller of a compute call
     */
    public int getComputeThreads() {
        return this.computeThreads;
    }

    /**
     * @return the time a scope waits at its close for the work that still runs
     */
    public @NotNull Duration getStopTimeout() {
        return this.stopTimeout;
    }
}
