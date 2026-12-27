package org.fogofwarlabs.sc4j.engine.app;

/**
 * Receives each frame of a {@link SceneClient} ({@link SceneClient#addFrameListener}), after the requested scene switch and the music update and
 * before the scenes update, for work that runs across the scenes.
 */
@FunctionalInterface
public interface FrameListener {
    /**
     * Called once per frame of the client.
     *
     * @param time the client time in milliseconds
     */
    void onFrame(long time);
}
