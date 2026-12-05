package org.fogofwarlabs.sc4j.engine.client.input;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the one running {@link PointerDrag} of a client: pointer moves and button releases go to it before any other input target, so the
 * drag gets its release wherever the pointer is, and {@link #cancel} drops it, for example when the client switches to another scene or a
 * modal dialog opens over the dragged one. A scene that covers the dragged one keeps it
 * ({@link org.fogofwarlabs.sc4j.engine.client.scene.SceneSwitcher#cover}).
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
    public @Nullable PointerDrag getDrag() {
        return this.drag;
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
     * Routes an input event to the running drag: a pointer move is followed and not taken, so that the other targets still see it; a button
     * release is taken and ends the drag when the drag says so; other events are not taken.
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
     * Cancels the running drag without its release action; nothing happens without a drag.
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
