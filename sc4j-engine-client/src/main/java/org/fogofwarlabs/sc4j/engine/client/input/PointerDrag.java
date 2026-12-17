package org.fogofwarlabs.sc4j.engine.client.input;

import org.jetbrains.annotations.NotNull;

/**
 * Runs a drag that owns the pointer from its press to its release while a {@link PointerCapture} holds it.
 */
public interface PointerDrag {
    /**
     * Follows a pointer move while the drag runs.
     *
     * @param x the pointer column
     * @param y the pointer row
     */
    void move(float x, float y);

    /**
     * Takes a button release while the drag runs and runs the drag's release action if the release ends the drag.
     *
     * @param event the button release
     * @return {@code true} if the release ended the drag, {@code false} if the drag goes on
     */
    boolean release(@NotNull InputEvent event);

    /**
     * Drops the drag without its release action.
     */
    void cancel();
}
