package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.jetbrains.annotations.NotNull;

/**
 * Creates the games of a setup and names their command types: what every part of the engine that runs a game without the mod's own code needs,
 * such as a task or a network game. Every machine creates the same game from the same setup.
 */
public interface GameSource extends GameFactory {
    /**
     * @return the command types of the games by id
     */
    @NotNull CommandRegistry<? extends CommandType<?>> getCommands();
}
