package org.fogofwarlabs.sc4j.engine.client.audio;

import org.jetbrains.annotations.NotNull;

/**
 * Gives a user-set volume as a gain from {@code 0} to {@code 1} that can change while the client runs. Listeners receive every change in the
 * order they were added.
 */
public interface VolumeSource {
    /**
     * Receives the changes of a volume's gain.
     */
    @FunctionalInterface
    interface Listener {
        /**
         * Called after the gain of a volume changed.
         *
         * @param volume the volume, which gives the new gain
         */
        void onGainChanged(@NotNull VolumeSource volume);
    }

    /**
     * @return the gain of the volume from {@code 0} (silent) to {@code 1} (full)
     */
    float getGain();


    /**
     * Adds a listener of the gain's changes, called after the listeners added before it.
     *
     * @param listener the listener
     */
    void addListener(@NotNull Listener listener);

    /**
     * Removes a listener of the gain's changes.
     *
     * @param listener the listener
     */
    void removeListener(@NotNull Listener listener);
}
