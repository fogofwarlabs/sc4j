package org.fogofwarlabs.sc4j.engine.game;

import org.jetbrains.annotations.NotNull;

/**
 * Initializes a created game before its first tick: the part of a game's start that the setup alone does not hold, such as draws from the
 * game's random generator that place the start of the map. A mod registers initializers with its definition
 * ({@link GameDefinition.Builder#addInitializer}); {@link Game#create} runs them in registration order once the game's systems and hooks are
 * attached, inside an active random range, and then the map populator for a game with a map. An initializer that builds the game's world, its
 * terrain and map objects, may attach the map it built ({@link Game#attachMap}); the initializers after it and the populator see that map.
 * <p>
 * Determinism contract: an initializer reads only the game, its setup and its definition and draws only from the game's random generator, so
 * every machine that creates the game from the same definition and setup gets the same game. A game restored from a state snapshot ran them
 * already; the restore replaces what they did.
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
