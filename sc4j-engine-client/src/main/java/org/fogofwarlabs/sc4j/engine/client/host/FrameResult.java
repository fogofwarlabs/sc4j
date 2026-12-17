package org.fogofwarlabs.sc4j.engine.client.host;

/**
 * Names the outcome of one frame of a {@link HostApplication}.
 */
public enum FrameResult {
    /**
     * The frame was presented; the host paces it and runs the next frame.
     */
    PRESENTED,
    /**
     * Nothing was presented; the host runs the next frame at once.
     */
    SKIPPED,
    /**
     * The frame was presented and is the last; the host paces it and ends the loop.
     */
    LAST;

    /**
     * @return {@code true} if the frame was presented and is paced, {@code false} otherwise
     */
    public boolean isPresented() {
        return this != SKIPPED;
    }
}
