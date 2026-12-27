package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.file.GameFileFormat;
import org.fogofwarlabs.sc4j.engine.file.GameFileSummary;
import org.fogofwarlabs.sc4j.engine.file.GamePlayback;
import org.fogofwarlabs.sc4j.engine.file.GameRecording;
import org.fogofwarlabs.sc4j.engine.mod.ModRun;
import org.fogofwarlabs.sc4j.engine.session.SimulationWatchdog;
import org.fogofwarlabs.sc4j.install.ModFiles;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Keeps the replays of a mod in a replay folder: lists the files its replay formats read, newest recording first ({@link #list}), stores a
 * recorded game under a name of its recording time ({@link #store}), reads a replay for playback through the format that recognizes it
 * ({@link #read}) and deletes a listed replay ({@link #delete}). It also writes the replays of live games: the automatic file once at the end of
 * each game ({@link #saveAtEnd}), the same file from the thread of a {@link SimulationWatchdog} while a tick stalls ({@link #saveStalled}), and a
 * copy under a chosen name ({@link #saveCopy}). It remembers the file written last in the running game ({@link #getLastWritten()}); a new game
 * ({@link #startGame()}) forgets it.
 */
public class ReplayLibrary {
    /**
     * The start of the file name of a stored replay, followed by its recording time ({@link #createName}).
     */
    public static final @NotNull String NAME_PREFIX = "game-";

    private static final @NotNull Logger LOGGER = Logger.of(ReplayLibrary.class);

    private static final @NotNull DateTimeFormatter NAME_TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT);
    private static final char FILE_EXTENSION_SEPARATOR = '.';
    private static final @NotNull String NUMBER_SEPARATOR = "-";

    /**
     * Orders entries by their recording time ({@link #findRecordingTime}), newest first, entries of the same time by file name.
     */
    private static final @NotNull Comparator<GameFileEntry> NEWEST_FIRST = Comparator.comparing(ReplayLibrary::findRecordingTime).reversed()
                                                                                     .thenComparing(entry -> entry.getPath().getFileName().toString());

    /**
     * Writes the running game's replay to a file in the mod's replay format.
     */
    @FunctionalInterface
    public interface ReplayWriter {
        /**
         * Writes the replay of the commands run so far.
         *
         * @param file the file
         * @throws IOException if the file cannot be written
         */
        void write(@NotNull Path file) throws IOException;
    }

    /**
     * Finds the time a listed game was recorded at: the time its summary holds ({@link GameFileSummary#getRecordingMillis()}), else the time
     * its file was last written.
     *
     * @param entry the listed game
     * @return the recording time
     */
    public static @NotNull Instant findRecordingTime(@NotNull GameFileEntry entry) {
        long recordingMillis = entry.getSummary().getRecordingMillis();

        return recordingMillis != GameFileSummary.NO_RECORDING_TIME ? Instant.ofEpochMilli(recordingMillis) : entry.getModifiedTime();
    }

    /**
     * Creates the file name of a replay without its extension: {@value #NAME_PREFIX} and the local date and time of the recording to the
     * second.
     *
     * @param recordingTime the recording time
     * @return the name, such as {@code game-20261223-142501}
     */
    public static @NotNull String createName(@NotNull Instant recordingTime) {
        return NAME_PREFIX + NAME_TIME.format(recordingTime.atZone(ZoneId.systemDefault()));
    }

    /**
     * Copies a written replay under another name, replacing an existing file and creating the folders. Logs the result.
     *
     * @param written the written replay, or {@code null} when none was written
     * @param target  the chosen file
     * @return {@code true} if the chosen file holds the replay, {@code false} otherwise
     */
    public static boolean saveCopy(@Nullable Path written, @NotNull Path target) {
        if (written == null || !Files.isRegularFile(written)) {
            return false;
        }

        try {
            if (target.getParent() != null) {
                Files.createDirectories(target.getParent());
            }

            if (!written.toAbsolutePath().normalize().equals(target.toAbsolutePath().normalize())) {
                Files.copy(written, target, StandardCopyOption.REPLACE_EXISTING);
            }

            LOGGER.info("LIVE REPLAY SAVED: " + target);

            return true;
        } catch (IOException exception) {
            LOGGER.warning("LIVE REPLAY SAVE FAILED: " + exception.getMessage());

            return false;
        }
    }

    /**
     * Finds the recording time of a recorded game: the time its header holds, else the current time when the header holds none or the format
     * cannot read it back.
     *
     * @param format   the format that wrote the contents
     * @param contents the written contents
     * @return the recording time
     */
    private static @NotNull Instant readRecordingTime(@NotNull GameFileFormat<?> format, byte @NotNull [] contents) {
        long recordingMillis;

        try {
            recordingMillis = format.readSummary(contents).getRecordingMillis();
        } catch (IOException | RuntimeException exception) {
            recordingMillis = GameFileSummary.NO_RECORDING_TIME;
        }

        return recordingMillis != GameFileSummary.NO_RECORDING_TIME ? Instant.ofEpochMilli(recordingMillis) : Instant.now();
    }


    private final @NotNull Path folder;
    private final @NotNull List<? extends @NotNull GameFileFormat<?>> formats;

    /**
     * Whether the running game's replay was written at its end.
     */
    private volatile boolean saved;
    /**
     * The replay file written last in the running game.
     */
    private @Nullable Path lastWritten;

    /**
     * Creates a {@link ReplayLibrary} instance of a mod's run: its replay folder ({@link ModFiles#getReplaysDirectory()}) and its replay formats
     * ({@link ModRun#getReplayFormats()}).
     *
     * @param run the mod's run
     */
    public ReplayLibrary(@NotNull ModRun run) {
        this(run.getContext().getFiles().getReplaysDirectory(), run.getReplayFormats());
    }

    /**
     * Creates a {@link ReplayLibrary} instance before the first game.
     *
     * @param folder  the replay folder, created when a replay is stored
     * @param formats the mod's replay formats in registration order; the first is the one it records in
     */
    public ReplayLibrary(@NotNull Path folder, @NotNull List<? extends @NotNull GameFileFormat<?>> formats) {
        this.folder  = folder;
        this.formats = List.copyOf(formats);

        this.saved       = false;
        this.lastWritten = null;
    }

    /**
     * @return the replay folder
     */
    public @NotNull Path getFolder() {
        return this.folder;
    }

    /**
     * @return the mod's replay formats in registration order
     */
    public @NotNull List<? extends @NotNull GameFileFormat<?>> getFormats() {
        return this.formats;
    }

    /**
     * Returns the replay file that {@link #store} or {@link #saveAtEnd} wrote last.
     *
     * @return the replay file written last in the running game, or {@code null} if none was written since it started
     */
    public @Nullable Path getLastWritten() {
        return this.lastWritten;
    }


    /**
     * Lists the replays of the folder that a replay format reads ({@link GameFileListUtils#list}).
     *
     * @return the replays, newest recording first ({@link #findRecordingTime}), replays of the same time by file name
     * @throws IOException if the folder cannot be listed
     */
    public @NotNull List<@NotNull GameFileEntry> list() throws IOException {
        List<GameFileEntry> entries = new ArrayList<>(GameFileListUtils.list(this.folder, this.formats));

        entries.sort(NEWEST_FIRST);

        return entries;
    }

    /**
     * Stores a recorded game in the folder, created when missing, with the file name extension of the first format. The file is named by the
     * recording time its header holds, else by the current time ({@link #createName}), also when the format cannot read the header back; a
     * number follows the name when a file of it exists.
     *
     * @param recording the recording, created by the first format ({@link GameFileFormat#createRecording})
     * @return the file name of the stored replay in the folder, such as {@code game-20261223-142501.sc4r}
     * @throws IOException           if the file cannot be written
     * @throws IllegalStateException if the library has no replay format
     */
    public @NotNull String store(@NotNull GameRecording recording) throws IOException {
        if (this.formats.isEmpty()) {
            throw Exceptions.newIllegalStateException("The replay library of {0} has no replay format.", this.folder);
        }

        GameFileFormat<?> format = this.formats.getFirst();
        byte[] contents = recording.write();
        String baseName = createName(readRecordingTime(format, contents));
        String extension = FILE_EXTENSION_SEPARATOR + format.getFileExtension();
        String name = baseName + extension;

        Files.createDirectories(this.folder);

        for (int number = 2; Files.exists(this.folder.resolve(name)); number++) {
            name = baseName + NUMBER_SEPARATOR + number + extension;
        }

        Path file = this.folder.resolve(name);

        Files.write(file, contents);

        this.lastWritten = file;

        return name;
    }

    /**
     * Reads a replay of the folder, or any replay file, for playback through the first replay format that recognizes its contents
     * ({@link GameFileFormat#find}).
     *
     * @param file the replay file
     * @return the read playback
     * @throws IOException if the file cannot be read or no replay format plays it
     */
    public @NotNull GamePlayback read(@NotNull Path file) throws IOException {
        byte[] contents = Files.readAllBytes(file);
        GameFileFormat<?> format = GameFileFormat.find(this.formats, contents);
        GamePlayback playback = format != null ? format.readPlayback(contents) : null;

        if (playback == null) {
            throw Exceptions.newIOException("The mod has no replay format that plays {0}.", file);
        }

        return playback;
    }

    /**
     * Deletes a listed replay.
     *
     * @param entry the replay
     * @throws IOException if the file cannot be deleted
     */
    public void delete(@NotNull GameFileEntry entry) throws IOException {
        Files.deleteIfExists(entry.getPath());
    }

    /**
     * Marks a new game as not yet written and forgets the file written last.
     */
    public void startGame() {
        this.saved       = false;
        this.lastWritten = null;
    }

    /**
     * Writes the automatic replay at the end of the running game, once per game; later calls do nothing. Creates the file's folders and logs a
     * failure.
     *
     * @param file   the automatic file, or {@code null} if this game writes none
     * @param writer the writer of the running game's replay
     */
    public void saveAtEnd(@Nullable Path file, @NotNull ReplayWriter writer) {
        if (this.saved) {
            return;
        }

        this.saved = true;

        if (file == null) {
            return;
        }

        try {
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }

            writer.write(file);
            this.lastWritten = file;
            LOGGER.info("LIVE REPLAY SAVED: " + file);
        } catch (IOException exception) {
            LOGGER.warning("LIVE REPLAY SAVE FAILED: " + exception.getMessage());
        }
    }

    /**
     * Writes the running game's automatic replay with the commands run so far, from the watchdog's thread while a tick stalls. Does nothing
     * after the end of the game; logs a failure.
     *
     * @param file   the automatic file, or {@code null} if this game writes none
     * @param writer the writer of the running game's replay
     */
    public void saveStalled(@Nullable Path file, @NotNull ReplayWriter writer) {
        if (this.saved || file == null) {
            return;
        }

        try {
            writer.write(file);
            LOGGER.info("LIVE REPLAY SAVED (stalled tick): " + file);
        } catch (IOException | RuntimeException exception) {
            LOGGER.warning("LIVE REPLAY SAVE FAILED (stalled tick): " + exception);
        }
    }
}
