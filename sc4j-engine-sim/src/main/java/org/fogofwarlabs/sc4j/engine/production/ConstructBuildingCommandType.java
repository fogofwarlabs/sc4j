package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.fogofwarlabs.sc4j.engine.command.CommandOutput;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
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
 * Orders a player's worker to construct a building at a site. A mod registers it in its
 * {@link CommandRegistry} under the id of its command stream.
 * {@snippet :
 * ConstructBuildingCommandType construct = new ConstructBuildingCommandType(2);
 * sink.submit(player, construct, construct.create(game, worker, type, siteX, siteY, false));
 *}
 * <p>
 * The payload is {@value #PAYLOAD_LENGTH} little-endian bytes: a reference to the worker (eight bytes, {@link EntityRef#encode()}), the building type
 * index (two bytes), the site's center (four bytes each) and the flags (one byte, {@value #QUEUED_FLAG} for a queued order). Executing a command
 * does nothing for a worker whose pool slot is freed or reused or for a type index outside the content. Otherwise it orders the construction
 * through {@link PlayerActions#build(ActionRequest, Unit, UnitType, int, int, OrderType, boolean)}, which refuses a unit the issuing player does
 * not own and what {@link ConstructionSystem#checkConstruction(Unit, UnitType, int, int)} does not allow. The cost is paid when the building is
 * placed.
 * <p>
 * Determinism contract: executing a command changes only the worker's orders and construction state, through the game's player actions.
 */
public final class ConstructBuildingCommandType implements CommandType<ConstructBuildingCommand> {
    /**
     * The length of the encoded payload in bytes.
     */
    public static final int PAYLOAD_LENGTH = 19;
    /**
     * The flag of a queued order.
     */
    public static final int QUEUED_FLAG = 1;

    private final int id;

    /**
     * Creates a {@link ConstructBuildingCommandType} instance.
     *
     * @param id the id of the type in the mod's command stream, {@code 0} or more
     * @throws IllegalArgumentException if the id is negative
     */
    public ConstructBuildingCommandType(int id) {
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
     * Creates a {@link ConstructBuildingCommand} instance that orders a worker to construct a building.
     *
     * @param game   the game the worker belongs to
     * @param worker the worker
     * @param type   the building type
     * @param siteX  the x coordinate of the site's center in world units
     * @param siteY  the y coordinate of the site's center in world units
     * @param queued whether the order is appended after the worker's orders instead of replacing them
     * @return the created {@link ConstructBuildingCommand} instance
     */
    public @NotNull ConstructBuildingCommand create(@NotNull Game game, @NotNull Unit worker, @NotNull UnitType type, int siteX, int siteY,
                                                    boolean queued) {
        return new ConstructBuildingCommand(game.getPool(Unit.KIND).createRef(worker),
                                            game.getContent().getTable(UnitType.KIND).indexOf(type),
                                            siteX, siteY, queued);
    }

    /**
     * Reads a command from its encoded payload.
     *
     * @param input the payload of one command, positioned at its first byte
     * @return the command
     * @throws IOException if the payload is not a well-formed command of this type
     */
    @Override
    public @NotNull ConstructBuildingCommand read(@NotNull CommandInput input) throws IOException {
        EntityRef<Unit> worker = EntityRef.decode(input.readLong());
        int buildingTypeIndex = input.readUnsignedShort();
        int siteX = input.readInt();
        int siteY = input.readInt();
        int flags = input.readUnsignedByte();

        if (worker == null) {
            throw Exceptions.newIOException("The command names no worker.");
        }

        if ((flags & ~QUEUED_FLAG) != 0) {
            throw Exceptions.newIOException("Invalid flags of a construction command: {0}", flags);
        }

        return new ConstructBuildingCommand(worker, buildingTypeIndex, siteX, siteY, (flags & QUEUED_FLAG) != 0);
    }

    /**
     * Writes the encoded payload of a command.
     *
     * @param command the command
     * @param output  the output the payload is appended to
     */
    @Override
    public void write(@NotNull ConstructBuildingCommand command, @NotNull CommandOutput output) {
        output.writeLong(command.getWorker().encode())
              .writeShort(command.getBuildingTypeIndex())
              .writeInt(command.getSiteX())
              .writeInt(command.getSiteY())
              .writeByte(command.isQueued() ? QUEUED_FLAG : 0);
    }

    /**
     * Applies a command of a player to the game.
     *
     * @param game    the game
     * @param player  the issuing player
     * @param command the command
     */
    @Override
    public void execute(@NotNull Game game, @NotNull Player player, @NotNull ConstructBuildingCommand command) {
        EntityPool<Unit> units = game.getPool(Unit.KIND);
        TypeRegistry<UnitType> unitTypes = game.getContent().getDefinition().getTypes(UnitType.KIND);
        Unit worker = units.resolve(command.getWorker());

        if (worker == null || command.getBuildingTypeIndex() >= unitTypes.getCount()) {
            return;
        }

        UnitType type = unitTypes.get(command.getBuildingTypeIndex());

        game.getPlayerActions().build(ActionRequest.ofCommand(player, this), worker, type, command.getSiteX(), command.getSiteY(), null,
                                      command.isQueued());
    }
}
