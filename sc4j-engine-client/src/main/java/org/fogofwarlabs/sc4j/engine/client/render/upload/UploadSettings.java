package org.fogofwarlabs.sc4j.engine.client.render.upload;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.time.Duration;

/**
 * Holds the limits of an {@link UploadService}: the bytes prepared uploads may stage before more are admitted, the number of preparations that
 * run at a time, the render-thread commit time per frame and whether commits run on a thread of their own through a shared context.
 */
public final class UploadSettings {
    /**
     * The staged byte limit by default: 512 MiB.
     */
    public static final long DEFAULT_STAGED_BYTE_LIMIT = 512L << 20;
    /**
     * The render-thread commit time per frame by default.
     */
    public static final @NotNull Duration DEFAULT_FRAME_COMMIT_BUDGET = Duration.ofMillis(3);

    /**
     * Builds {@link UploadSettings} instances, starting from the defaults.
     */
    public static final class Builder {
        private long stagedByteLimit;
        private int prepareParallelism;

        private @NotNull Duration frameCommitBudget;
        private boolean sharedContextUsed;

        private Builder() {
            this.stagedByteLimit    = DEFAULT_STAGED_BYTE_LIMIT;
            this.prepareParallelism = 0;

            this.frameCommitBudget = DEFAULT_FRAME_COMMIT_BUDGET;
            this.sharedContextUsed = true;
        }

        /**
         * Sets the bytes prepared uploads may stage before more are admitted; an upload larger than the limit is prepared alone.
         *
         * @param stagedByteLimit the limit in bytes, at least {@code 1}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the limit is less than {@code 1}
         */
        public @NotNull Builder setStagedByteLimit(long stagedByteLimit) {
            if (stagedByteLimit < 1) {
                throw Exceptions.newIllegalArgumentException("Invalid staged byte limit: {0}", stagedByteLimit);
            }

            this.stagedByteLimit = stagedByteLimit;

            return this;
        }

        /**
         * Sets the number of preparations that run at a time, by default derived from the work's background lane.
         *
         * @param prepareParallelism the number of preparations, at least {@code 1}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the number is less than {@code 1}
         */
        public @NotNull Builder setPrepareParallelism(int prepareParallelism) {
            if (prepareParallelism < 1) {
                throw Exceptions.newIllegalArgumentException("Invalid prepare parallelism: {0}", prepareParallelism);
            }

            this.prepareParallelism = prepareParallelism;

            return this;
        }

        /**
         * Sets the render-thread commit time per frame.
         *
         * @param frameCommitBudget the time, not negative
         * @return this instance for chaining
         * @throws IllegalArgumentException if the time is negative
         */
        public @NotNull Builder setFrameCommitBudget(@NotNull Duration frameCommitBudget) {
            if (frameCommitBudget.isNegative()) {
                throw Exceptions.newIllegalArgumentException("Invalid frame commit budget: {0}", frameCommitBudget);
            }

            this.frameCommitBudget = frameCommitBudget;

            return this;
        }

        /**
         * Sets whether commits run on a thread of their own when the device shares its data with a loader context
         * ({@link org.fogofwarlabs.sc4j.engine.client.render.GraphicsDevice#createSharedContext}), by default {@code true}.
         *
         * @param sharedContextUsed {@code true} to commit on a thread of a shared context, {@code false} to commit on the render thread
         * @return this instance for chaining
         */
        public @NotNull Builder setSharedContextUsed(boolean sharedContextUsed) {
            this.sharedContextUsed = sharedContextUsed;

            return this;
        }

        /**
         * Builds a {@link UploadSettings} instance with the values set.
         *
         * @return the created {@link UploadSettings} instance
         */
        public @NotNull UploadSettings build() {
            return new UploadSettings(this);
        }
    }

    /**
     * Creates a {@link Builder} instance with the defaults: the staged byte limit {@link #DEFAULT_STAGED_BYTE_LIMIT}, the prepare parallelism
     * derived from the work's background lane, the frame commit budget {@link #DEFAULT_FRAME_COMMIT_BUDGET} and a shared context used where
     * the device has one.
     *
     * @return the created {@link Builder} instance
     */
    public static @NotNull Builder builder() {
        return new Builder();
    }

    /**
     * Creates a {@link UploadSettings} instance with the defaults ({@link #builder()}).
     *
     * @return the created {@link UploadSettings} instance
     */
    public static @NotNull UploadSettings createDefault() {
        return builder().build();
    }


    private final long stagedByteLimit;
    private final int prepareParallelism;

    private final @NotNull Duration frameCommitBudget;
    private final boolean sharedContextUsed;

    private UploadSettings(@NotNull Builder builder) {
        this.stagedByteLimit    = builder.stagedByteLimit;
        this.prepareParallelism = builder.prepareParallelism;

        this.frameCommitBudget = builder.frameCommitBudget;
        this.sharedContextUsed = builder.sharedContextUsed;
    }

    /**
     * @return the bytes prepared uploads may stage before more are admitted
     */
    public long getStagedByteLimit() {
        return this.stagedByteLimit;
    }

    /**
     * Returns the number of preparations that run at a time. By default ({@code 0}) the upload service runs one fewer than the work's background
     * lane runs at a time, at least two, and at most as many as the lane.
     *
     * @return the number of preparations, or {@code 0} to derive it from the background lane
     */
    public int getPrepareParallelism() {
        return this.prepareParallelism;
    }

    /**
     * @return the render-thread commit time per frame
     */
    public @NotNull Duration getFrameCommitBudget() {
        return this.frameCommitBudget;
    }

    /**
     * @return {@code true} if commits run on a thread of a shared context where the device has one, {@code false} if they run on the render thread
     */
    public boolean isSharedContextUsed() {
        return this.sharedContextUsed;
    }
}
