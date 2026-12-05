package org.fogofwarlabs.sc4j.engine.game.tick;

import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.jetbrains.annotations.NotNull;

/**
 * Selects one tick phase of a game system: a system whose work spans several points of the tick registers each of them as its own phase. The game
 * resolves every selector once, when it is created, after its systems exist.
 *
 * @param <S> the system type
 */
@FunctionalInterface
public interface TickPhaseSelector<S extends GameSystem> {
    /**
     * Selects the phase of a system.
     *
     * @param system the system of the game being created
     * @return the phase, which the game runs as it is in every tick
     */
    @NotNull TickPhase selectPhase(@NotNull S system);
}
