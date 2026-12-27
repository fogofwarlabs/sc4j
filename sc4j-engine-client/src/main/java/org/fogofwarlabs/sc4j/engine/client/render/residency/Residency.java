package org.fogofwarlabs.sc4j.engine.client.render.residency;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.client.render.upload.UploadService;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Keeps GPU resources resident in pools ({@link ResidencyPool}), each under its own policy, and counts the frames their use is ordered by. The
 * resources are uploaded through an {@link UploadService}, which the residency does not own. A residency is used on the render thread: the
 * drawer calls {@link #beginFrame()} before it acquires anything in a frame and {@link #endFrame()} after it drew.
 */
public final class Residency implements AutoCloseable {
    private final @NotNull UploadService uploads;
    private final @NotNull List<@NotNull ResidencyPool> pools;

    private long frame;
    private boolean closed;

    /**
     * Creates a {@link Residency} instance without pools.
     *
     * @param uploads the upload service the pools upload through, not owned by the residency
     */
    public Residency(@NotNull UploadService uploads) {
        this.uploads = uploads;
        this.pools   = new ArrayList<>();

        this.frame  = 0;
        this.closed = false;
    }

    /**
     * @return the upload service the pools upload through
     */
    public @NotNull UploadService getUploads() {
        return this.uploads;
    }

    /**
     * @return the frame counter, raised by {@link #beginFrame()}
     */
    public long getFrame() {
        return this.frame;
    }

    /**
     * @return the open pools in creation order, unmodifiable
     */
    public @NotNull List<@NotNull ResidencyPool> getPools() {
        return Collections.unmodifiableList(this.pools);
    }

    /**
     * @return the bytes the resident entries of every pool hold on the device
     */
    public long getResidentBytes() {
        long bytes = 0;

        for (ResidencyPool pool : this.pools) {
            bytes += pool.getResidentBytes();
        }

        return bytes;
    }

    /**
     * Returns the progress of the pending uploads of every pool, for a loading screen.
     *
     * @return the progress from {@code 0} to {@code 1}, {@code 1} when no upload is pending
     */
    public float getProgress() {
        float lowest = 1;

        for (ResidencyPool pool : this.pools) {
            lowest = Math.min(lowest, pool.getProgress());
        }

        return lowest;
    }


    /**
     * Creates a {@link ResidencyPool} instance that keeps its entries resident under a policy.
     *
     * @param name   the name of the pool, for diagnostics
     * @param policy the policy, such as {@link ResidencyPolicies#residentAtOpen()} or {@link ResidencyPolicies#budgeted}
     * @return the created {@link ResidencyPool} instance, owned by the caller and closed by the residency at the latest
     * @throws IllegalStateException if the residency is closed
     */
    public @NotNull ResidencyPool createPool(@NotNull String name, @NotNull ResidencyPolicy policy) {
        this.requireOpen();

        ResidencyPool pool = new ResidencyPool(this, name, policy);

        this.pools.add(pool);

        return pool;
    }

    /**
     * Begins a frame: raises the frame counter and takes in the uploads that finished since the last frame.
     *
     * @throws IllegalStateException if the residency is closed
     */
    public void beginFrame() {
        this.requireOpen();

        this.frame++;

        for (ResidencyPool pool : List.copyOf(this.pools)) {
            pool.finishPending();
        }
    }

    /**
     * Ends a frame: takes in the uploads that finished and lets every pool's policy evict or request ({@link ResidencyPolicy#onFrameEnd}).
     *
     * @throws IllegalStateException if the residency is closed
     */
    public void endFrame() {
        this.requireOpen();

        for (ResidencyPool pool : List.copyOf(this.pools)) {
            pool.endFrame();
        }
    }

    /**
     * Forgets a closed pool.
     *
     * @param pool the pool
     */
    void removePool(@NotNull ResidencyPool pool) {
        this.pools.remove(pool);
    }

    private void requireOpen() {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The residency is closed.");
        }
    }


    /**
     * Disposes resources: closes every pool, which releases its resources. The upload service stays open. Closing again does nothing.
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        for (ResidencyPool pool : List.copyOf(this.pools)) {
            IgnoreException.execute(
                    pool::close
            );
        }

        this.closed = true;
    }
}
