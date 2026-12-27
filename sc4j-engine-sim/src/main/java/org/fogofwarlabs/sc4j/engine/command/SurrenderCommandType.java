package org.fogofwarlabs.sc4j.engine.command;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameOutcome;
import org.fogofwarlabs.sc4j.engine.game.PlayerOutcomeDecidedEvent;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Makes the issuing player lose. A mod registers it in its {@link CommandRegistry} under an id of its command stream.
 * {@snippet :
 * SurrenderCommandType surrender = new SurrenderCommandType(5);
 * sink.submit(player, surrender, SurrenderCommand.INSTANCE);
 *}
 * <p>
 * The payload is empty. Executing a command decides a defeat for the issuing player through {@link PlayerActions#surrender} and
 * {@link GameOutcome#decide}; an already decided player keeps its outcome. The game's rules decide whether the other players win.
 * <p>
 * Determinism contract: executing a command changes only the issuing player's outcome and announces it ({@link PlayerOutcomeDecidedEvent}).
 */
public final class SurrenderCommandType implements CommandType<SurrenderCommand> {
    private final int id;

    /**
     * Creates a {@link SurrenderCommandType} instance.
     *
     * @param id the id of the type in the mod's command stream, {@code 0} or more
     * @throws IllegalArgumentException if the id is negative
     */
    public SurrenderCommandType(int id) {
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
     * Reads a command from its encoded payload.
     *
     * @param input the payload of one command, positioned at its first byte
     * @return the command
     */
    @Override
    public @NotNull SurrenderCommand read(@NotNull CommandInput input) {
        return SurrenderCommand.INSTANCE;
    }

    /**
     * Writes the encoded payload of a command: nothing.
     *
     * @param command the command
     * @param output  the output the payload is appended to
     */
    @Override
    public void write(@NotNull SurrenderCommand command, @NotNull CommandOutput output) {
        // The command has no payload.
    }

    /**
     * Applies a command of a player to the game.
     *
     * @param game    the game
     * @param player  the issuing player
     * @param command the command
     */
    @Override
    public void execute(@NotNull Game game, @NotNull Player player, @NotNull SurrenderCommand command) {
        game.getPlayerActions().surrender(ActionRequest.ofCommand(player, this));
    }
}
