package org.fogofwarlabs.sc4j.engine.client.render.residency;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.GraphicsCapabilities;
import org.fogofwarlabs.sc4j.engine.client.render.upload.*;
import org.fogofwarlabs.sc4j.engine.resource.graphics.RoleSet;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.*;

/**
 * Keeps the GPU resources of tracked entries resident under one policy ({@link Residency#createPool}): sprite sheets ({@link #trackSheet})
 * and other resources ({@link #track}). Each entry is uploaded through the residency's {@link UploadService} when it is acquired or requested,
 * and released when the policy evicts it or it is closed. A game holds a pool per budget.
 * <p>
 * An acquire of an entry that is not resident requests it as {@link UploadPriority#NEEDED} and then waits for it or gives nothing, as its miss
 * action says ({@link #setMissAction}); an upload whose preparation finished is committed at once either way, a deferred one while the
 * frame's commit budget lasts ({@link UploadService#hasCommitBudget}). Before the pool commits or evicts on the render thread it runs its
 * before-commit hook ({@link #setBeforeCommit}), which flushes the caller's drawing. A failed entry is remembered, a bounded number per pool,
 * and not requested again until it is forgotten.
 * <p>
 * Tracking the same {@link SheetSource} or {@link SpriteSheet} instance, or an equal {@link GpuSource}, again gives the same entry. A pool is
 * used on the render thread.
 */
public final class ResidencyPool implements AutoCloseable {
    /**
     * The most failures a pool remembers; the oldest is forgotten first.
     */
    public static final int MAXIMUM_FAILURES = 64;

    /**
     * Gives the pool's policy its state and actions.
     */
    private final class Control implements ResidencyControl {
        /**
         * @return the frame counter of the residency ({@link Residency#beginFrame})
         */
        @Override
        public long getFrame() {
            return ResidencyPool.this.residency.getFrame();
        }

        /**
         * @return the bytes the pool's resident entries hold on the device
         */
        @Override
        public long getResidentBytes() {
            return ResidencyPool.this.residentBytes;
        }

        /**
         * @return the bytes the pool's pending uploads will hold on the device, as far as they are known
         */
        @Override
        public long getPendingBytes() {
            long bytes = 0;

            for (ResidentEntry entry : ResidencyPool.this.pending) {
                PendingUpload<?> upload = entry.upload;

                if (upload != null) {
                    bytes += upload.getDeviceBytes();
                }
            }

            return bytes;
        }

        /**
         * @return the limits of the device, such as the formats it stores natively ({@link GraphicsCapabilities#isNative})
         */
        @Override
        public @NotNull GraphicsCapabilities getCapabilities() {
            return ResidencyPool.this.residency.getUploads().getDevice().getCapabilities();
        }


        /**
         * Finds the resident entry used least recently.
         *
         * @param includeCurrentFrame {@code true} to consider entries used in the current frame, {@code false} to skip them
         * @return the entry, or {@code null} if no resident entry is considered
         */
        @Override
        public @Nullable ResidentEntry findLeastRecentlyUsed(boolean includeCurrentFrame) {
            ResidentEntry oldestEntry = ResidencyPool.this.oldest;

            if (oldestEntry == null || !includeCurrentFrame && oldestEntry.lastUsedFrame == this.getFrame()) {
                return null;
            }

            return oldestEntry;
        }

        /**
         * Evicts an entry: releases its GPU resources; it is requested again at its next acquire.
         *
         * @param entry the entry of the pool
         * @throws IllegalArgumentException if the entry belongs to another pool
         */
        @Override
        public void evict(@NotNull ResidentEntry entry) {
            ResidencyPool.this.requireOwn(entry);
            ResidencyPool.this.evict(entry);
        }

        /**
         * Requests an entry: uploads what it misses, or raises the priority of its pending upload.
         *
         * @param entry    the entry of the pool
         * @param priority the priority of the upload
         * @throws IllegalArgumentException if the entry belongs to another pool
         */
        @Override
        public void request(@NotNull ResidentEntry entry, @NotNull UploadPriority priority) {
            ResidencyPool.this.requireOwn(entry);
            ResidencyPool.this.request(entry, priority);
        }
    }


    private static void requireOptions(@NotNull ResidentSheet entry, @NotNull SheetTextureOptions options) {
        if (!entry.getOptions().equals(options)) {
            throw Exceptions.newIllegalArgumentException("The sheet is tracked with the options {0}, not {1}.", entry.getOptions(), options);
        }
    }


