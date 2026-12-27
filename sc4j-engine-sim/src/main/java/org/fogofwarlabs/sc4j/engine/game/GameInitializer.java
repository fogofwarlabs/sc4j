package org.fogofwarlabs.sc4j.engine.game;

import org.jetbrains.annotations.NotNull;

/**
 * Initializes a created game before its first tick, for the part of a game's start that the setup does not hold, such as random placements.
 * {@link Game#create} runs the initializers ({@link GameDefinition.Builder#addInitializer}) in registration order after the systems are attached,
 * inside an active random range, then the map populator for a game with a map. An initializer that builds the game's world may attach
 * its map ({@link Game#attachMap}). An initializer may add event listeners ({@link Game#getEvents()}), after those of the systems and of the
 * event listener factories ({@link GameDefinition.Builder#addEventListeners}).
 * <p>
 * Determinism contract: an initializer reads only the game, its setup and its definition and draws only from the game's random generator. A game
 * restored from a state snapshot does not run them again.
 */
@FunctionalInterface
public interface GameInitializer {
    /**
     * Initializes a created game before its first tick.
     *
     * @param game the game
     */
    void initialize(@NotNull Game game);
}
