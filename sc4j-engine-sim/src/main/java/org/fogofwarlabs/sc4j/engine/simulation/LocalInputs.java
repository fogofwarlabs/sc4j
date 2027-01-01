package org.fogofwarlabs.sc4j.engine.simulation;

import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Queues the commands submitted on this machine: commands submitted between ticks ({@link CommandSink}) are handed to the next tick in submission
 * order ({@link TickInputs}). A saved state of the game includes the queued commands ({@link StatePart}).
 */
public final class LocalInputs implements CommandSink, TickInputs, StatePart {
    /**
     * Holds one queued command with its type.
     *
     * @param <C> the command class
     */
    private static final class QueuedCommand<C> {
        private final @NotNull Player player;
        private final @NotNull CommandType<C> type;
        private final @NotNull C command;

        private QueuedCommand(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
            this.player  = player;
            this.type    = type;
            this.command = command;
        }

        private void submitTo(@NotNull CommandSink sink) {
            sink.submit(this.player, this.type, this.command);
        }
    }

    private final @NotNull List<@NotNull QueuedCommand<?>> commands;

    /**
     * Creates a {@link LocalInputs} instance without commands.
     */
    public LocalInputs() {
        this.commands = new ArrayList<>();
    }

    /**
     * @return the number of commands waiting for the next tick
     */
    public int getQueuedCount() {
        return this.commands.size();
    }


    /**
     * Submits one command of a player.
     * <p>
     * Queues the command for the next tick.
     *
     * @param <C>     the command class
     * @param player  the issuing player
     * @param type    the command type
     * @param command the command
     */
    @Override
    public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
        this.commands.add(new QueuedCommand<>(player, type, command));
    }

    /**
     * Hands over the commands of a tick at its command point, in their order.
     * <p>
     * Hands over every queued command in submission order and empties the queue.
     *
     * @param game the game in its state before the tick's commands
     * @param tick the tick
     * @param sink the sink of the commands, which executes them
     */
    @Override
    public void submitInputs(@NotNull Game game, int tick, @NotNull CommandSink sink) {
        for (int index = 0; index < this.commands.size(); index++) {
            this.commands.get(index).submitTo(sink);
        }

        this.commands.clear();
    }

    /**
     * Saves the current values, between two ticks.
     * <p>
     * Saves the queued commands.
     *
     * @return the saved values
     */
    @Override
    public StatePart.@NotNull SavedValues saveValues() {
        List<QueuedCommand<?>> saved = List.copyOf(this.commands);

        return () -> {
            this.commands.clear();
            this.commands.addAll(saved);
        };
    }
}
