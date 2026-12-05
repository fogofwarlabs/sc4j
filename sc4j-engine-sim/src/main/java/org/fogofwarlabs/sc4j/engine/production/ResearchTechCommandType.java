package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.fogofwarlabs.sc4j.engine.command.CommandOutput;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.content.type.TechType;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.entity.EntityRef;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Starts researching a tech at a player's producing unit: the engine default command of a person's research. A mod registers it in its
 * {@link org.fogofwarlabs.sc4j.engine.command.CommandRegistry} under the id of its command stream.
 * {@snippet :
 * ResearchTechCommandType research = new ResearchTechCommandType(6);
 * sink.submit(player, research, research.create(game, producer, tech));
 *}
 * <p>
 * The payload is {@value #PAYLOAD_LENGTH} little-endian bytes: a reference to the producer (eight bytes, {@link EntityRef#encode()}) and the tech
 * index (two bytes). Executing a command resolves the handle against the game's unit pool: a unit whose slot was freed or reused since or a tech
 * index outside the content does nothing. Otherwise the game's player actions validate and start the research ({@link PlayerActions#research}),
 * which refuses a unit the issuing player does not own and what the research system does not allow for the command's request
 * ({@link ResearchSystem#startResearch(ActionRequest, Unit, TechType)}).
 * <p>
 * Determinism contract: executing a command changes only the producer's research and the owner's resources, through the game's player actions.
 */
public final class ResearchTechCommandType implements CommandType<ResearchTechCommand> {
    /**
     * The length of the encoded payload in bytes.
     */
    public static final int PAYLOAD_LENGTH = 10;

    private final int id;

    /**
     * Creates a {@link ResearchTechCommandType} instance.
     *
     * @param id the id of the type in the mod's command stream, {@code 0} or more
     * @throws IllegalArgumentException if the id is negative
     */
    public ResearchTechCommandType(int id) {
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
     * Creates a {@link ResearchTechCommand} instance that researches a tech at a producer, encoding both for the game.
     *
     * @param game     the game the producer belongs to
     * @param producer the producing unit
     * @param tech     the tech to research
     * @return the created {@link ResearchTechCommand} instance
     */
    public @NotNull ResearchTechCommand create(@NotNull Game game, @NotNull Unit producer, @NotNull TechType tech) {
        return new ResearchTechCommand(game.getPool(Unit.KIND).createRef(producer),
                                       game.getContent().getDefinition().getTypes(TechType.KIND).indexOf(tech));
    }

    /**
     * Reads a command from its encoded payload.
     *
     * @param input the payload of one command, positioned at its first byte
     * @return the command
     * @throws IOException if the payload is not a well-formed command of this type
     */
    @Override
    public @NotNull ResearchTechCommand read(@NotNull CommandInput input) throws IOException {
        EntityRef<Unit> producer = EntityRef.decode(input.readLong());
        int techIndex = input.readUnsignedShort();

        if (producer == null) {
            throw Exceptions.newIOException("The command names no producer.");
        }

        return new ResearchTechCommand(producer, techIndex);
    }

    /**
     * Writes the encoded payload of a command.
     *
     * @param command the command
     * @param output  the output the payload is appended to
     */
    @Override
    public void write(@NotNull ResearchTechCommand command, @NotNull CommandOutput output) {
        output.writeLong(command.getProducer().encode())
              .writeShort(command.getTechIndex());
    }

    /**
     * Applies a command of a player to the game.
     *
     * @param game    the game
     * @param player  the issuing player
     * @param command the command
     */
    @Override
    public void execute(@NotNull Game game, @NotNull Player player, @NotNull ResearchTechCommand command) {
        TypeRegistry<TechType> techs = game.getContent().getDefinition().getTypes(TechType.KIND);
        Unit producer = game.getPool(Unit.KIND).resolve(command.getProducer());

        if (producer == null || command.getTechIndex() >= techs.getCount()) {
            return;
        }

        game.getPlayerActions().research(ActionRequest.ofCommand(player, this), producer, techs.get(command.getTechIndex()));
    }
}
