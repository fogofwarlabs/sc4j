package org.fogofwarlabs.sc4j.engine.simulation;

import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.LongSupplier;

/**
 * Receives a copy of every command a {@link Simulation} runs, once per tick. The simulation calls {@link #recordTick} at the command point of
 * every recorded tick, then {@link #submit} for each command of the tick before it executes, in execution order. A driver whose ticks may run
 * again records each tick once its commands are final ({@link Simulation#recordTick}).
 * <p>
 * A recorder also receives the session commands that the game does not run, such as a chat line ({@link #recordSessionCommand}). These may
 * arrive before the ticks they belong to.
 * <p>
 * A recorder that is a {@link StatePart} goes back to a saved state with its game. A game with another recorder saves no state
 * ({@link Simulation#saveState()}).
 * <p>
 * Determinism contract: a recorder changes neither the game nor the commands.
 */
public interface TickRecorder extends CommandSink {
    /**
     * Called once per recorded tick, before the tick's commands.
     *
     * @param tick     the tick
     * @param tickHash supplies the shared state hash before the tick's commands ({@link Simulation#computeSharedTickHash()})
     */
    void recordTick(int tick, @NotNull LongSupplier tickHash);

    /**
     * Tests whether the recorder reads the state hash of a tick when the tick is recorded ({@link #recordTick}).
     *
     * @param tick the tick
     * @return {@code true} if the recorder may read the state hash of the tick, {@code false} otherwise
     * @implSpec Returns {@code true}.
     */
    default boolean isHashTick(int tick) {
        return true;
    }

    /**
     * Called for each command of the game's session that the game does not run, such as a chat line or an observer's departure.
     *
     * @param <C>     the command class
     * @param tick    the tick that ran next when the session took the command
     * @param player  the player of the participant the command comes from, or {@code null} for an observer or the session itself
     * @param type    the command type, whose codec encodes the command
     * @param command the command
     * @implSpec Does nothing.
     */
    default <C> void recordSessionCommand(int tick, @Nullable Player player, @NotNull CommandType<C> type, @NotNull C command) {
    }
}
