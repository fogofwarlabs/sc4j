package org.fogofwarlabs.sc4j.engine.client.render.residency;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.upload.UploadPriority;
import org.jetbrains.annotations.NotNull;

/**
 * Creates the engine's residency policies: everything resident from the open of its pool ({@link #residentAtOpen()}), or a byte budget with
 * least-recently-used eviction ({@link #budgeted}).
 */
public final class ResidencyPolicies {
    /**
     * Requests every entry as {@link UploadPriority#PRELOAD} when it is tracked and evicts nothing.
     */
    private static final class ResidentAtOpen implements ResidencyPolicy {
        /**
         * Called when the pool starts tracking an entry: requests it as {@link UploadPriority#PRELOAD}.
         *
         * @param control the control of the pool
         * @param entry   the tracked entry
         */
        @Override
        public void onTracked(@NotNull ResidencyControl control, @NotNull ResidentEntry entry) {
            control.request(entry, UploadPriority.PRELOAD);
        }

        /**
         * Makes room for a resource about to become resident: evicts nothing.
         *
         * @param control       the control of the pool
         * @param incomingBytes the bytes the resource holds on the device
         */
        @Override
        public void makeRoom(@NotNull ResidencyControl control, long incomingBytes) {
            // Everything stays resident.
        }

        /**
         * Called at the end of each frame: evicts nothing.
         *
         * @param control the control of the pool
         */
        @Override
        public void onFrameEnd(@NotNull ResidencyControl control) {
            // Everything stays resident.
        }

        @Override
        public @NotNull String toString() {
            return "ResidentAtOpen";
        }
    }

    /**
     * Keeps the resident bytes under a limit by evicting the least recently used entries.
     */
    private static final class Budgeted implements ResidencyPolicy {
        private final long byteLimit;
        private final boolean currentFrameProtected;

        private Budgeted(long byteLimit, boolean currentFrameProtected) {
            this.byteLimit             = byteLimit;
            this.currentFrameProtected = currentFrameProtected;
        }

        /**
         * Called when the pool starts tracking an entry: requests nothing; the entry is uploaded at its first acquire.
         *
         * @param control the control of the pool
         * @param entry   the tracked entry
         */
        @Override
        public void onTracked(@NotNull ResidencyControl control, @NotNull ResidentEntry entry) {
            // Entries are uploaded on use.
        }

        /**
         * Makes room for a resource about to become resident: evicts the least recently used entries until the resource fits in the limit or
         * nothing is left to evict, leaving the entries of the current frame resident when the policy protects them.
         *
         * @param control       the control of the pool
         * @param incomingBytes the bytes the resource holds on the device
         */
        @Override
        public void makeRoom(@NotNull ResidencyControl control, long incomingBytes) {
            long limit = Math.max(0, this.byteLimit - incomingBytes);

            while (control.getResidentBytes() > limit) {
                ResidentEntry entry = control.findLeastRecentlyUsed(!this.currentFrameProtected);

                if (entry == null) {
                    return;
                }

                control.evict(entry);
            }
        }

        /**
         * Called at the end of each frame: evicts nothing; room is made when a resource comes in.
         *
         * @param control the control of the pool
         */
        @Override
        public void onFrameEnd(@NotNull ResidencyControl control) {
            // Room is made on demand.
        }

        @Override
        public @NotNull String toString() {
            return "Budgeted[byteLimit=" + this.byteLimit + ", currentFrameProtected=" + this.currentFrameProtected + "]";
        }
    }


    private ResidencyPolicies() {
    }

    /**
     * Creates a {@link ResidencyPolicy} instance that keeps every entry resident from the open of its pool: an entry is requested as
     * {@link UploadPriority#PRELOAD} when it is tracked and is never evicted ({@link ResidencyPool#awaitResident} waits for them).
     *
     * @return the created {@link ResidencyPolicy} instance
     */
    public static @NotNull ResidencyPolicy residentAtOpen() {
        return new ResidentAtOpen();
    }

    /**
     * Creates a {@link ResidencyPolicy} instance that keeps the resident bytes under a limit: entries are uploaded at their first acquire, and
     * the least recently used ones are evicted to make room for an incoming resource. A resource larger than the limit still becomes resident
     * alone.
     *
     * @param byteLimit             the bytes the pool's resident entries may hold on the device, at least {@code 1}
     * @param currentFrameProtected {@code true} to keep the entries used in the current frame resident even over the limit, {@code false} to evict them too
     * @return the created {@link ResidencyPolicy} instance
     * @throws IllegalArgumentException if the limit is below {@code 1}
     */
    public static @NotNull ResidencyPolicy budgeted(long byteLimit, boolean currentFrameProtected) {
        if (byteLimit < 1) {
            throw Exceptions.newIllegalArgumentException("The byte limit must be at least 1: {0}", byteLimit);
        }

        return new Budgeted(byteLimit, currentFrameProtected);
    }
}
