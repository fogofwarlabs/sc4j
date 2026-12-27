package org.fogofwarlabs.sc4j.engine.client.render.residency;

/**
 * Says what an acquire of an entry that is not resident does ({@link ResidencyPool#setMissAction}, {@link ResidentSheet#acquire}). Either way
 * the entry is requested, and an upload whose preparation has finished is committed at once while the frame's commit budget lasts.
 */
public enum MissAction {
    /**
     * Waits for the upload and commits it on the render thread, so the acquire gives the resource.
     */
    WAIT,
    /**
     * Gives nothing until the upload is committed; the caller draws without it this frame.
     */
    DEFER
}
