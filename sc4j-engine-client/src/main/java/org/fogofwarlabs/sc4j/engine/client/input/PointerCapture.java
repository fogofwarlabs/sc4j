package org.fogofwarlabs.sc4j.engine.client.input;

import org.fogofwarlabs.sc4j.engine.client.host.PointerClip;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the one running {@link PointerDrag} of a client. Pointer moves and button releases go to it before any other input target, so the drag
 * gets its release wherever the pointer is; {@link #cancel} drops it. A drag may keep the pointer in a rectangle ({@link #findClip}).
 */
public final class PointerCapture {
    private @Nullable PointerDrag drag;

    /**
     * Creates a {@link PointerCapture} instance without a drag.
     */
    public PointerCapture() {
        this.drag = null;
    }

    /**
     * @return {@code true} if a drag runs, {@code false} otherwise
     */
    public boolean isCaptured() {
        return this.drag != null;
    }

    /**
     * @return the running drag, or {@code null} for none
     */
    public @Nullable PointerDrag findDrag() {
        return this.drag;
    }

    /**
     * Returns the rectangle the pointer stays in while the running drag holds the capture ({@link PointerDrag#findClip}).
     *
     * @return the rectangle in the coordinates of the drag's moves, or {@code null} without a drag or for a drag that leaves the pointer free
     */
    public @Nullable PointerClip findClip() {
        PointerDrag current = this.drag;

        return current != null ? current.findClip() : null;
    }


    /**
     * Starts a drag; a running one is cancelled first.
     *
     * @param drag the drag
     */
    public void begin(@NotNull PointerDrag drag) {
        this.cancel();
        this.drag = drag;
    }

    /**
     * Routes an input event to the running drag: a pointer move is followed but not taken, a button release is taken and ends the drag if the
     * drag says so, and other events are not taken.
     *
     * @param event the event
     * @return {@code true} if the drag took the event, {@code false} otherwise or without a drag
     */
    public boolean handleInput(@NotNull InputEvent event) {
        PointerDrag current = this.drag;

        if (current == null) {
            return false;
        }

        switch (event.getType()) {
            case POINTER_MOVED -> {
                current.move(event.getX(), event.getY());

                return false;
            }
            case BUTTON_RELEASED -> {
                if (current.release(event) && this.drag == current) {
                    this.drag = null;
                }

                return true;
            }
            default -> {
                return false;
            }
        }
    }

    /**
     * Cancels the running drag without its release action. Does nothing without a drag.
     */
    public void cancel() {
        PointerDrag current = this.drag;

        if (current == null) {
            return;
        }

        this.drag = null;
        current.cancel();
    }
}
