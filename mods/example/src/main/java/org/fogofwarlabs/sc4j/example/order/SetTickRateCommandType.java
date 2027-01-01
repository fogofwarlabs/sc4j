package org.fogofwarlabs.sc4j.example.order;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.fogofwarlabs.sc4j.engine.command.CommandOutput;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.game.tick.GameClock;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Sets the duration of the game's ticks for every player ({@link GameClock#setTickRate}): the example's tick rate command. The command's payload
 * is the new {@link TickRate}; the ticks after the one that runs the command take that long, on every machine of a network game from the same
 * tick.
 * <p>
 * The payload is the tick duration in milliseconds, {@value #PAYLOAD_LENGTH} little-endian bytes, from {@value #MINIMUM_MILLIS}
 * up to {@value #MAXIMUM_MILLIS}. Any player may issue it.
 * <p>
 * Determinism contract: executing a command changes only the tick rate of the game clock.
 */
public final class SetTickRateCommandType implements CommandType<TickRate> {
    /**
     * The length of the encoded payload in bytes.
     */
    public static final int PAYLOAD_LENGTH = 2;
    /**
     * The shortest tick duration a command sets, in milliseconds.
     */
    public static final int MINIMUM_MILLIS = 1;
    /**
     * The longest tick duration a command sets, in milliseconds.
     */
    public static final int MAXIMUM_MILLIS = 1000;

    private final int id;

    /**
     * Creates a {@link SetTickRateCommandType} instance.
     *
     * @param id the id of the type in the mod's command stream, {@code 0} or more
     * @throws IllegalArgumentException if the id is negative
     */
    public SetTickRateCommandType(int id) {
        if (id < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid command id: {0}", id);
        }

        this.id = id;
    }

    /**
     * @return the id of the type in the mod's command stream, {@code 0} or more
     */
    @Override
    public int getId() {
        return this.id;
    }


    /**
     * Creates a {@link TickRate} instance that a command sets.
     *
     * @param millis the tick duration in milliseconds, from {@value #MINIMUM_MILLIS} up to {@value #MAXIMUM_MILLIS}
     * @return the created {@link TickRate} instance
     * @throws IllegalArgumentException if the duration is outside {@value #MINIMUM_MILLIS} to {@value #MAXIMUM_MILLIS}
     */
    public @NotNull TickRate create(int millis) {
        if (millis < MINIMUM_MILLIS || millis > MAXIMUM_MILLIS) {
            throw Exceptions.newIllegalArgumentException("Invalid tick duration: {0} ms", millis);
        }

        return TickRate.ofMillis(millis);
    }

    /**
     * Reads a command from its encoded payload.
     *
     * @param input the payload of one command, positioned at its first byte
     * @return the command
     * @throws IOException if the payload is not a well-formed command of this type
     */
    @Override
    public @NotNull TickRate read(@NotNull CommandInput input) throws IOException {
        int millis = input.readUnsignedShort();

        if (millis < MINIMUM_MILLIS || millis > MAXIMUM_MILLIS) {
            throw Exceptions.newIOException("Invalid tick duration: {0} ms", millis);
        }

        return TickRate.ofMillis(millis);
    }

    /**
     * Writes the encoded payload of a command.
     *
     * @param command the command
     * @param output  the output the payload is appended to
     * @throws IllegalArgumentException if the tick duration is no whole number of milliseconds or over {@value #MAXIMUM_MILLIS} milliseconds
     */
    @Override
    public void write(@NotNull TickRate command, @NotNull CommandOutput output) {
        int millis = command.getMillis();

        if (!command.equals(TickRate.ofMillis(millis)) || millis > MAXIMUM_MILLIS) {
            throw Exceptions.newIllegalArgumentException("Invalid tick duration: {0} ms", millis);
        }

        output.writeShort(millis);
    }

    /**
     * Applies a command of a player to the game.
     *
     * @param game    the game
     * @param player  the issuing player
     * @param command the command
     */
    @Override
    public void execute(@NotNull Game game, @NotNull Player player, @NotNull TickRate command) {
        game.getClock().setTickRate(command);
    }
}
