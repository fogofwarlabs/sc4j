package org.fogofwarlabs.sc4j.engine.command;

import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Receives the commands of players in submission order and keeps that order. A sink executes, queues, encodes or records them.
 * <p>
 * The submit method is generic, so a sink is a class, not a lambda.
 */
public interface CommandSink {
    /**
     * Submits one command of a player.
     *
     * @param <C>     the command class
     * @param player  the issuing player
     * @param type    the command type
     * @param command the command
     */
    <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command);
}
