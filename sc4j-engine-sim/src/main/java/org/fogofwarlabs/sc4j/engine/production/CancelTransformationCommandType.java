package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.fogofwarlabs.sc4j.engine.command.CommandOutput;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.entity.EntityRef;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Cancels the transformation of a player's unit. A game with a transformation system ({@link TransformationSystem}) registers it in its
 * {@link CommandRegistry} under the id of its command stream, such as a mod command of the standard commands.
 * {@snippet :
 * CancelTransformationCommandType cancelTransformation = new CancelTransformationCommandType(StandardCommands.FIRST_MOD_ID + 1);
 * sink.submit(player, cancelTransformation, cancelTransformation.create(game, unit));
 *}
 * <p>
 * The payload is {@value #PAYLOAD_LENGTH} little-endian bytes: a reference to the unit (eight bytes, {@link EntityRef#encode()}). Executing a
 * command resolves the reference against the game's unit pool and does nothing for a unit whose pool slot is freed or reused. Otherwise it
 * cancels the transformation through {@link PlayerActions#cancelTransformation}, which refuses a unit the issuing player does not own and a game
 * without transformation system.
 * <p>
 * Determinism contract: executing a command changes only the unit's transformation and type and the owner's resources, through the game's
 * player actions.
 */
public final class CancelTransformationCommandType implements CommandType<CancelTransformationCommand> {
    /**
     * The length of the encoded payload in bytes.
     */
    public static final int PAYLOAD_LENGTH = 8;

    private final int id;

    /**
     * Creates a {@link CancelTransformationCommandType} instance.
     *
     * @param id the id of the type in the mod's command stream, {@code 0} or more
     * @throws IllegalArgumentException if the id is negative
     */
    public CancelTransformationCommandType(int id) {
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
     * Creates a {@link CancelTransformationCommand} instance that cancels the transformation of a unit.
     *
     * @param game the game the unit belongs to
     * @param unit the unit
     * @return the created {@link CancelTransformationCommand} instance
     */
    public @NotNull CancelTransformationCommand create(@NotNull Game game, @NotNull Unit unit) {
        return new CancelTransformationCommand(game.getPool(Unit.KIND).createRef(unit));
    }

    /**
     * Reads a command from its encoded payload.
     *
     * @param input the payload of one command, positioned at its first byte
     * @return the command
     * @throws IOException if the payload is not a well-formed command of this type
     */
    @Override
    public @NotNull CancelTransformationCommand read(@NotNull CommandInput input) throws IOException {
        EntityRef<Unit> unit = EntityRef.decode(input.readLong());

        if (unit == null) {
            throw Exceptions.newIOException("The command names no unit.");
        }

        return new CancelTransformationCommand(unit);
    }

    /**
     * Writes the encoded payload of a command.
     *
     * @param command the command
     * @param output  the output the payload is appended to
     */
    @Override
    public void write(@NotNull CancelTransformationCommand command, @NotNull CommandOutput output) {
        output.writeLong(command.getUnit().encode());
    }

    /**
     * Applies a command of a player to the game.
     *
     * @param game    the game
     * @param player  the issuing player
     * @param command the command
     */
    @Override
    public void execute(@NotNull Game game, @NotNull Player player, @NotNull CancelTransformationCommand command) {
        Unit unit = game.getPool(Unit.KIND).resolve(command.getUnit());

        if (unit != null) {
            game.getPlayerActions().cancelTransformation(ActionRequest.ofCommand(player, this), unit);
        }
    }
}
