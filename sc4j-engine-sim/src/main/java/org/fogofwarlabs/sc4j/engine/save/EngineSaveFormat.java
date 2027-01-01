package org.fogofwarlabs.sc4j.engine.save;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentityException;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentityMismatch;
import org.fogofwarlabs.sc4j.engine.file.*;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.GameSetupCodec;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.jetbrains.annotations.NotNull;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.util.List;

/**
 * Writes and reads the engine save format, the default saved-game {@link GameFileFormat} of a mod without its own: the session identity of
 * the saving mod, the game setup ({@link GameSetupCodec}), the members of the game's session, the time the game was saved and the state
 * snapshot of the game ({@link StateSnapshot}). {@link #createSave} saves a running game, {@link #write} writes the file and {@link #read}
 * reads it back; a saved game of another session identity is refused ({@link SessionIdentityException}).
 * <p>
 * File layout ({@link DataOutputStream}, big-endian), inside the frame of the engine file formats ({@link IdentityFileFrame}): the magic
 * {@code SC4S} (four bytes), the format version (two bytes), the session identity ({@link SessionIdentity#write}), the setup
 * ({@link GameSetupCodec#write}), the session members ({@link GameFileMemberUtils#write}), the time the game was saved in milliseconds since the
 * epoch (eight bytes, {@link GameFileSummary#NO_RECORDING_TIME} for none), the state snapshot ({@link StateSnapshot#write}: tick, state hash,
 * values length, values); the last four bytes are the CRC-32 of everything before them.
 */
public final class EngineSaveFormat implements GameFileFormat<GameFileSummary> {
    /**
     * The name of the format for people.
     */
    public static final @NotNull String NAME = "SC4J engine save";
    /**
     * The file name extension of engine saved games, without the dot.
     */
    public static final @NotNull String FILE_EXTENSION = "sc4s";

    /**
     * The kind of file the identity refusal names.
     */
    private static final @NotNull String FILE_KIND = "saved game";
    /**
     * The name of the format in the messages.
     */
    private static final @NotNull String FORMAT_DESCRIPTION = "engine saved game";
    /**
     * The first four bytes of an engine saved game: {@code SC4S}.
     */
    private static final int MAGIC = 0x5343_3453;
    /**
     * The format version this engine writes and reads.
     */
    private static final int FORMAT_VERSION = 1;
    /**
     * The frame of engine saved games: magic, format version, session identity and checksum.
     */
    private static final @NotNull IdentityFileFrame FRAME = new IdentityFileFrame(MAGIC, FORMAT_VERSION, FORMAT_DESCRIPTION, FILE_KIND);

    private final @NotNull SessionIdentity identity;
    private final @NotNull GameSetupCodec setupCodec;

    /**
     * Creates an {@link EngineSaveFormat} instance.
     *
     * @param identity   the session identity of the running mod, recorded in saved games and required when reading
     * @param setupCodec the codec of the mod's game setups
     */
    public EngineSaveFormat(@NotNull SessionIdentity identity, @NotNull GameSetupCodec setupCodec) {
        this.identity   = identity;
        this.setupCodec = setupCodec;
    }

    /**
     * @return the identity of the running mod, recorded in saved games and required when reading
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
     * @return the file name extension of the format's saved games, without the dot: {@value #FILE_EXTENSION}
     */
    @Override
    public @NotNull String getFileExtension() {
        return FILE_EXTENSION;
    }


    /**
     * Saves a game between two ticks: the running mod's session identity, the game's setup, the members of its session, the time it is saved
     * and its state snapshot.
     *
     * @param start the game between two ticks, with the members of its session and the time it is saved
     * @return the created {@link EngineSave} instance
     * @throws IllegalStateException    if the game cannot be snapshotted ({@link StateSnapshot#capture})
     * @throws IllegalArgumentException if a member plays a player without a slot in the setup
     */
    public @NotNull EngineSave createSave(@NotNull GameFileStart start) {
        Game game = start.getGame();

        return new EngineSave(this.identity, game.getSetup(), GameFileMemberUtils.create(start), start.getRecordingMillis(),
                              StateSnapshot.capture(game));
    }

