package org.fogofwarlabs.sc4j.engine.simulation;

import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.LongSupplier;

/**
 * Receives a copy of every command a {@link Simulation} runs, once per tick, for example a replay recorder. The simulation calls
 * {@link #recordTick} at the command point of every tick it records, before the tick's first command, then {@link #submit} for each command of
 * the tick before it executes, in execution order. A driver whose ticks may run again with other commands (a rollback session) runs them
 * unrecorded and records each tick once its commands are final ({@link Simulation#recordTick}), with the hash of the tick's last run.
 * <p>
 * A recorder also hears the commands of the game's session that the game does not run, such as a chat line or a member's departure
 * ({@link #recordSessionCommand}, {@link Simulation#recordSessionCommand}), with the tick that ran next when the session took them; a driver that
 * records its ticks once they are final may hand one over before the ticks before it, so a recorder that writes them in tick order keeps them
 * by tick.
 * <p>
 * A recorder names the ticks whose state hash it reads ({@link #isHashTick}): a driver that records its ticks once they are final takes the state
 * hash of a tick that ran before its commands were final only where the recorder or the driver itself reads it.
 * <p>
 * Determinism contract: a recorder only reads; it changes neither the game nor the commands, so a game runs the same with or without it.
 */
public interface TickRecorder extends CommandSink {
    /**
     * Called once per recorded tick, before the tick's commands.
     *
     * @param tick     the tick
     * @param tickHash supplies the state hash of the tick on demand: the game's state hash between ticks, before the tick's commands
     *                 ({@link Simulation#computeTickHash()})
     */
    void recordTick(int tick, @NotNull LongSupplier tickHash);

    /**
     * Tests whether the recorder reads the state hash of a tick when the tick is recorded ({@link #recordTick}).
     *
     * @param tick the tick
     * @return {@code true} if the recorder may read the state hash of the tick, {@code false} if it never does
     * @implSpec Returns {@code true}: the recorder may read the state hash of every tick.
     */
    default boolean isHashTick(int tick) {
        return true;
    }

    /**
     * Called for each command of the game's session that the game does not run, such as a chat line or a member's departure, which a replay
     * keeps beside the ticks' commands. The default records nothing.
     *
     * @param <C>     the command class
     * @param tick    the tick that ran next when the session took the command
     * @param player  the player of the member the command comes from, or {@code null} for a member that plays none or the session itself
     * @param type    the command type, whose codec encodes the command
     * @param command the command
     */
    default <C> void recordSessionCommand(int tick, @Nullable Player player, @NotNull CommandType<C> type, @NotNull C command) {
    }
}
