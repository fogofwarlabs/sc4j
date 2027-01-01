package org.fogofwarlabs.sc4j.example.order;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.fogofwarlabs.sc4j.engine.command.CommandOutput;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.entity.EntityRef;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.example.rules.ProductionPause;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Pauses or resumes the production queue of a player's producer ({@link ProductionPause#setPaused}): the example's pause command.
 * <p>
 * The payload is {@value #PAYLOAD_LENGTH} little-endian bytes: a reference to the producer (eight bytes, {@link EntityRef#encode()}) and
 * {@code 1} to pause or {@code 0} to resume (one byte). Executing a command does nothing for a producer whose pool slot is freed or reused, or
 * that the issuing player does not own.
 * <p>
 * Determinism contract: executing a command changes only the pause of the producer.
 */
public final class PauseProductionCommandType implements CommandType<PauseProductionCommand> {
    /**
     * The length of the encoded payload in bytes.
     */
    public static final int PAYLOAD_LENGTH = 9;

    private final int id;

    /**
     * Creates a {@link PauseProductionCommandType} instance.
     *
     * @param id the id of the type in the mod's command stream, {@code 0} or more
     * @throws IllegalArgumentException if the id is negative
     */
    public PauseProductionCommandType(int id) {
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
     * Creates a {@link PauseProductionCommand} instance that pauses or resumes a producer's queue.
     *
     * @param game     the game the producer belongs to
     * @param producer the producer
     * @param paused   whether the queue is paused
     * @return the created {@link PauseProductionCommand} instance
     */
    public @NotNull PauseProductionCommand create(@NotNull Game game, @NotNull Unit producer, boolean paused) {
        return new PauseProductionCommand(game.getPool(Unit.KIND).createRef(producer), paused);
    }

    /**
     * Reads a command from its encoded payload.
     *
     * @param input the payload of one command, positioned at its first byte
     * @return the command
     * @throws IOException if the payload is not a well-formed command of this type
     */
    @Override
    public @NotNull PauseProductionCommand read(@NotNull CommandInput input) throws IOException {
        EntityRef<Unit> producer = EntityRef.decode(input.readLong());
        int paused = input.readUnsignedByte();

        if (producer == null) {
            throw Exceptions.newIOException("The command names no producer.");
        }

        if (paused > 1) {
            throw Exceptions.newIOException("Invalid pause flag: {0}", paused);
        }

        return new PauseProductionCommand(producer, paused == 1);
    }

    /**
     * Writes the encoded payload of a command.
     *
     * @param command the command
     * @param output  the output the payload is appended to
     */
    @Override
    public void write(@NotNull PauseProductionCommand command, @NotNull CommandOutput output) {
        output.writeLong(command.getProducer().encode())
              .writeByte(command.isPaused() ? 1 : 0);
    }

    /**
     * Applies a command of a player to the game.
     *
     * @param game    the game
     * @param player  the issuing player
     * @param command the command
     */
    @Override
    public void execute(@NotNull Game game, @NotNull Player player, @NotNull PauseProductionCommand command) {
        Unit producer = game.getPool(Unit.KIND).resolve(command.getProducer());

        if (producer == null || producer.findOwner() != player) {
            return;
        }

        game.getSystem(ProductionPause.KEY).setPaused(producer, command.isPaused());
    }
}
