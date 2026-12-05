package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.fogofwarlabs.sc4j.engine.command.CommandOutput;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UpgradeType;
import org.fogofwarlabs.sc4j.engine.entity.EntityRef;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Starts the next level of an upgrade at a player's producing unit: the engine default command of a person's upgrade. A mod registers it in its
 * {@link org.fogofwarlabs.sc4j.engine.command.CommandRegistry} under the id of its command stream.
 * {@snippet :
 * ResearchUpgradeCommandType upgrade = new ResearchUpgradeCommandType(7);
 * sink.submit(player, upgrade, upgrade.create(game, producer, armor));
 *}
 * <p>
 * The payload is {@value #PAYLOAD_LENGTH} little-endian bytes: a reference to the producer (eight bytes, {@link EntityRef#encode()}) and the
 * upgrade index (two bytes). Executing a command resolves the handle against the game's unit pool: a unit whose slot was freed or reused since or
 * an upgrade index outside the content does nothing. Otherwise the game's player actions validate and start the upgrade
 * ({@link PlayerActions#upgrade}), which refuses a unit the issuing player does not own and what the research system does not allow for the
 * command's request ({@link ResearchSystem#startUpgrade(ActionRequest, Unit, UpgradeType)}).
 * <p>
 * Determinism contract: executing a command changes only the producer's research and the owner's resources, through the game's player actions.
 */
public final class ResearchUpgradeCommandType implements CommandType<ResearchUpgradeCommand> {
    /**
     * The length of the encoded payload in bytes.
     */
    public static final int PAYLOAD_LENGTH = 10;

    private final int id;

    /**
     * Creates a {@link ResearchUpgradeCommandType} instance.
     *
     * @param id the id of the type in the mod's command stream, {@code 0} or more
     * @throws IllegalArgumentException if the id is negative
     */
    public ResearchUpgradeCommandType(int id) {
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
     * Creates a {@link ResearchUpgradeCommand} instance that researches the next level of an upgrade at a producer, encoding both for the game.
     *
     * @param game     the game the producer belongs to
     * @param producer the producing unit
     * @param upgrade  the upgrade to research
     * @return the created {@link ResearchUpgradeCommand} instance
     */
    public @NotNull ResearchUpgradeCommand create(@NotNull Game game, @NotNull Unit producer, @NotNull UpgradeType upgrade) {
        return new ResearchUpgradeCommand(game.getPool(Unit.KIND).createRef(producer),
                                          game.getContent().getDefinition().getTypes(UpgradeType.KIND).indexOf(upgrade));
    }

    /**
     * Reads a command from its encoded payload.
     *
     * @param input the payload of one command, positioned at its first byte
     * @return the command
     * @throws IOException if the payload is not a well-formed command of this type
     */
    @Override
    public @NotNull ResearchUpgradeCommand read(@NotNull CommandInput input) throws IOException {
        EntityRef<Unit> producer = EntityRef.decode(input.readLong());
        int upgradeIndex = input.readUnsignedShort();

        if (producer == null) {
            throw Exceptions.newIOException("The command names no producer.");
        }

        return new ResearchUpgradeCommand(producer, upgradeIndex);
    }

    /**
     * Writes the encoded payload of a command.
     *
     * @param command the command
     * @param output  the output the payload is appended to
     */
    @Override
    public void write(@NotNull ResearchUpgradeCommand command, @NotNull CommandOutput output) {
        output.writeLong(command.getProducer().encode())
              .writeShort(command.getUpgradeIndex());
    }

    /**
     * Applies a command of a player to the game.
     *
     * @param game    the game
     * @param player  the issuing player
     * @param command the command
     */
    @Override
    public void execute(@NotNull Game game, @NotNull Player player, @NotNull ResearchUpgradeCommand command) {
        TypeRegistry<UpgradeType> upgrades = game.getContent().getDefinition().getTypes(UpgradeType.KIND);
        Unit producer = game.getPool(Unit.KIND).resolve(command.getProducer());

        if (producer == null || command.getUpgradeIndex() >= upgrades.getCount()) {
            return;
        }

        game.getPlayerActions().upgrade(ActionRequest.ofCommand(player, this), producer, upgrades.get(command.getUpgradeIndex()));
    }
}
