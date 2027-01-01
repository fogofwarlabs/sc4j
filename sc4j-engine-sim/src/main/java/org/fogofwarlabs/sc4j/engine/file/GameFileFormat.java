package org.fogofwarlabs.sc4j.engine.file;

import org.fogofwarlabs.sc4j.engine.replay.EngineReplayFormat;
import org.fogofwarlabs.sc4j.engine.save.EngineSaveFormat;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;

/**
 * Describes the format of one kind of a mod's game files: replays or saved games. The engine formats ({@link EngineReplayFormat},
 * {@link EngineSaveFormat}) serve a mod without its own. A replay format records games ({@link #createRecording}) and plays files back
 * ({@link #readPlayback}); a save format saves games ({@link #writeSave}) and loads them ({@link #readSave}).
 *
 * @param <S> the summary class the format reads
 */
public interface GameFileFormat<S extends GameFileSummary> {
    /**
     * Finds the format of a file among a mod's formats of one kind: the first whose {@link #matches} accepts the contents.
     *
     * @param <F>      the format class
     * @param formats  the formats, in the mod's order
     * @param contents the file contents
     * @return the first format the contents start like, or {@code null} if none
     */
    static <F extends GameFileFormat<?>> @Nullable F find(@NotNull List<? extends F> formats, byte @NotNull [] contents) {
        for (F format : formats) {
            if (format.matches(contents)) {
                return format;
            }
        }

        return null;
    }

    /**
     * @return the name of the format for people, such as {@code SC4J engine replay}
     */
    @NotNull String getName();

    /**
     * @return the file name extension of the format's files, without the dot, such as {@code sc4r}
     */
    @NotNull String getFileExtension();

    /**
     * Tests whether file contents start like a file of this format; the contents may still be damaged.
     *
     * @param contents the file contents
     * @return {@code true} if the contents start like a file of this format, {@code false} otherwise
     */
    boolean matches(byte @NotNull [] contents);

    /**
     * Reads the summary of a file: its map, its tick and its players. A file that another session identity wrote is summarized too when the
     * format can read its header, with the first part in which the identities differ ({@link GameFileSummary#findMismatch()}).
     *
     * @param contents the file contents
     * @return the created summary
     * @throws IOException if the contents are no file of this format whose header the format reads
     */
    @NotNull S readSummary(byte @NotNull [] contents) throws IOException;

    /**
     * Creates the recording of a game from its current tick on. The caller sets it as the recorder of the game's simulation before the next
     * tick. The start holds what the file needs beside the ticks: the game, the session members, the session rules and the game's own start data.
     *
     * @param start              the start of the game, between ticks
     * @param checkpointInterval the ticks between two state hash checkpoints, {@code 0} for none; a format without checkpoints ignores it
     * @return the created recording, or {@code null} if the format records no games
     * @throws IllegalArgumentException if the interval is negative, or the start lacks data the format needs
     */
    default @Nullable GameRecording createRecording(@NotNull GameFileStart start, int checkpointInterval) {
        return null;
    }

    /**
     * Reads a replay for playback.
     *
     * @param contents the file contents
     * @return the created playback, or {@code null} if the format plays no games back
     * @throws IOException if the contents are no readable replay of this format for the running mod
     */
    default @Nullable GamePlayback readPlayback(byte @NotNull [] contents) throws IOException {
        return null;
    }

    /**
     * Saves a game between two ticks: writes the file of its setup, the members of its session, the time and its current state.
     *
     * @param start the game between two ticks, with the members of its session and the time it is saved
     * @return the file contents, or {@code null} if the format saves no games
     * @throws IllegalStateException    if the game cannot be saved, for example because it cannot be snapshotted
     * @throws IllegalArgumentException if the format cannot write the game's setup
     */
    default byte @Nullable [] writeSave(@NotNull GameFileStart start) {
        return null;
    }

    /**
     * Reads a saved game for loading.
     *
     * @param contents the file contents
     * @return the created saved game, or {@code null} if the format loads no games
     * @throws IOException if the contents are no readable saved game of this format for the running mod
     */
    default @Nullable SavedGame readSave(byte @NotNull [] contents) throws IOException {
        return null;
    }
}