    private final @NotNull Residency residency;
    private final @NotNull String name;
    private final @NotNull ResidencyPolicy policy;
    private final @NotNull Control control;

    private final @NotNull Map<@NotNull SheetSource, @NotNull ResidentSheet> sheetsBySource;
    private final @NotNull Map<@NotNull SpriteSheet, @NotNull ResidentSheet> sheetsBySheet;
    private final @NotNull Map<@NotNull GpuSource<?>, @NotNull ResidentResource<?>> resources;
    private final @NotNull Set<@NotNull ResidentEntry> entries;
    private final @NotNull List<@NotNull ResidentEntry> pending;
    private final @NotNull Map<@NotNull ResidentEntry, @NotNull IOException> failures;

    private @Nullable ResidentEntry newest;
    private @Nullable ResidentEntry oldest;
    private long residentBytes;
    private int settledCount;

    private @NotNull MissAction missAction;
    private @NotNull Runnable beforeCommit;
    private @Nullable RoleSet defaultRoles;

    private boolean closed;

    /**
     * Creates a {@link ResidencyPool} instance without entries.
     *
     * @param residency the residency of the pool
     * @param name      the name of the pool, for diagnostics
     * @param policy    the policy of the pool
     */
    ResidencyPool(@NotNull Residency residency, @NotNull String name, @NotNull ResidencyPolicy policy) {
        this.residency = residency;
        this.name      = name;
        this.policy    = policy;
        this.control   = new Control();

        this.sheetsBySource = new IdentityHashMap<>();
        this.sheetsBySheet  = new IdentityHashMap<>();
        this.resources      = new HashMap<>();
        this.entries        = new LinkedHashSet<>();
        this.pending        = new ArrayList<>();
        this.failures       = new LinkedHashMap<>();

        this.newest        = null;
        this.oldest        = null;
        this.residentBytes = 0;
        this.settledCount  = 0;

        this.missAction   = MissAction.WAIT;
        this.beforeCommit = () -> {
        };
        this.defaultRoles = null;

        this.closed = false;
    }

    /**
     * @return the name of the pool, for diagnostics
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the policy of the pool
     */
    public @NotNull ResidencyPolicy getPolicy() {
        return this.policy;
    }

    /**
     * @return what an acquire without an action does when its entry is not resident, by default {@link MissAction#WAIT}
     */
    public @NotNull MissAction getMissAction() {
        return this.missAction;
    }

    /**
     * Sets what an acquire without an action does when its entry is not resident; the next acquire follows it.
     *
     * @param missAction the action
     */
    public void setMissAction(@NotNull MissAction missAction) {
        this.missAction = missAction;
    }

    /**
     * Sets the hook the pool runs on the render thread before it commits or evicts during an acquire, which flushes the caller's drawing so
     * that no queued drawing samples a texture that changes; by default it does nothing.
     *
     * @param beforeCommit the hook
     */
    public void setBeforeCommit(@NotNull Runnable beforeCommit) {
        this.beforeCommit = beforeCommit;
    }

    /**
     * @return the roles a sheet without roles of its own asks for when it is requested, or {@code null} for every role its sheet has
     */
    public @Nullable RoleSet findDefaultRoles() {
        return this.defaultRoles;
    }

    /**
     * Sets the roles a sheet asks for when it is requested, for example by the policy ({@link ResidencyControl#request}), while no role was
     * acquired or requested on it; by default every role its sheet has. The next request follows it.
     *
     * @param defaultRoles the roles, or {@code null} for every role of the sheet
     */
    public void setDefaultRoles(@Nullable RoleSet defaultRoles) {
        this.defaultRoles = defaultRoles;
    }

    /**
     * @return the bytes the pool's resident entries hold on the device
     */
    public long getResidentBytes() {
        return this.residentBytes;
    }

    /**
     * @return the entries whose upload is pending
     */
    public int getPendingCount() {
        return this.pending.size();
    }

    /**
     * Returns the progress of the pool's pending uploads: the share of the uploads requested since the pool last had none pending whose commit
     * ended ({@link PendingUpload#isCommitEnded}). It reaches {@code 1} while the last results still wait to be taken in;
     * {@link #getPendingCount} tells when they are.
     *
     * @return the progress from {@code 0} to {@code 1}, {@code 1} when no upload is pending
     */
    public float getProgress() {
        int pendingCount = this.pending.size();

        if (pendingCount == 0) {
            return 1;
        }

        int endedCount = this.settledCount;

        for (ResidentEntry entry : this.pending) {
            PendingUpload<?> upload = entry.upload;

            if (upload != null && upload.isCommitEnded()) {
                endedCount++;
            }
        }

        return (float) endedCount / (this.settledCount + pendingCount);
    }

