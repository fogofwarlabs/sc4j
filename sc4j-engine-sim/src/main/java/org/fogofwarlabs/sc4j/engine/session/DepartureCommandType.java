package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.fogofwarlabs.sc4j.engine.command.CommandOutput;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.event.EventChannel;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.PlayerDepartedEvent;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;

/**
 * Encodes a participant's departure from a network session ({@link DepartureCommand}). A network session puts the command into the departed
 * player's input at the tick every machine agreed on (the turn step of a lockstep session, the confirmed tick of a rollback session), so it runs
 * and is recorded like the player's own commands. An observer's departure is only recorded as a session command ({@link DepartureLog},
 * {@link Simulation#recordSessionCommand}).
 * <p>
 * The id is {@link #ID} in every command stream, past the ids a {@link CommandRegistry} holds: a lockstep turn writer refuses to queue it, a
 * turn received from a participant that names it is refused like any id without type, and a replay reads it. The payload is empty.
 * {@link #execute} announces the departure ({@link PlayerDepartedEvent}) and changes nothing else.
 */
public final class DepartureCommandType implements CommandType<DepartureCommand> {
    /**
     * The id of the type in every command stream, the one id no {@link CommandRegistry} holds.
     */
    public static final int ID = CommandRegistry.MAXIMUM_ID_COUNT;
    /**
     * The departure command type.
     */
    public static final @NotNull DepartureCommandType INSTANCE = new DepartureCommandType();

    private DepartureCommandType() {
    }

    /**
     * @return the id of the type in every command stream, {@value #ID}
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
     */
    @Override
    public @NotNull DepartureCommand read(@NotNull CommandInput input) {
        return DepartureCommand.INSTANCE;
    }

    /**
     * Writes the encoded payload of a command: nothing.
     *
     * @param command the command
     * @param output  the output the payload is appended to
     */
    @Override
    public void write(@NotNull DepartureCommand command, @NotNull CommandOutput output) {
        // The command has no payload.
    }

    /**
     * Applies a command of a player to the game.
     * <p>
     * Announces that the player's participant left ({@link PlayerDepartedEvent}).
     *
     * @param game    the game
     * @param player  the issuing player
     * @param command the command
     */
    @Override
    public void execute(@NotNull Game game, @NotNull Player player, @NotNull DepartureCommand command) {
        EventChannel<PlayerDepartedEvent> channel = game.getEvents().getChannel(PlayerDepartedEvent.TYPE);

        if (channel.isListened()) {
            PlayerDepartedEvent event = channel.prepare();

            event.set(player);
            channel.publish(event);
        }
    }
}
