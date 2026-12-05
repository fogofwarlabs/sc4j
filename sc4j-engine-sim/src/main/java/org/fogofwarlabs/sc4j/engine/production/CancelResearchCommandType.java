package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.fogofwarlabs.sc4j.engine.command.CommandOutput;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.entity.EntityRef;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Cancels the research of a player's producing unit: the engine default command of a person's research cancel. A mod registers it in its
 * {@link org.fogofwarlabs.sc4j.engine.command.CommandRegistry} under the id of its command stream.
 * {@snippet :
 * CancelResearchCommandType cancelResearch = new CancelResearchCommandType(8);
 * sink.submit(player, cancelResearch, cancelResearch.create(game, producer));
 *}
 * <p>
 * The payload is {@value #PAYLOAD_LENGTH} little-endian bytes: a reference to the producer (eight bytes, {@link EntityRef#encode()}). Executing a
 * command resolves the handle against the game's unit pool: a unit whose slot was freed or reused since does nothing. Otherwise the game's player
 * actions cancel the research ({@link PlayerActions#cancelResearch}), which refuses a unit the issuing player does not own; a producer without
 * research does nothing. The refund is the research system's.
 * <p>
 * Determinism contract: executing a command changes only the producer's research and the owner's resources, through the game's player actions.
 */
public final class CancelResearchCommandType implements CommandType<CancelResearchCommand> {
    /**
     * The length of the encoded payload in bytes.
     */
    public static final int PAYLOAD_LENGTH = 8;

    private final int id;

    /**
     * Creates a {@link CancelResearchCommandType} instance.
     *
     * @param id the id of the type in the mod's command stream, {@code 0} or more
     * @throws IllegalArgumentException if the id is negative
     */
    public CancelResearchCommandType(int id) {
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
     * Creates a {@link CancelResearchCommand} instance that cancels the research of a producer, encoding the producer for the game.
     *
     * @param game     the game the producer belongs to
     * @param producer the producing unit
     * @return the created {@link CancelResearchCommand} instance
     */
    public @NotNull CancelResearchCommand create(@NotNull Game game, @NotNull Unit producer) {
        return new CancelResearchCommand(game.getPool(Unit.KIND).createRef(producer));
    }

    /**
     * Reads a command from its encoded payload.
     *
     * @param input the payload of one command, positioned at its first byte
     * @return the command
     * @throws IOException if the payload is not a well-formed command of this type
     */
    @Override
    public @NotNull CancelResearchCommand read(@NotNull CommandInput input) throws IOException {
        EntityRef<Unit> producer = EntityRef.decode(input.readLong());

        if (producer == null) {
            throw Exceptions.newIOException("The command names no producer.");
        }

        return new CancelResearchCommand(producer);
    }

    /**
     * Writes the encoded payload of a command.
     *
     * @param command the command
     * @param output  the output the payload is appended to
     */
    @Override
    public void write(@NotNull CancelResearchCommand command, @NotNull CommandOutput output) {
        output.writeLong(command.getProducer().encode());
    }

    /**
     * Applies a command of a player to the game.
     *
     * @param game    the game
     * @param player  the issuing player
     * @param command the command
     */
    @Override
    public void execute(@NotNull Game game, @NotNull Player player, @NotNull CancelResearchCommand command) {
        Unit producer = game.getPool(Unit.KIND).resolve(command.getProducer());

        if (producer != null) {
            game.getPlayerActions().cancelResearch(ActionRequest.ofCommand(player, this), producer);
        }
    }
}