    /**
     * @return the entries of the pool in tracking order, unmodifiable
     */
    public @NotNull Set<@NotNull ResidentEntry> getEntries() {
        return Collections.unmodifiableSet(this.entries);
    }


    /**
     * Tracks a sprite sheet that its source loads at the first upload.
     *
     * @param source  the source of the sheet
     * @param options the sampling and level limit of the textures
     * @return the entry of the source, the same entry for the same source instance
     * @throws IllegalArgumentException if the source is tracked with other options
     * @throws IllegalStateException    if the pool is closed
     */
    public @NotNull ResidentSheet trackSheet(@NotNull SheetSource source, @NotNull SheetTextureOptions options) {
        this.requireOpen();

        ResidentSheet known = this.sheetsBySource.get(source);

        if (known != null) {
            requireOptions(known, options);

            return known;
        }

        ResidentSheet entry = new ResidentSheet(this, source, options);

        this.sheetsBySource.put(source, entry);
        this.addEntry(entry);

        return entry;
    }

    /**
     * Tracks a sprite sheet that is already loaded ({@link SheetSource#of}); the entry gives its sheet and geometry at once.
     *
     * @param sheet   the sheet
     * @param options the sampling and level limit of the textures
     * @return the entry of the sheet, the same entry for the same sheet instance
     * @throws IllegalArgumentException if the sheet is tracked with other options
     * @throws IllegalStateException    if the pool is closed
     */
    public @NotNull ResidentSheet trackSheet(@NotNull SpriteSheet sheet, @NotNull SheetTextureOptions options) {
        this.requireOpen();

        ResidentSheet known = this.sheetsBySheet.get(sheet);

        if (known != null) {
            requireOptions(known, options);

            return known;
        }

        SheetSource source = SheetSource.of(sheet);
        ResidentSheet entry = new ResidentSheet(this, source, options);

        entry.publishSheet(sheet, this.residency.getUploads().getDevice()::createLayout);

        this.sheetsBySource.put(source, entry);
        this.sheetsBySheet.put(sheet, entry);
        this.addEntry(entry);

        return entry;
    }

    /**
     * Tracks a GPU resource that its source prepares at each upload.
     *
     * @param <T>    the type of the resource
     * @param source the source of the resource
     * @return the entry of the source, the same entry for an equal source
     * @throws IllegalStateException if the pool is closed
     */
    @SuppressWarnings("unchecked")
    public <T extends GpuResource> @NotNull ResidentResource<T> track(@NotNull GpuSource<T> source) {
        this.requireOpen();

        ResidentResource<?> known = this.resources.get(source);

        if (known != null) {
            return (ResidentResource<T>) known;
        }

        ResidentResource<T> entry = new ResidentResource<>(this, source);

        this.resources.put(source, entry);
        this.addEntry(entry);

        return entry;
    }

    private void addEntry(@NotNull ResidentEntry entry) {
        this.entries.add(entry);
        this.policy.onTracked(this.control, entry);
    }

    /**
     * Commits every pending upload of the pool on the render thread, waiting for their preparations, for example at the start of a scene
     * whose entries are resident from its open ({@link ResidencyPolicies#residentAtOpen}).
     *
     * @throws IOException           if an upload failed; the other uploads are still committed
     * @throws IllegalStateException if the pool is closed
     */
    public void awaitResident() throws IOException {
        this.requireOpen();

        IOException failure = null;

        for (ResidentEntry entry : List.copyOf(this.pending)) {
            this.settle(entry, MissAction.WAIT);

            IOException entryFailure = this.failures.get(entry);

            if (entryFailure == null) {
                continue;
            }

            if (failure == null) {
                String message = entryFailure.getMessage();

                failure = Exceptions.newIOException(entryFailure, "An entry of the pool {0} is not resident: {1}", this.name, message);
            } else {
                failure.addSuppressed(entryFailure);
            }
        }

        if (failure != null) {
            throw failure;
        }
    }

    /**
     * Finds the remembered failure of an entry's upload.
     *
     * @param entry the entry
     * @return the failure, or {@code null} if the pool remembers none for the entry
     */
    public @Nullable IOException findFailure(@NotNull ResidentEntry entry) {
        return this.failures.get(entry);
    }

