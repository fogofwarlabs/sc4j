package org.fogofwarlabs.sc4j.engine.client.input;

import org.jetbrains.annotations.NotNull;

/**
 * Takes an input event or hands it to the next handler of an input route.
 */
@FunctionalInterface
public interface InputHandler {
    /**
     * Handles an input event.
     *
     * @param event the event
     * @return {@code true} if the handler took the event and the route ends, {@code false} to hand it on
     */
    boolean handleInput(@NotNull InputEvent event);
}
