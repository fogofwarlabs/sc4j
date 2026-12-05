package org.fogofwarlabs.sc4j.engine.animation;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;

/**
 * Represents a service that the instructions of a game call by its type ({@link AnimationContext#require}), such as the sounds, the movement
 * or the weapons an animation asks for. The engine declares its effect services in {@code animation.effect}; a game declares its own service
 * interfaces the same way and registers an implementation of each in its {@link AnimationServices}, so its instructions reach its own game
 * state without a wider engine interface.
 * <p>
 * A service belongs to one game. Determinism contract: a service is called inside the simulation tick, in program order; whatever it changes
 * and whatever random values it draws is part of the simulation, so it follows the contracts of the systems it calls.
 */
public interface AnimationService {
    /**
     * Resolves what the service uses from the game. The animation system calls it once, when it is attached.
     *
     * @param game the game
     * @implSpec Does nothing.
     */
    default void attach(@NotNull Game game) {
    }
}