    /**
     * Marks an entry used in the current frame: it moves to the most recently used end at its first use in the frame.
     *
     * @param entry the entry of this pool
     * @throws IllegalStateException if the entry or the pool is closed
     */
    void touch(@NotNull ResidentEntry entry) {
        this.requireOpen(entry);

        long frame = this.residency.getFrame();

        if (entry.lastUsedFrame == frame) {
            return;
        }

        entry.lastUsedFrame = frame;

        if (entry.listed) {
            this.unlink(entry);
            this.linkNewest(entry);
        }
    }

    /**
     * Requests an entry: submits a preparation of what it misses, or raises the priority of its pending upload.
     *
     * @param entry    the entry of this pool
     * @param priority the priority of the upload
     * @return {@code true} if the entry is requested or misses nothing, {@code false} if the pool remembers a failure of it
     * @throws IllegalStateException if the entry or the pool is closed
     */
    boolean request(@NotNull ResidentEntry entry, @NotNull UploadPriority priority) {
        this.requireOpen(entry);

        if (this.failures.containsKey(entry)) {
            return false;
        }

        PendingUpload<?> upload = entry.upload;

        if (upload != null) {
            upload.raise(priority);

            return true;
        }

        GpuPreparation<? extends GpuResource> preparation = entry.createPreparation();

        if (preparation != null) {
            entry.upload   = this.residency.getUploads().submit(preparation, priority);
            entry.roomMade = false;

            this.pending.add(entry);
        }

        return true;
    }

    /**
     * Finishes an entry's pending upload as far as a miss action allows: commits it at once when it waits, or when its preparation finished
     * and the frame's commit budget lasts, then takes in its result or remembers its failure.
     *
     * @param entry  the entry of this pool
     * @param action the miss action
     */
    void settle(@NotNull ResidentEntry entry, @NotNull MissAction action) {
        PendingUpload<?> upload = entry.upload;

        if (upload == null) {
            return;
        }

        UploadService uploads = this.residency.getUploads();
        Runnable beforeCommit = () -> this.makeRoom(entry, upload.getDeviceBytes());

        if (!upload.getState().isFinished()) {
            if (action == MissAction.WAIT) {
                uploads.commitNow(upload, beforeCommit);
            } else if (uploads.hasCommitBudget()) {
                uploads.commitIfPrepared(upload, beforeCommit);
            }
        }

        this.finish(entry);
    }

    /**
     * Runs the before-commit hook and lets the policy make room for an entry's incoming resource, keeping the entry itself out of the
     * evictions.
     *
     * @param entry         the entry
     * @param incomingBytes the bytes the incoming resource holds on the device
     */
    private void makeRoom(@NotNull ResidentEntry entry, long incomingBytes) {
        boolean wasListed = entry.listed;

        this.beforeCommit.run();

        if (wasListed) {
            this.unlink(entry);
        }

        try {
            this.policy.makeRoom(this.control, incomingBytes);
        } finally {
            if (wasListed) {
                this.linkByUse(entry);
            }
        }

        entry.roomMade = true;
    }

    /**
     * Takes in the result of an entry's finished upload, or remembers its failure.
     *
     * @param entry the entry
     */
    private void finish(@NotNull ResidentEntry entry) {
        PendingUpload<?> upload = entry.upload;

        if (upload == null) {
            return;
        }

        UploadState state = upload.getState();

        if (!state.isFinished()) {
            return;
        }

        entry.upload = null;

        this.pending.remove(entry);

        if (state == UploadState.COMMITTED) {
            GpuResource result = upload.findResult();

            if (result != null) {
                if (!entry.roomMade) {
                    this.makeRoom(entry, result.getDeviceBytes());
                }

                long before = entry.residentBytes;

                entry.adopt(result);

                this.residentBytes += entry.residentBytes - before;

                this.linkByUse(entry);
            }
        } else if (state == UploadState.FAILED) {
            IOException failure = upload.findFailure();

            this.failures.put(entry, failure != null ? failure : Exceptions.newIOException("The upload failed."));

            Iterator<ResidentEntry> oldestFailures = this.failures.keySet().iterator();

            while (this.failures.size() > MAXIMUM_FAILURES) {
                oldestFailures.next();
                oldestFailures.remove();
            }
        }

        this.settledCount = this.pending.isEmpty() ? 0 : this.settledCount + 1;
    }

