package org.fogofwarlabs.sc4j.engine.game;

import org.jetbrains.annotations.NotNull;

/**
 * Creates games of setups in their start state, ready for their first tick, such as the games a replay's playback plays
 * ({@link org.fogofwarlabs.sc4j.engine.file.GamePlayback#createPlayer}).
 */
@FunctionalInterface
public interface GameFactory {
    /**
     * Creates a game of a setup in its start state, ready for its first tick. The caller closes the game ({@link Game#close()}).
     *
     * @param setup the setup
     * @return the created {@link Game} instance
     * @throws IllegalArgumentException if the factory has no map of the setup
     */
    @NotNull Game createGame(@NotNull GameSetup setup);
}
