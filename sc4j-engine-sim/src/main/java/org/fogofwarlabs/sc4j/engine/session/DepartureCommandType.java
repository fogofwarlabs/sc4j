package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.fogofwarlabs.sc4j.engine.command.CommandOutput;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.lockstep.DepartureKind;
import org.fogofwarlabs.sc4j.engine.lockstep.DepartureReason;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Encodes a participant's departure from a network session ({@link DepartureCommand}): the session command a network session hands to the
 * recorder of its game when it hears a departure ({@link DepartureLog}, {@link Simulation#recordSessionCommand}), so that a replay format that
 * keeps session commands keeps when each member left. The command's player is the departed participant's, none for an observer.
 * <p>
 * The payload is the ordinal of the departure kind in one byte, then the code of the departure reason in four ({@link DepartureReason#getCode()}). The game does not run session commands:
 * {@link #execute} changes nothing.
 */
public final class DepartureCommandType implements CommandType<DepartureCommand> {
    /**
     * The id of the type among the session commands, apart from the ids of the game's commands.
     */
    public static final int ID = 0;
    /**
     * The departure command type.
     */
    public static final @NotNull DepartureCommandType INSTANCE = new DepartureCommandType();

    private static final @NotNull DepartureKind @NotNull [] KINDS = DepartureKind.values();

    private DepartureCommandType() {
    }

    /**
     * @return the id of the type among the session commands, {@value #ID}
     */
    @Override
    public int getId() {
        return ID;
    }


    /**
     * Reads a command from its encoded payload.
     *
     * @param input the payload of one command, positioned at its first byte
     * @return the command
     * @throws IOException if the payload is not a well-formed command of this type
     */
    @Override
    public @NotNull DepartureCommand read(@NotNull CommandInput input) throws IOException {
        int ordinal = input.readUnsignedByte();

        if (ordinal >= KINDS.length) {
            throw Exceptions.newIOException("Invalid departure kind: {0}", ordinal);
        }

        return new DepartureCommand(KINDS[ordinal], DepartureReason.of(input.readInt()));
    }

    /**
     * Writes the encoded payload of a command.
     *
     * @param command the command
     * @param output  the output the payload is appended to
     */
    @Override
    public void write(@NotNull DepartureCommand command, @NotNull CommandOutput output) {
        output.writeByte(command.getKind().ordinal())
              .writeInt(command.getReason().getCode());
    }

    /**
     * Applies a command of a player to the game.
     * <p>
     * A session command changes nothing in the game.
     *
     * @param game    the game
     * @param player  the issuing player
     * @param command the command
     */
    @Override
    public void execute(@NotNull Game game, @NotNull Player player, @NotNull DepartureCommand command) {
        // The game does not run session commands.
    }
}
