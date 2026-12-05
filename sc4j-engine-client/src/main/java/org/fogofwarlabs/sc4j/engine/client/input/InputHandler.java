package org.fogofwarlabs.sc4j.engine.client.input;

import org.jetbrains.annotations.NotNull;

/**
 * Takes an input event or leaves it to the next part of a screen: one step of an input route, for example the game screen's
 * ({@link org.fogofwarlabs.sc4j.engine.client.game.ScreenInput}).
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
