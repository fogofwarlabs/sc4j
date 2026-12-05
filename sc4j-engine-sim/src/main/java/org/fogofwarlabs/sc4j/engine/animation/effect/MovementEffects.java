package org.fogofwarlabs.sc4j.engine.animation.effect;

import org.fogofwarlabs.sc4j.engine.animation.Animated;
import org.fogofwarlabs.sc4j.engine.animation.AnimationService;
import org.jetbrains.annotations.NotNull;

/**
 * Moves the entities an animation asks to move ({@code Move}). The engine default is {@link StandardMovementEffects}.
 */
public interface MovementEffects extends AnimationService {
    /**
     * Moves an animated entity forward, in the direction it faces.
     *
     * @param animated the animated entity
     * @param distance the distance in world units
     */
    void move(@NotNull Animated animated, int distance);
}