    /**
     * Saves a game between two ticks: writes the file of its setup and its current state.
     * <p>
     * The file is the saved game {@link #createSave} creates, written by {@link #write}.
     *
     * @param start the game between two ticks, with the members of its session and the time it is saved
     * @return the file contents
     * @throws IllegalStateException    if the game cannot be snapshotted ({@link StateSnapshot#capture})
     * @throws IllegalArgumentException if the setup codec cannot write the setup, or a member plays a player without a slot in it
     */
    @Override
    public byte @NotNull [] writeSave(@NotNull GameFileStart start) {
        return this.write(this.createSave(start));
    }

    /**
     * Reads a saved game for loading.
     * <p>
     * The saved game is the one {@link #read} reads.
     *
     * @param contents the file contents
     * @return the created saved game
     * @throws SessionIdentityException if the game was saved by another session identity
     * @throws IOException              if the contents are no engine saved game, have another format version, or are truncated or damaged
     */
    @Override
    public @NotNull SavedGame readSave(byte @NotNull [] contents) throws IOException {
        return this.read(contents);
    }

    /**
     * Tests whether file contents start like a file of this format; the contents may still be damaged.
     * <p>
     * The file starts with the magic {@code SC4S}.
     *
     * @param contents the file contents
     * @return {@code true} if the contents start like a saved game of this format, {@code false} otherwise
     */
    @Override
    public boolean matches(byte @NotNull [] contents) {
        return FRAME.matches(contents);
    }

    /**
     * Writes a saved game in the engine save format.
     *
     * @param save the saved game
     * @return the file contents
     * @throws IllegalArgumentException if the setup names a faction or an option the setup codec cannot write ({@link GameSetupCodec#write})
     */
    public byte @NotNull [] write(@NotNull EngineSave save) {
        return FRAME.write(save.getIdentity(), output -> {
            this.setupCodec.write(save.getSetup(), output);
            GameFileMemberUtils.write(save.getMembers(), output);
            output.writeLong(save.getSavingMillis());
            save.getSnapshot().write(output);
        });
    }

    /**
     * Reads a saved game of the engine save format saved by the running mod's session identity.
     *
     * @param contents the file contents
     * @return the created {@link EngineSave} instance
     * @throws SessionIdentityException if the game was saved by another session identity
     * @throws IOException              if the contents are no engine saved game, have another format version, or are truncated or damaged
     */
    public @NotNull EngineSave read(byte @NotNull [] contents) throws IOException {
        DataInputStream input = FRAME.openBody(contents, this.identity);

        try {
            GameSetup setup = this.setupCodec.read(input);
            List<GameFileSummary.Member> members = GameFileMemberUtils.read(input, setup);
            long savingMillis = input.readLong();
            StateSnapshot snapshot = StateSnapshot.read(input);

            if (input.available() != 0) {
                throw Exceptions.newIOException("The engine saved game has {0} bytes after its state snapshot.", input.available());
            }

            return new EngineSave(this.identity, setup, members, savingMillis, snapshot);
        } catch (EOFException exception) {
            throw Exceptions.newIOException(exception, "The engine saved game ends inside its contents.");
        }
    }

    /**
     * Reads the summary of a file: its map, its tick, its players, the members of its session and the time it was saved.
     * <p>
     * The tick is the tick the game was saved at; the players are those of the playing slots, not the neutral slot. A game saved by another
     * session identity is summarized too, with the first differing part ({@link GameFileSummary#findMismatch()}).
     *
     * @param contents the file contents
     * @return the created {@link GameFileSummary} instance
     * @throws IOException if the contents are no engine saved game, have another format version, or are truncated or damaged, or the setup codec cannot read their setup
     */
    @Override
    public @NotNull GameFileSummary readSummary(byte @NotNull [] contents) throws IOException {
        DataInputStream input = FRAME.openFrame(contents);
        SessionIdentityMismatch mismatch = this.identity.findMismatch(SessionIdentity.read(input));

        try {
            GameSetup setup = this.setupCodec.read(input);
            List<GameFileSummary.Member> members = GameFileMemberUtils.read(input, setup);
            long savingMillis = input.readLong();

            return new GameFileSummary(setup.getMap().getName(), input.readInt(), GameFileSummary.findPlayingSlots(setup.getPlayers()), members,
                                       savingMillis, mismatch);
        } catch (EOFException exception) {
            throw Exceptions.newIOException(exception, "The engine saved game ends inside its header.");
        }
    }
}
