package org.fogofwarlabs.sc4j.engine.file;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;

/**
 * Describes the format of a kind of a mod's game files, the one a client lists, opens and writes: replays and saved games. The engine
 * formats ({@link org.fogofwarlabs.sc4j.engine.replay.EngineReplayFormat}, {@link org.fogofwarlabs.sc4j.engine.save.EngineSaveFormat}) serve
 * a mod without its own; a mod with its own format implements this interface. What a file holds and how a game is played back or resumed from
 * it belongs to the format's implementation. A replay format records a game ({@link #createRecording}) and plays a file back
 * ({@link #readPlayback}), so the default tasks and scenes record and play replays of any format.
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
     * Reads what a file list shows of a file: its map, its tick and its players.
     *
     * @param contents the file contents
     * @return the created summary
     * @throws IOException if the contents are no readable file of this format for the running mod
     */
    @NotNull S readSummary(byte @NotNull [] contents) throws IOException;

    /**
     * Creates the recording of a game from its tick on, set as the recorder of the game's simulation before the next tick; a format that
     * records no games, such as a saved game format, has none. The start holds what the file needs beside the ticks: the game with its setup and
     * players, the members of its session with their names, the session's rules and the game's own start data, such as the records of a lobby
     * that a file header holds. The recording hears the game's ticks and commands and the commands of its session
     * ({@link org.fogofwarlabs.sc4j.engine.simulation.TickRecorder#recordSessionCommand}).
     *
     * @param start              the start of the game, between ticks
     * @param checkpointInterval the ticks between two state hash checkpoints, {@code 0} for none; a format without checkpoints ignores it
     * @return the created recording, or {@code null} if the format records no games
     * @throws IllegalArgumentException if the interval is negative, or the start lacks data the format needs
     */
    default @Nullable GameRecording createRecording(@NotNull RecordingStart start, int checkpointInterval) {
        return null;
    }

    /**
     * Reads a replay file for playback; a format that records no games, such as a saved game format, plays none back.
     *
     * @param contents the file contents
     * @return the created playback, or {@code null} if the format plays no games back
     * @throws IOException if the contents are no readable replay of this format for the running mod
     */
    default @Nullable GamePlayback readPlayback(byte @NotNull [] contents) throws IOException {
        return null;
    }
}
