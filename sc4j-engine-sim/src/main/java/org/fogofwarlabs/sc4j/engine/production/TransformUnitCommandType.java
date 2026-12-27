package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.fogofwarlabs.sc4j.engine.command.CommandOutput;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.EntityRef;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Transforms a player's unit into a unit type in place. A game with a transformation system ({@link TransformationSystem}) registers it in its
 * {@link CommandRegistry} under the id of its command stream, such as a mod command of the standard commands.
 * {@snippet :
 * TransformUnitCommandType transform = new TransformUnitCommandType(StandardCommands.FIRST_MOD_ID);
 * sink.submit(player, transform, transform.create(game, unit, type));
 *}
 * <p>
 * The payload is {@value #PAYLOAD_LENGTH} little-endian bytes: a reference to the unit (eight bytes, {@link EntityRef#encode()}) and the target
 * type index (two bytes). Executing a command does nothing for a unit whose pool slot is freed or reused or for a unit type index outside the
 * content. Otherwise it starts the transformation through {@link PlayerActions#transform}, which refuses a unit the issuing player does not own,
 * a game without transformation system and what the transformation system refuses.
 * <p>
 * Determinism contract: executing a command changes only the unit's transformation and type and the owner's resources, through the game's
 * player actions.
 */
public final class TransformUnitCommandType implements CommandType<TransformUnitCommand> {
    /**
     * The length of the encoded payload in bytes.
     */
    public static final int PAYLOAD_LENGTH = 10;

    private final int id;

    /**
     * Creates a {@link TransformUnitCommandType} instance.
     *
     * @param id the id of the type in the mod's command stream, {@code 0} or more
     * @throws IllegalArgumentException if the id is negative
     */
    public TransformUnitCommandType(int id) {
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
     * Creates a {@link TransformUnitCommand} instance that transforms a unit into a unit type.
     *
     * @param game the game the unit belongs to
     * @param unit the unit
     * @param type the target type
     * @return the created {@link TransformUnitCommand} instance
     */
    public @NotNull TransformUnitCommand create(@NotNull Game game, @NotNull Unit unit, @NotNull UnitType type) {
        return new TransformUnitCommand(game.getPool(Unit.KIND).createRef(unit), game.getContent().getTable(UnitType.KIND).indexOf(type));
    }

    /**
     * Reads a command from its encoded payload.
     *
     * @param input the payload of one command, positioned at its first byte
     * @return the command
     * @throws IOException if the payload is not a well-formed command of this type
     */
    @Override
    public @NotNull TransformUnitCommand read(@NotNull CommandInput input) throws IOException {
        EntityRef<Unit> unit = EntityRef.decode(input.readLong());
        int unitTypeIndex = input.readUnsignedShort();

        if (unit == null) {
            throw Exceptions.newIOException("The command names no unit.");
        }

        return new TransformUnitCommand(unit, unitTypeIndex);
    }

    /**
     * Writes the encoded payload of a command.
     *
     * @param command the command
     * @param output  the output the payload is appended to
     */
    @Override
    public void write(@NotNull TransformUnitCommand command, @NotNull CommandOutput output) {
        output.writeLong(command.getUnit().encode())
              .writeShort(command.getUnitTypeIndex());
    }

    /**
     * Applies a command of a player to the game.
     *
     * @param game    the game
     * @param player  the issuing player
     * @param command the command
     */
    @Override
    public void execute(@NotNull Game game, @NotNull Player player, @NotNull TransformUnitCommand command) {
        EntityPool<Unit> units = game.getPool(Unit.KIND);
        TypeRegistry<UnitType> unitTypes = game.getContent().getDefinition().getTypes(UnitType.KIND);
        Unit unit = units.resolve(command.getUnit());

        if (unit == null || command.getUnitTypeIndex() >= unitTypes.getCount()) {
            return;
        }

        game.getPlayerActions().transform(ActionRequest.ofCommand(player, this), unit, unitTypes.get(command.getUnitTypeIndex()));
    }
}
