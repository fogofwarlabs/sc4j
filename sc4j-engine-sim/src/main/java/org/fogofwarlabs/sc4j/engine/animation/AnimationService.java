package org.fogofwarlabs.sc4j.engine.animation;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;

/**
 * Represents an effect service that instructions look up by its interface ({@link AnimationContext#require}), such as sounds, movement or
 * weapons. A game registers an implementation of each service interface in its {@link AnimationServices}.
 * <p>
 * A service belongs to one game. It is called inside the simulation tick in program order; what it changes and the random values it draws
 * are part of the simulation.
 */
public interface AnimationService {
    /**
     * Resolves what the service uses from the game. Called once when the animation system is attached.
     *
     * @param game the game
     * @implSpec Does nothing.
     */
    default void attach(@NotNull Game game) {
    }
}
