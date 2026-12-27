package org.fogofwarlabs.sc4j.engine.client.render.residency;

import org.jetbrains.annotations.NotNull;

/**
 * Decides what a residency pool keeps resident: which entries it requests ahead and which it evicts to make room. A policy is plain logic over
 * its {@link ResidencyControl} and runs on the render thread; the engine's policies are {@link ResidencyPolicies}, and a game writes its own,
 * for example by distance. Whether an acquire waits for a missing entry is not the policy's choice ({@link MissAction}).
 */
public interface ResidencyPolicy {
    /**
     * Called when the pool starts tracking an entry.
     *
     * @param control the control of the pool
     * @param entry   the tracked entry
     */
    void onTracked(@NotNull ResidencyControl control, @NotNull ResidentEntry entry);

    /**
     * Makes room for a resource about to become resident, before its commit on the render thread or when a commit made elsewhere is taken in.
     *
     * @param control       the control of the pool
     * @param incomingBytes the bytes the resource holds on the device
     */
    void makeRoom(@NotNull ResidencyControl control, long incomingBytes);

    /**
     * Called at the end of each frame ({@link Residency#endFrame}).
     *
     * @param control the control of the pool
     */
    void onFrameEnd(@NotNull ResidencyControl control);
}
