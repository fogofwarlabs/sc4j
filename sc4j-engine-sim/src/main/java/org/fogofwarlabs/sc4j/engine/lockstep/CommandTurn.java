package org.fogofwarlabs.sc4j.engine.lockstep;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Holds one participant's decoded turn of the engine network sessions: the sender's latest state hash, if it had one, and the commands of the
 * player it plays in the order it submitted them. {@link CommandTurnWriter} writes the turns; {@link #read} decodes them with the session's
 * {@link CommandRegistry}.
 * <p>
 * A turn is reusable: a session keeps one per participant and tick and decodes each received turn into it ({@link #read}), so decoding
 * allocates nothing but the decoded commands. A new or cleared turn ({@link #clear}) carries no state hash and no command.
 * <p>
 * The turn bytes are little-endian: a flags byte ({@link #STATE_HASH_FLAG} when a state hash follows), then the hash's tick (four bytes) and
 * the hash (eight bytes) if present, the number of commands (two bytes), and for each command its type id (two bytes), its payload length
 * (two bytes) and its payload as the type's codec writes it. A turn names no player: the commands are those of the player the sending peer
 * plays.
 */
public final class CommandTurn {
    /**
     * The flag of a turn that carries its sender's state hash.
     */
    public static final int STATE_HASH_FLAG = 1;
    /**
     * The flags a turn may carry.
     */
    static final int KNOWN_FLAGS = STATE_HASH_FLAG;
    /**
     * The width of an encoded state hash in bytes.
     */
    static final int STATE_HASH_BYTES = Long.BYTES;
    /**
     * The largest command count, type id and payload length a turn encodes (two bytes each).
     */
    static final int MAXIMUM_FIELD_VALUE = 0xFFFF;
    /**
     * The length of the flags field.
     */
    private static final int FLAGS_LENGTH = 1;
    /**
     * The length of the state hash fields: the hash's tick and the hash.
     */
    private static final int STATE_HASH_LENGTH = Integer.BYTES + STATE_HASH_BYTES;
    /**
     * The bytes of a turn without state hash and without command.
     */
    private static final byte @NotNull [] EMPTY_TURN = {0, 0, 0};

    /**
     * Holds one decoded command with its type, so that it is handed on with its own type parameter.
     *
     * @param <C> the command class
     */
    private static final class Entry<C> {
        private final @NotNull CommandType<C> type;
        private final @NotNull C command;

        private Entry(@NotNull CommandType<C> type, @NotNull C command) {
            this.type    = type;
            this.command = command;
        }

        private void submitTo(@NotNull CommandSink sink, @NotNull Player player) {
            sink.submit(player, this.type, this.command);
        }
    }

    /**
     * Decodes a received turn of the engine format into a new turn ({@link #read(byte[], CommandRegistry)}).
     *
     * @param turn     the received turn
     * @param player   the player the sending peer plays, or {@code null} for an observer
     * @param commands the command types of the session by id
     * @return the decoded turn
     * @throws IOException if the bytes are not a turn of the engine format or the turn is invalid
     */
    public static @NotNull CommandTurn read(@NotNull PeerTurn turn, @Nullable Player player,
                                            @NotNull CommandRegistry<? extends CommandType<?>> commands) throws IOException {
        CommandTurn decoded = new CommandTurn(turn.getPeer(), player);

        decoded.read(turn.getTurn(), commands);

        return decoded;
    }

    private static <C> @NotNull Entry<C> readEntry(@NotNull CommandType<C> type, @NotNull CommandInput payload) throws IOException {
        return new Entry<>(type, CommandRegistry.readCommand(type, payload));
    }


    private final @NotNull LockstepPeer peer;
    private final @Nullable Player player;

    private final @NotNull CommandInput input;
    private final @NotNull CommandInput payload;

    private final @NotNull List<@NotNull Entry<?>> entries;

    private boolean stateHashPresent;
    private int hashTick;
    private long stateHash;

    private byte @NotNull [] turn;
    private int commandsOffset;

    /**
     * Creates a {@link CommandTurn} instance of a participant without state hash and without command, for example the turn of a participant that
     * sent nothing.
     *
     * @param peer   the participant
     * @param player the player the participant plays, or {@code null} for an observer, whose turns carry no command
     */
    public CommandTurn(@NotNull LockstepPeer peer, @Nullable Player player) {
        this.peer   = peer;
        this.player = player;

        this.input   = new CommandInput();
        this.payload = new CommandInput();

        this.entries = new ArrayList<>();

        this.stateHashPresent = false;
        this.hashTick         = 0;
        this.stateHash        = 0L;

        this.turn           = EMPTY_TURN;
        this.commandsOffset = FLAGS_LENGTH;
    }

    /**
     * @return the sending peer
     */
    public @NotNull LockstepPeer getPeer() {
        return this.peer;
    }

    /**
     * @return the player the sending peer plays, or {@code null} for an observer, whose turn carries no command
     */
    public @Nullable Player getPlayer() {
        return this.player;
    }

    /**
     * @return {@code true} if the turn carries its sender's state hash, {@code false} otherwise
     */
    public boolean hasStateHash() {
        return this.stateHashPresent;
    }

    /**
     * @return the tick the carried state hash belongs to, {@code 0} without one
     */
    public int getHashTick() {
        return this.hashTick;
    }

    /**
     * @return the carried state hash, {@code 0} without one
     */
    public long getStateHash() {
        return this.stateHash;
    }

    /**
     * @return the number of commands of the turn
     */
    public int getCommandCount() {
        return this.entries.size();
    }


    /**
     * Decodes turn bytes of the engine format into this turn, replacing what it held. A turn is invalid if it names a command id without type,
     * holds a payload its type does not read exactly ({@link CommandRegistry#readCommand}), or carries commands of an observer; an invalid
     * turn leaves this turn cleared, so that none of its commands reaches a tick.
     *
     * @param bytes    the turn bytes, kept without copying
     * @param commands the command types of the session by id
     * @throws IOException if the bytes are not a turn of the engine format or the turn is invalid
     */
    public void read(byte @NotNull [] bytes, @NotNull CommandRegistry<? extends CommandType<?>> commands) throws IOException {
        this.clear();

        try {
            this.decode(bytes, commands);
        } catch (IOException exception) {
            this.clear();

            throw exception;
        }
    }

    /**
     * Clears the turn: no state hash and no command.
     */
    public void clear() {
        this.entries.clear();

        this.stateHashPresent = false;
        this.hashTick         = 0;
        this.stateHash        = 0L;

        this.turn           = EMPTY_TURN;
        this.commandsOffset = FLAGS_LENGTH;
    }

    /**
     * Makes this turn hold what another turn of the same participant holds: its state hash and its decoded commands.
     *
     * @param other the other turn
     * @throws IllegalArgumentException if the other turn is of another participant
     */
    public void copyFrom(@NotNull CommandTurn other) {
        if (other.peer != this.peer) {
            throw Exceptions.newIllegalArgumentException("The turn of {0} does not hold the turn of {1}.", this.peer, other.peer);
        }

        this.entries.clear();

        for (int index = 0; index < other.entries.size(); index++) {
            this.entries.add(other.entries.get(index));
        }

        this.stateHashPresent = other.stateHashPresent;
        this.hashTick         = other.hashTick;
        this.stateHash        = other.stateHash;

        this.turn           = other.turn;
        this.commandsOffset = other.commandsOffset;
    }

    /**
     * Tests whether another turn carries the same commands in the same order, byte for byte; the state hashes do not count.
     *
     * @param other the other turn
     * @return {@code true} if both turns carry the same commands, {@code false} otherwise
     */
    public boolean hasSameCommands(@NotNull CommandTurn other) {
        return Arrays.equals(this.turn, this.commandsOffset, this.turn.length, other.turn, other.commandsOffset, other.turn.length);
    }

    /**
     * Tests whether turn bytes of the engine format carry the same commands as this turn in the same order, byte for byte, without decoding
     * them; the state hashes do not count.
     *
     * @param other the other turn bytes
     * @return {@code true} if both carry the same commands, {@code false} otherwise
     */
    public boolean hasSameCommands(byte @NotNull [] other) {
        int otherOffset = other.length > 0 && (other[0] & STATE_HASH_FLAG) != 0 ? FLAGS_LENGTH + STATE_HASH_LENGTH : FLAGS_LENGTH;

        return otherOffset <= other.length &&
               Arrays.equals(this.turn, this.commandsOffset, this.turn.length, other, otherOffset, other.length);
    }

    /**
     * Hands the commands of the turn to a sink, in their order, as commands of the player the sending peer plays.
     *
     * @param sink the sink of the commands
     */
    public void submitTo(@NotNull CommandSink sink) {
        Player sender = this.player;

        if (sender == null) {
            return;
        }

        for (int index = 0; index < this.entries.size(); index++) {
            this.entries.get(index).submitTo(sink, sender);
        }
    }

    /**
     * @return the peer, the state hash and the command count, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        String hash = this.stateHashPresent ? this.hashTick + ":" + Long.toHexString(this.stateHash) : "none";

        return "CommandTurn[" + this.peer + ", hash " + hash + ", commands " + this.entries.size() + "]";
    }

    private void decode(byte @NotNull [] bytes, @NotNull CommandRegistry<? extends CommandType<?>> commands) throws IOException {
        CommandInput reader = this.input.reset(bytes, 0, bytes.length);
        int flags = reader.readUnsignedByte();

        if ((flags & ~KNOWN_FLAGS) != 0) {
            throw Exceptions.newIOException("Unknown turn flags of {0}: 0x{1}", this.peer, Integer.toHexString(flags));
        }

        boolean hasHash = (flags & STATE_HASH_FLAG) != 0;
        int tick = hasHash ? reader.readInt() : 0;
        long hash = hasHash ? reader.readUnsigned(STATE_HASH_BYTES) : 0L;
        int count = reader.readUnsignedShort();

        if (count > 0 && this.player == null) {
            throw Exceptions.newIOException("{0} plays no player but its turn carries {1} commands.", this.peer, count);
        }

        for (int index = 0; index < count; index++) {
            int typeId = reader.readUnsignedShort();
            int length = reader.readUnsignedShort();
            CommandType<?> type = commands.find(typeId);

            if (type == null) {
                throw Exceptions.newIOException("The turn of {0} names the command id {1}, which has no type.", this.peer, typeId);
            }

            if (length > reader.getRemaining()) {
                throw Exceptions.newIOException("The command {0} of {1} runs past its turn.", index, this.peer);
            }

            int payloadOffset = reader.getPosition();

            this.payload.reset(bytes, payloadOffset, length);

            try {
                this.entries.add(readEntry(type, this.payload));
            } catch (IOException exception) {
                throw Exceptions.newIOException(exception, "The command {0} of {1} is refused: {2}", index, this.peer, exception.getMessage());
            }

            reader.reset(bytes, payloadOffset + length, bytes.length - payloadOffset - length);
        }

        if (reader.getRemaining() != 0) {
            throw Exceptions.newIOException("The turn of {0} has {1} bytes after its commands.", this.peer, reader.getRemaining());
        }

        this.stateHashPresent = hasHash;
        this.hashTick         = tick;
        this.stateHash        = hash;

        this.turn           = bytes;
        this.commandsOffset = FLAGS_LENGTH + (hasHash ? STATE_HASH_LENGTH : 0);
    }
}
