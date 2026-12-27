package org.fogofwarlabs.sc4j.engine.command;

import org.fogofwarlabs.sc4j.base.collection.FrozenSlotTable;
import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Holds the {@link CommandType} of every command id of one command stream, one slot per id from {@code 0} to the id count minus one. An id
 * without a type is not a command of the stream.
 * <p>
 * The mod fills a registry before the first tick and then {@link #freeze freezes} it. A lookup is an array read and allocates nothing.
 *
 * @param <T> the command type class of the stream
 */
public final class CommandRegistry<T extends CommandType<?>> {
    /**
     * The most ids of a command stream: {@code 0} to {@code 0xFFFE}. The id {@code 0xFFFF} is the session's departure
     * ({@link org.fogofwarlabs.sc4j.engine.session.DepartureCommandType#ID}), which no registry holds.
     */
    public static final int MAXIMUM_ID_COUNT = 0xFFFF;

    /**
     * Reads a command of a type and executes it.
     *
     * @param <C>    the command class
     * @param type   the command type
     * @param game   the game
     * @param player the issuing player
     * @param input  the payload of the command
     * @throws IOException if the payload is not a command of the type
     */
    public static <C> void readAndExecute(@NotNull CommandType<C> type, @NotNull Game game, @NotNull Player player, @NotNull CommandInput input) throws IOException {
        type.execute(game, player, type.read(input));
    }

    /**
     * Reads one command of a type from a payload that comes from outside this machine, before any tick runs it. The payload must be exactly
     * one command of the type; an unchecked exception of the codec refuses the payload as well.
     *
     * @param <C>     the command class
     * @param type    the command type
     * @param payload the payload of one command, positioned at its first byte
     * @return the command
     * @throws IOException if the type does not read the payload, fails reading it or leaves bytes of it unread
     */
    public static <C> @NotNull C readCommand(@NotNull CommandType<C> type, @NotNull CommandInput payload) throws IOException {
        C command;

        try {
            command = type.read(payload);
        } catch (RuntimeException exception) {
            throw Exceptions.newIOException(exception, "The command id {0} is malformed: its type fails reading it.", type.getId());
        }

        if (payload.getRemaining() != 0) {
            throw Exceptions.newIOException("The command id {0} has {1} bytes its type does not read.", type.getId(), payload.getRemaining());
        }

        return command;
    }


    private final @NotNull FrozenSlotTable<T> types;

    /**
     * Creates a {@link CommandRegistry} instance without command types.
     *
     * @param idCount the number of ids, {@code 0} to {@code idCount - 1}
     * @throws IllegalArgumentException if the count is negative or above {@link #MAXIMUM_ID_COUNT}
     */
    public CommandRegistry(int idCount) {
        if (idCount < 0 || idCount > MAXIMUM_ID_COUNT) {
            throw Exceptions.newIllegalArgumentException("Invalid command id count: {0}", idCount);
        }

        this.types = new FrozenSlotTable<>(idCount);
    }

    /**
     * @return the number of ids
     */
    public int getIdCount() {
        return this.types.getSlotCount();
    }

    /**
     * @return {@code true} if the registration has ended, {@code false} otherwise
     */
    public boolean isFrozen() {
        return this.types.isFrozen();
    }

    /**
     * Returns the type of an id.
     *
     * @param id the command id
     * @return the type
     * @throws IllegalArgumentException if the id has no type
     */
    public @NotNull T get(int id) {
        T type = this.find(id);

        if (type == null) {
            throw Exceptions.newIllegalArgumentException("The command id {0} has no command type.", id);
        }

        return type;
    }

    /**
     * Finds the type of an id.
     *
     * @param id the command id, any value
     * @return the type, or {@code null} if the id has none or lies outside the registry
     */
    public @Nullable T find(int id) {
        return this.types.find(id);
    }

    /**
     * Registers a type at its id.
     *
     * @param type the type
     * @throws IllegalArgumentException if its id lies outside the registry or already has a type
     * @throws IllegalStateException    if the registry is frozen
     */
    public void register(@NotNull T type) {
        int id = type.getId();

        if (this.types.isFrozen()) {
            throw Exceptions.newIllegalStateException("The command registry is frozen; the command id {0} cannot be registered.", id);
        }

        if (id < 0 || id >= this.types.getSlotCount()) {
            throw Exceptions.newIllegalArgumentException("The command id {0} lies outside the {1} ids of the registry.",
                                                         id, this.types.getSlotCount());
        }

        if (this.types.find(id) != null) {
            throw Exceptions.newIllegalArgumentException("The command id {0} already has a command type.", id);
        }

        this.types.set(id, type);
    }

    /**
     * Ends the registration; later registrations fail. Freezing again has no effect.
     */
    public void freeze() {
        this.types.freeze();
    }
}
