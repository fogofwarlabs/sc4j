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
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.List;

/**
 * Cancels one queue entry of a player's producing unit ({@link ProductionSystem#cancelTraining(ActionRequest, QueueEntry)}) or the construction of
 * a building under construction ({@link ConstructionSystem#cancelConstruction(ActionRequest, Unit)}). A mod registers it in its
 * {@link CommandRegistry} under the id of its command stream.
 * {@snippet :
 * CancelProductionCommandType cancel = new CancelProductionCommandType(3);
 * sink.submit(player, cancel, cancel.create(game, entry));
 *}
 * <p>
 * The payload is {@value #PAYLOAD_LENGTH} little-endian bytes: a reference to the producer (eight bytes, {@link EntityRef#encode()}) and the queue
 * slot of the entry (one byte). Executing a command does nothing for a producer whose pool slot is freed or reused. Otherwise it cancels by the
 * producer's lifecycle state: a building under construction cancels its construction whatever the slot ({@link PlayerActions#cancelConstruction}),
 * any other unit cancels the entry in the slot when the command runs ({@link ProductionSystem#getQueueEntries},
 * {@link PlayerActions#cancelTraining}); a unit the issuing player does not own is refused, and an empty slot does nothing.
 * <p>
 * Determinism contract: executing a command changes only the producer's queue or construction and the owner's resources and capacity, through
 * the game's player actions.
 */
public final class CancelProductionCommandType implements CommandType<CancelProductionCommand> {
    /**
     * The length of the encoded payload in bytes.
     */
    public static final int PAYLOAD_LENGTH = 9;
    /**
     * The largest queue slot a command names.
     */
    public static final int MAXIMUM_SLOT = 0xFF;

    private final int id;

    /**
     * Creates a {@link CancelProductionCommandType} instance.
     *
     * @param id the id of the type in the mod's command stream, {@code 0} or more
     * @throws IllegalArgumentException if the id is negative
     */
    public CancelProductionCommandType(int id) {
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
     * Creates a {@link CancelProductionCommand} instance that cancels the construction of a building under construction.
     *
     * @param game     the game the building belongs to
     * @param building the building under construction
     * @return the created {@link CancelProductionCommand} instance
     */
    public @NotNull CancelProductionCommand create(@NotNull Game game, @NotNull Unit building) {
        return new CancelProductionCommand(game.getPool(Unit.KIND).createRef(building), 0);
    }

    /**
     * Creates a {@link CancelProductionCommand} instance that cancels an entry of a producer's queue, named by its slot.
     *
     * @param game  the game the producer belongs to
     * @param entry the entry, read from the game's production system
     * @return the created {@link CancelProductionCommand} instance
     * @throws IllegalArgumentException if the entry's slot is above {@link #MAXIMUM_SLOT}
     */
    public @NotNull CancelProductionCommand create(@NotNull Game game, @NotNull QueueEntry entry) {
        int slot = entry.getSlot();

        if (slot < 0 || slot > MAXIMUM_SLOT) {
            throw Exceptions.newIllegalArgumentException("Invalid queue slot: {0}", slot);
        }

        return new CancelProductionCommand(game.getPool(Unit.KIND).createRef(entry.getProducer()), slot);
    }

    /**
     * Reads a command from its encoded payload.
     *
     * @param input the payload of one command, positioned at its first byte
     * @return the command
     * @throws IOException if the payload is not a well-formed command of this type
     */
    @Override
    public @NotNull CancelProductionCommand read(@NotNull CommandInput input) throws IOException {
        EntityRef<Unit> producer = EntityRef.decode(input.readLong());
        int slot = input.readUnsignedByte();

        if (producer == null) {
            throw Exceptions.newIOException("The command names no producer.");
        }

        return new CancelProductionCommand(producer, slot);
    }

    /**
     * Writes the encoded payload of a command.
     *
     * @param command the command
     * @param output  the output the payload is appended to
     */
    @Override
    public void write(@NotNull CancelProductionCommand command, @NotNull CommandOutput output) {
        output.writeLong(command.getProducer().encode())
              .writeByte(command.getSlot());
    }

    /**
     * Applies a command of a player to the game.
     *
     * @param game    the game
     * @param player  the issuing player
     * @param command the command
     */
    @Override
    public void execute(@NotNull Game game, @NotNull Player player, @NotNull CancelProductionCommand command) {
        Unit producer = game.getPool(Unit.KIND).resolve(command.getProducer());

        if (producer == null) {
            return;
        }

        PlayerActions actions = game.getPlayerActions();
        ActionRequest request = ActionRequest.ofCommand(player, this);

        if (producer.getLifecycleState() == UnitLifecycleState.UNDER_CONSTRUCTION) {
            actions.cancelConstruction(request, producer);

            return;
        }

        List<QueueEntry> entries = game.getSystem(ProductionSystem.KEY).getQueueEntries(producer);

        if (command.getSlot() < entries.size()) {
            actions.cancelTraining(request, entries.get(command.getSlot()));
        }
    }
}
