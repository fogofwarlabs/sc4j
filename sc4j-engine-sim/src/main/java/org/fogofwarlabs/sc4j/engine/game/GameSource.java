package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.jetbrains.annotations.NotNull;

/**
 * Creates the games of a setup and names their command types: what every part of the engine that runs a game without the mod's own code needs,
 * such as a headless task or a network game. Every machine creates the same game from the same setup.
 */
public interface GameSource {
    /**
     * Creates a game of a setup in its start state, ready for its first tick.
     *
     * @param setup the setup, whose map is one of the source's
     * @return the created {@link Game} instance
     * @throws IllegalArgumentException if the source has no map of the setup
     */
    @NotNull Game createGame(@NotNull GameSetup setup);

    /**
     * @return the command types of the games by id
     */
    @NotNull CommandRegistry<? extends CommandType<?>> getCommands();
}
