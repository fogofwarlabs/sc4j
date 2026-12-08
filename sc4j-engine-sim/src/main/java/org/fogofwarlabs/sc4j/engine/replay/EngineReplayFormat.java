package org.fogofwarlabs.sc4j.engine.replay;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentityException;
import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.file.*;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.GameSetupCodec;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.LongSupplier;

/**
 * Writes and reads the engine replay format, the default replay {@link GameFileFormat} of a mod without its own: the identity of the recording
 * mod, the game setup ({@link GameSetupCodec}), the state snapshot the recording started from when it did not start at the first tick, the
 * commands with their tick, player and payload (each command type's codec), and the state hash checkpoints. A mod creates one format with its
 * identity, its command types and its setup codec; {@link #createRecorder} records a game, {@link #write} writes the replay, {@link #read}
 * reads it back and refuses a replay of another identity ({@link SessionIdentityException}) or a damaged one; {@link EngineReplay#createInputs}
 * plays it back.
 * <p>
 * File layout ({@link DataOutputStream}, big-endian), inside the frame of the engine file formats ({@link IdentityFileFrame}): the magic
 * {@code SC4R} (four bytes), the format version (two bytes), the session identity ({@link SessionIdentity#write}), the setup
 * ({@link GameSetupCodec#write}), the end tick (four bytes), a byte {@value #START_SNAPSHOT} and the start snapshot
 * ({@link StateSnapshot#write}) for a recording from a later tick or a byte {@value #NO_START_SNAPSHOT}, then the records in tick order, each
 * a kind byte and the ticks since the previous record (four bytes; the first counts from the start tick): a command ({@value #COMMAND_RECORD})
 * adds the player's slot index (one byte), the command id (two bytes), the payload length (two bytes) and the payload; a checkpoint
 * ({@value #CHECKPOINT_RECORD}) adds the shared state hash of its tick (eight bytes), between ticks before the tick's commands. The end record
 * ({@value #END_RECORD}, kind byte only) closes the records; the last four bytes are the CRC-32 of everything before them.
 */
public final class EngineReplayFormat implements GameFileFormat<GameFileSummary> {
    /**
     * The name of the format for people.
     */
    public static final @NotNull String NAME = "SC4J engine replay";
    /**
     * The file name extension of engine replays, without the dot.
     */
    public static final @NotNull String FILE_EXTENSION = "sc4r";
    /**
     * The largest player slot index a command record encodes (one byte).
     */
    static final int MAXIMUM_PLAYER_INDEX = 0xFF;
    /**
     * The largest command id and payload length a command record encodes (two bytes each).
     */
    static final int MAXIMUM_FIELD_VALUE = 0xFFFF;

    /**
     * The kind of file the identity refusal names.
     */
    private static final @NotNull String FILE_KIND = "replay";
    /**
     * The name of the format in the messages.
     */
    private static final @NotNull String FORMAT_DESCRIPTION = "engine replay";
    /**
     * The first four bytes of an engine replay: {@code SC4R}.
     */
    private static final int MAGIC = 0x5343_3452;
    /**
     * The format version this engine writes and reads.
     */
    private static final int FORMAT_VERSION = 1;
    /**
     * The frame of engine replays: magic, format version, identity and checksum.
     */
    private static final @NotNull IdentityFileFrame FRAME = new IdentityFileFrame(MAGIC, FORMAT_VERSION, FORMAT_DESCRIPTION, FILE_KIND);
    /**
     * The record kind that closes the records.
     */
    private static final int END_RECORD = 0;
    /**
     * The record kind of a command.
     */
    private static final int COMMAND_RECORD = 1;
    /**
     * The record kind of a state hash checkpoint.
     */
    private static final int CHECKPOINT_RECORD = 2;
    /**
     * The byte of a replay recorded from the first tick, without start snapshot.
     */
    private static final int NO_START_SNAPSHOT = 0;
    /**
     * The byte of a replay recorded from a later tick, before its start snapshot.
     */
    private static final int START_SNAPSHOT = 1;

    /**
     * Records a game in the engine replay format: a replay recorder whose replay the format writes.
     */
    private static final class Recording implements GameRecording {
        private final @NotNull EngineReplayFormat format;
        private final @NotNull ReplayRecorder recorder;

        /**
         * Creates a {@link Recording} instance.
         *
         * @param format   the format that writes the file
         * @param recorder the recorder of the game
         */
        private Recording(@NotNull EngineReplayFormat format, @NotNull ReplayRecorder recorder) {
            this.format   = format;
            this.recorder = recorder;
        }