    /**
     * Takes in the results of every finished pending upload.
     */
    void finishPending() {
        for (ResidentEntry entry : List.copyOf(this.pending)) {
            this.finish(entry);
        }
    }

    /**
     * Ends the frame: takes in the finished uploads and runs the policy's frame end.
     */
    void endFrame() {
        this.finishPending();
        this.policy.onFrameEnd(this.control);
    }

    /**
     * Accounts the textures an entry released.
     *
     * @param entry  the entry
     * @param before the resident bytes of the entry before the release
     */
    void onReleased(@NotNull ResidentEntry entry, long before) {
        this.residentBytes += entry.residentBytes - before;

        if (!entry.hasResources() && entry.listed) {
            this.unlink(entry);
        }
    }

    private void evict(@NotNull ResidentEntry entry) {
        long before = entry.residentBytes;

        entry.release();

        this.residentBytes -= before;

        if (entry.listed) {
            this.unlink(entry);
        }
    }

    /**
     * Stops tracking an entry: cancels its upload, closes a result not taken in, and releases its resources.
     *
     * @param entry the entry of this pool
     */
    void closeEntry(@NotNull ResidentEntry entry) {
        if (entry.closed) {
            return;
        }

        PendingUpload<?> upload = entry.upload;

        if (upload != null) {
            upload.cancel();

            GpuResource result = upload.findResult();

            if (result != null) {
                result.close();
            }

            entry.upload = null;

            this.pending.remove(entry);

            if (this.pending.isEmpty()) {
                this.settledCount = 0;
            }
        }

        this.evict(entry);

        entry.closed = true;

        this.entries.remove(entry);
        this.failures.remove(entry);

        if (entry instanceof ResidentSheet sheet) {
            this.sheetsBySource.remove(sheet.getSource());

            SpriteSheet known = sheet.findSheet();

            if (known != null && this.sheetsBySheet.get(known) == sheet) {
                this.sheetsBySheet.remove(known);
            }
        } else if (entry instanceof ResidentResource<?> resource) {
            this.resources.remove(resource.getSource());
        }
    }

    private void linkByUse(@NotNull ResidentEntry entry) {
        if (entry.listed || !entry.hasResources()) {
            return;
        }

        if (entry.lastUsedFrame == this.residency.getFrame()) {
            this.linkNewest(entry);
        } else {
            this.linkOldest(entry);
        }
    }

    private void linkNewest(@NotNull ResidentEntry entry) {
        ResidentEntry head = this.newest;

        entry.newer  = null;
        entry.older  = head;
        entry.listed = true;

        if (head != null) {
            head.newer = entry;
        } else {
            this.oldest = entry;
        }

        this.newest = entry;
    }

    private void linkOldest(@NotNull ResidentEntry entry) {
        ResidentEntry tail = this.oldest;

        entry.newer  = tail;
        entry.older  = null;
        entry.listed = true;

        if (tail != null) {
            tail.older = entry;
        } else {
            this.newest = entry;
        }

        this.oldest = entry;
    }

    private void unlink(@NotNull ResidentEntry entry) {
        ResidentEntry newer = entry.newer;
        ResidentEntry older = entry.older;

        if (newer != null) {
            newer.older = older;
        } else {
            this.newest = older;
        }

        if (older != null) {
            older.newer = newer;
        } else {
            this.oldest = newer;
        }

        entry.newer  = null;
        entry.older  = null;
        entry.listed = false;
    }

    private void requireOwn(@NotNull ResidentEntry entry) {
        if (entry.getPool() != this) {
            throw Exceptions.newIllegalArgumentException("The entry belongs to another pool.");
        }
    }

    private void requireOpen() {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The residency pool {0} is closed.", this.name);
        }
    }

    /**
     * Checks that an entry and the pool are open.
     *
     * @param entry the entry of this pool
     * @throws IllegalStateException if the entry or the pool is closed
     */
    void requireOpen(@NotNull ResidentEntry entry) {
        this.requireOpen();

        if (entry.closed) {
            throw Exceptions.newIllegalStateException("The entry is closed.");
        }
    }


    /**
     * Disposes resources: closes every entry, which cancels its upload and releases its resources, and leaves the residency. Closing again does
     * nothing.
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        for (ResidentEntry entry : List.copyOf(this.entries)) {
            entry.close();
        }

        this.closed = true;

        this.residency.removePool(this);
    }
}