        /**
         * Called once per recorded tick, before the tick's commands.
         *
         * @param tick     the tick
         * @param tickHash supplies the state hash of the tick on demand: the game's shared state hash between ticks, before the tick's commands ({@link org.fogofwarlabs.sc4j.engine.simulation.Simulation#computeSharedTickHash()})
         */
        @Override
        public void recordTick(int tick, @NotNull LongSupplier tickHash) {
            this.recorder.recordTick(tick, tickHash);
        }

        /**
         * Tests whether the recorder reads the state hash of a tick when the tick is recorded ({@link #recordTick}).
         *
         * @param tick the tick
         * @return {@code true} if the tick is a checkpoint tick of the replay, {@code false} otherwise
         */
        @Override
        public boolean isHashTick(int tick) {
            return this.recorder.isHashTick(tick);
        }

        /**
         * Submits one command of a player.
         *
         * @param <C>     the command class
         * @param player  the issuing player
         * @param type    the command type
         * @param command the command
         */
        @Override
        public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
            this.recorder.submit(player, type, command);
        }

        /**
         * Writes the file of the game recorded so far.
         *
         * @return the file contents in the format that created the recording
         */
        @Override
        public byte @NotNull [] write() {
            return this.format.write(this.recorder.createReplay());
        }
    }

    private static int readEndTick(@NotNull DataInputStream input) throws IOException {
        int endTick = input.readInt();

        if (endTick < 0) {
            throw Exceptions.newIOException("Invalid end tick of the engine replay: {0}", endTick);
        }

        return endTick;
    }

    private static @Nullable StateSnapshot readStartSnapshot(@NotNull DataInputStream input, int endTick) throws IOException {
        int start = input.readUnsignedByte();

        if (start == NO_START_SNAPSHOT) {
            return null;
        }

        if (start != START_SNAPSHOT) {
            throw Exceptions.newIOException("Invalid start of the engine replay: {0}", start);
        }

        StateSnapshot snapshot = StateSnapshot.read(input);

        if (snapshot.getTick() < 0 || snapshot.getTick() > endTick) {
            throw Exceptions.newIOException("The engine replay starts at tick {0}, outside its end tick {1}.", snapshot.getTick(), endTick);
        }

        return snapshot;
    }

    private static void writeRecordStart(@NotNull DataOutputStream output, int kind, int tickDelta) throws IOException {
        if (tickDelta < 0) {
            throw Exceptions.newIllegalArgumentException("The records of the replay are {0} ticks apart.", tickDelta);
        }

        output.writeByte(kind);
        output.writeInt(tickDelta);
    }


    private final @NotNull SessionIdentity identity;
    private final @NotNull CommandRegistry<? extends CommandType<?>> commands;
    private final @NotNull GameSetupCodec setupCodec;

    /**
     * Creates an {@link EngineReplayFormat} instance.
     *
     * @param identity   the identity of the running mod: the recorders record it, a replay of another identity is refused
     * @param commands   the command types of the mod's games by id, which decode the recorded commands
     * @param setupCodec the codec of the mod's game setups
     */
    public EngineReplayFormat(@NotNull SessionIdentity identity, @NotNull CommandRegistry<? extends CommandType<?>> commands,
                              @NotNull GameSetupCodec setupCodec) {
        this.identity   = identity;
        this.commands   = commands;
        this.setupCodec = setupCodec;
    }

    /**
     * @return the identity of the running mod, which the recorders record and the reader requires
     */
    public @NotNull SessionIdentity getIdentity() {
        return this.identity;
    }

    /**
     * @return the name of the format for people: {@value #NAME}
     */
    @Override
    public @NotNull String getName() {
        return NAME;
    }

    /**
     * @return the file name extension of the format's replay files, without the dot: {@value #FILE_EXTENSION}
     */
    @Override
    public @NotNull String getFileExtension() {
        return FILE_EXTENSION;
    }

    /**
     * Creates a recorder of a game from its tick on, set on the game's simulation before the next tick: a game before its first tick is
     * recorded from its setup, a game at a later tick (resumed from a saved game) from a state snapshot of that tick without the local section
     * ({@link StateSnapshot#withoutLocalSection()}), as the replay's viewer keeps its own local state.
     *
     * @param game               the game, between ticks
     * @param checkpointInterval the ticks between two state hash checkpoints, {@code 0} for none
     * @return the created {@link ReplayRecorder} instance
     * @throws IllegalArgumentException if the interval is negative
     * @throws IllegalStateException    if a system of the game contributes to the state hash but writes no snapshot, a system cannot write its state in this game ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor#canSnapshot()}), or the scratch slot of a pool is held ({@link org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool#acquireScratch()})
     */
    public @NotNull ReplayRecorder createRecorder(@NotNull Game game, int checkpointInterval) {
        StateSnapshot start = game.getClock().getTick() == 0 ? null : StateSnapshot.capture(game).withoutLocalSection();

        return new ReplayRecorder(this.identity, game.getSetup(), start, checkpointInterval);
    }

    /**
     * Creates the recording of a game from its tick on, set as the recorder of the game's simulation before the next tick; a format that
     * records no games, such as a saved game format, has none. The start holds what the file needs beside the ticks: the game with its setup and
     * players, the members of its session with their names, the session's rules and the game's own start data, such as the records of a lobby
     * that a file header holds. The recording hears the game's ticks and commands and the commands of its session
     * ({@link org.fogofwarlabs.sc4j.engine.simulation.TickRecorder#recordSessionCommand}).
     * <p>
     * The recording is a {@link #createRecorder recorder} of the engine replay format of the start's game that writes its replay with
     * {@link #write}; the engine replay keeps the game's setup and ticks only, so it records neither the members nor the session's commands.
     *
     * @param start              the start of the game, between ticks
     * @param checkpointInterval the ticks between two state hash checkpoints, {@code 0} for none; a format without checkpoints ignores it
     * @return the created recording
     * @throws IllegalArgumentException if the interval is negative
     * @throws IllegalStateException    if a system of the game contributes to the state hash but writes no snapshot, a system cannot write its state in this game ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor#canSnapshot()}), or the scratch slot of a pool is held ({@link org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool#acquireScratch()})
     */
    @Override
    public @NotNull GameRecording createRecording(@NotNull RecordingStart start, int checkpointInterval) {
        return new Recording(this, this.createRecorder(start.getGame(), checkpointInterval));
    }

    /**
     * Reads a replay file for playback; a format that records no games, such as a saved game format, plays none back.
     * <p>
     * The playback is the replay {@link #read} reads.
     *
     * @param contents the file contents
     * @return the created playback
     * @throws SessionIdentityException if the replay was recorded by another session identity
     * @throws IOException              if the contents are no readable replay of this format for the running mod
     */
    @Override
    public @NotNull GamePlayback readPlayback(byte @NotNull [] contents) throws IOException {
        return this.read(contents);
    }

    /**
     * Tests whether file contents start like a replay of this format: with the magic {@code SC4R}; the contents may still be damaged.
     *
     * @param contents the file contents
     * @return {@code true} if the contents start like a replay of this format, {@code false} otherwise
     */
    @Override
    public boolean matches(byte @NotNull [] contents) {
        return FRAME.matches(contents);
    }

    /**
     * Writes a replay in the engine replay format.
     *
     * @param replay the replay
     * @return the file contents
     * @throws IllegalArgumentException if the replay's setup names a faction or an option the setup codec cannot write ({@link GameSetupCodec#write})
     */
    public byte @NotNull [] write(@NotNull EngineReplay replay) {
        return FRAME.write(replay.getIdentity(), output -> this.writeBody(replay, output));
    }

    /**
     * Reads a replay of the engine replay format recorded by the running mod's identity. A command is unknown when the mod's command types do
     * not read its id.
     *
     * @param contents the file contents
     * @return the created {@link EngineReplay} instance
     * @throws SessionIdentityException if the replay was recorded by another session identity
     * @throws IOException              if the contents are no engine replay, have another format version, are truncated or damaged, or name an unknown command
     */
    public @NotNull EngineReplay read(byte @NotNull [] contents) throws IOException {
        DataInputStream input = FRAME.openBody(contents, this.identity);

        try {
            GameSetup setup = this.setupCodec.read(input);
            int endTick = readEndTick(input);
            StateSnapshot startSnapshot = readStartSnapshot(input, endTick);
            List<RecordedCommand> recordedCommands = new ArrayList<>();
            List<StateCheckpoint> checkpoints = new ArrayList<>();

            this.readRecords(input, startSnapshot != null ? startSnapshot.getTick() : 0, endTick, recordedCommands, checkpoints);

            if (input.available() != 0) {
                throw Exceptions.newIOException("The engine replay has {0} bytes after its end record.", input.available());
            }

            return new EngineReplay(this.identity, setup, startSnapshot, endTick, recordedCommands, checkpoints);
        } catch (EOFException exception) {
            throw Exceptions.newIOException(exception, "The engine replay ends inside its records.");
        }
    }

    /**
     * Reads what a replay list shows of a replay: its map, its end tick and the slots of the players who played (not the neutral slot). The
     * summary of a replay of another session identity is refused like the replay.
     *
     * @param contents the file contents
     * @return the created {@link GameFileSummary} instance, whose tick is the replay's end tick
     * @throws SessionIdentityException if the replay was recorded by another session identity
     * @throws IOException              if the contents are no engine replay, have another format version, or are truncated or damaged
     */
    @Override
    public @NotNull GameFileSummary readSummary(byte @NotNull [] contents) throws IOException {
        DataInputStream input = FRAME.openBody(contents, this.identity);

        try {
            GameSetup setup = this.setupCodec.read(input);

            return new GameFileSummary(setup.getMap().getName(), readEndTick(input), GameFileSummary.findPlayingSlots(setup.getPlayers()));
        } catch (EOFException exception) {
            throw Exceptions.newIOException(exception, "The engine replay ends inside its header.");
        }
    }

    private void writeBody(@NotNull EngineReplay replay, @NotNull DataOutputStream output) throws IOException {
        List<RecordedCommand> recorded = replay.getCommands();
        List<StateCheckpoint> checkpoints = replay.getCheckpoints();
        StateSnapshot startSnapshot = replay.getStartSnapshot();
        int commandIndex = 0;
        int checkpointIndex = 0;
        int tick = replay.getStartTick();

        this.setupCodec.write(replay.getSetup(), output);
        output.writeInt(replay.getEndTick());

        if (startSnapshot != null) {
            output.writeByte(START_SNAPSHOT);
            startSnapshot.write(output);
        } else {
            output.writeByte(NO_START_SNAPSHOT);
        }

        // A checkpoint goes before the commands of its tick: it was taken before them.
        while (commandIndex < recorded.size() || checkpointIndex < checkpoints.size()) {
            if (checkpointIndex < checkpoints.size() &&
                (commandIndex == recorded.size() || checkpoints.get(checkpointIndex).getTick() <= recorded.get(commandIndex).getTick())) {
                StateCheckpoint checkpoint = checkpoints.get(checkpointIndex++);

                writeRecordStart(output, CHECKPOINT_RECORD, checkpoint.getTick() - tick);
                output.writeLong(checkpoint.getStateHash());
                tick = checkpoint.getTick();
            } else {
                RecordedCommand command = recorded.get(commandIndex++);

                writeRecordStart(output, COMMAND_RECORD, command.getTick() - tick);
                output.writeByte(command.getPlayerIndex());
                output.writeShort(command.getType().getId());
                output.writeShort(command.getPayload().length);
                output.write(command.getPayload());
                tick = command.getTick();
            }
        }

        output.writeByte(END_RECORD);
    }

    private void readRecords(@NotNull DataInputStream input, int startTick, int endTick,
                             @NotNull List<@NotNull RecordedCommand> recordedCommands, @NotNull List<@NotNull StateCheckpoint> checkpoints) throws IOException {
        CommandInput payloadInput = new CommandInput();
        int tick = startTick;

        while (true) {
            int kind = input.readUnsignedByte();

            if (kind == END_RECORD) {
                return;
            }

            int tickDelta = input.readInt();

            if (tickDelta < 0 || tickDelta >= endTick - tick) {
                throw Exceptions.newIOException("A record of the engine replay lies {0} ticks after tick {1}, past its end tick {2}.",
                                                tickDelta, tick, endTick);
            }

            tick += tickDelta;

            switch (kind) {
                case CHECKPOINT_RECORD -> checkpoints.add(new StateCheckpoint(tick, input.readLong()));
                case COMMAND_RECORD -> {
                    int playerIndex = input.readUnsignedByte();
                    int typeId = input.readUnsignedShort();
                    byte[] payload = new byte[input.readUnsignedShort()];
                    CommandType<?> type = this.commands.find(typeId);

                    input.readFully(payload);

                    if (type == null) {
                        throw Exceptions.newIOException("The engine replay names the command id {0} at tick {1}, which has no type.", typeId, tick);
                    }

                    try {
                        CommandRegistry.readCommand(type, payloadInput.reset(payload, 0, payload.length));
                    } catch (IOException exception) {
                        throw Exceptions.newIOException(exception, "The engine replay's command at tick {0} is refused: {1}",
                                                        tick, exception.getMessage());
                    }

                    recordedCommands.add(new RecordedCommand(tick, playerIndex, type, payload));
                }
                default -> throw Exceptions.newIOException("Unknown record kind {0} of the engine replay at tick {1}", kind, tick);
            }
        }
    }
}
