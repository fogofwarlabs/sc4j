package org.fogofwarlabs.sc4j.engine.file;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Keeps the stored games of one folder: the replays or the saved games of a mod, read and written through the mod's formats of that kind. The
 * first format is the one new files are written in.
 * <p>
 * Every way of storing takes the contents of a file ({@link #store}); the extension of the file is the one of the format that recognizes the
 * contents. A write that fails leaves the folder as it was. Copying and deleting are done on the file itself ({@link GameFileEntry#getFile()}).
 * <p>
 * The library holds no state besides its folder and formats, so any thread may use it and several may serve one folder.
 */
public final class GameFileLibrary {
    /**
     * The start of the name of a file stored without a name, followed by its recording time ({@link #createName}).
     */
    public static final @NotNull String NAME_PREFIX = "game-";

    private static final @NotNull Logger LOGGER = Logger.of(GameFileLibrary.class);

    private static final @NotNull DateTimeFormatter NAME_TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT);
    private static final char EXTENSION_SEPARATOR = '.';
    /**
     * The characters that separate the parts of a path on any system.
     */
    private static final @NotNull String PATH_SEPARATORS = "/\\:";

    private static final @NotNull Comparator<GameFileEntry> NEWEST_FIRST = Comparator.comparing(GameFileEntry::getRecordingTime).reversed()
                                                                                     .thenComparing(entry -> entry.getFile().getName());

    /**
     * Creates the file name of a stored game without its extension: {@value #NAME_PREFIX} and the local date and time to the second.
     *
     * @param recordingTime the time the game was recorded or saved
     * @return the name, such as {@code game-20261223-142501}
     */
    public static @NotNull String createName(@NotNull Instant recordingTime) {
        return NAME_PREFIX + NAME_TIME.format(recordingTime.atZone(ZoneId.systemDefault()));
    }

    /**
     * Checks whether two names lead to the same existing file, such as two spellings of a name on a file system that ignores case.
     */
    private static boolean isSameFile(@NotNull LocalFile first, @NotNull LocalFile second) throws IOException {
        return first.exists() && second.exists() && Files.isSameFile(first.resolvePath(false), second.resolvePath(false));
    }

    /**
     * Reads the recording time of written contents: the time their header holds, else the current time, also when the format cannot read the
     * header back.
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


    private final @NotNull LocalFolder folder;
    private final @NotNull List<? extends @NotNull GameFileFormat<?>> formats;

    /**
     * Creates a {@link GameFileLibrary} instance.
     *
     * @param folder  the folder, created when a game is stored
     * @param formats the formats of the files, the one that new files are written in first; copied
     */
    public GameFileLibrary(@NotNull LocalFolder folder, @NotNull List<? extends @NotNull GameFileFormat<?>> formats) {
        this.folder  = folder;
        this.formats = List.copyOf(formats);
    }

    /**
     * @return the folder
     */
    public @NotNull LocalFolder getFolder() {
        return this.folder;
    }

    /**
     * @return the formats of the files, the one that new files are written in first; empty when the mod registered none
     */
    public @NotNull List<? extends @NotNull GameFileFormat<?>> getFormats() {
        return this.formats;
    }

    /**
     * @return the format new files are written in, or {@code null} if the library has no format
     */
    public @Nullable GameFileFormat<?> findWritingFormat() {
        return this.formats.isEmpty() ? null : this.formats.getFirst();
    }


    /**
     * Lists the files of the folder that a format reads, without its subfolders. A file no format recognizes is left out; a file that cannot be
     * read is left out and logged; a file of another version of the mod is listed with its difference ({@link GameFileSummary#findMismatch()}).
     *
     * @return the entries, newest recording first, entries of the same time by file name; empty when the folder does not exist
     * @throws IOException if the folder cannot be listed
     */
    public @NotNull List<@NotNull GameFileEntry> list() throws IOException {
        List<GameFileEntry> entries = new ArrayList<>();

        if (!this.folder.exists()) {
            return entries;
        }

        for (LocalFile file : this.folder.getFiles()) {
            try {
                GameFileEntry entry = this.findEntry(file);

                if (entry != null) {
                    entries.add(entry);
                }
            } catch (IOException | RuntimeException exception) {
                LOGGER.warning("GAME FILE SKIPPED: {0} ({1})", file, exception);
            }
        }

        entries.sort(NEWEST_FIRST);

        return entries;
    }

    /**
     * Reads the entry of one file, in this folder or anywhere else, such as a file the user picked or dropped.
     *
     * @param file the file
     * @return the entry, or {@code null} if no format recognizes the file
     * @throws IOException if the file or its header cannot be read
     */
    public @Nullable GameFileEntry findEntry(@NotNull LocalFile file) throws IOException {
        byte[] contents = file.readAllBytes();
        GameFileFormat<?> format = GameFileFormat.find(this.formats, contents);

        return format == null ? null : new GameFileEntry(file, format.getName(), file.getModifiedTime(), format.readSummary(contents));
    }

    /**
     * Stores a game under a name of its recording time ({@link #createName}): the time its header holds, else the current time. A number follows
     * the name when it is taken.
     *
     * @param contents the contents of the file, such as {@link GameRecording#write()} or {@link #writeSave}
     * @return the written file
     * @throws IOException              if the file cannot be written
     * @throws IllegalArgumentException if no format recognizes the contents
     */
    public @NotNull LocalFile store(byte @NotNull [] contents) throws IOException {
        GameFileFormat<?> format = this.requireFormat(contents);
        String name = createName(readRecordingTime(format, contents)) + EXTENSION_SEPARATOR + format.getFileExtension();
        LocalFile file = this.folder.getFreeFile(name);

        while (!file.writeNew(contents)) {
            file = this.folder.getFreeFile(name);
        }

        return file;
    }

    /**
     * Stores a game under a chosen name; a file of the name is replaced.
     *
     * @param contents the contents of the file
     * @param baseName the name without the extension, such as {@code save-1}
     * @return the written file
     * @throws IOException              if the file cannot be written
     * @throws IllegalArgumentException if no format recognizes the contents, or the name is not the name of a file directly in the folder
     */
    public @NotNull LocalFile store(byte @NotNull [] contents, @NotNull String baseName) throws IOException {
        LocalFile file = this.getNamedFile(baseName, EXTENSION_SEPARATOR + this.requireFormat(contents).getFileExtension());

        file.write(contents);

        return file;
    }

    /**
     * Renames a stored game; its extension stays.
     *
     * @param entry    the stored game
     * @param baseName the new name without the extension
     * @return the entry under its new name
     * @throws IOException              if another file has the name or the file cannot be moved
     * @throws IllegalArgumentException if the name is not the name of a file directly in the folder
     */
    @OpenToMods("Uses LocalFile of the run.")
    public @NotNull GameFileEntry rename(@NotNull GameFileEntry entry, @NotNull String baseName) throws IOException {
        LocalFile file = entry.getFile();
        String name = file.getName();
        int extension = name.lastIndexOf(EXTENSION_SEPARATOR);
        LocalFile target = this.getNamedFile(baseName, extension > 0 ? name.substring(extension) : "");
        boolean sameFile = target.equals(file) || isSameFile(target, file);

        if (!sameFile && target.exists()) {
            throw Exceptions.newIOException("The name {0} is taken.", target.getName());
        }

        if (sameFile && !target.getName().equals(name)) {
            // A file system that ignores case takes the new spelling only over another name.
            LocalFile between = this.folder.getFreeFile(target.getName());

            file.moveTo(between);
            between.moveTo(target);
        } else {
            file.moveTo(target);
        }

        return new GameFileEntry(target, entry.getFormatName(), entry.getModifiedTime(), entry.getSummary());
    }


    /**
     * Writes a saved game in the format new files are written in, without storing it: the caller calls it between two ticks and may store the
     * contents ({@link #store}) later or on another thread.
     *
     * @param start the game between two ticks, with the members of its session and the time it is saved
     * @return the contents of the file
     * @throws IllegalStateException    if the library has no format that saves games, or the game cannot be saved
     * @throws IllegalArgumentException if the format cannot write the setup of the game
     */
    public byte @NotNull [] writeSave(@NotNull GameFileStart start) {
        GameFileFormat<?> format = this.findWritingFormat();
        byte[] contents = format != null ? format.writeSave(start) : null;

        if (contents == null) {
            throw Exceptions.newIllegalStateException("The library of {0} has no format that saves games.", this.folder);
        }

        return contents;
    }

    /**
     * Reads a replay for playback through the format that recognizes it.
     *
     * @param file the replay, in this folder or anywhere else
     * @return the read playback
     * @throws IOException if the file cannot be read or no format plays it
     */
    public @NotNull GamePlayback readPlayback(@NotNull LocalFile file) throws IOException {
        byte[] contents = file.readAllBytes();
        GameFileFormat<?> format = GameFileFormat.find(this.formats, contents);
        GamePlayback playback = format != null ? format.readPlayback(contents) : null;

        if (playback == null) {
            throw Exceptions.newIOException("The mod has no format that plays {0}.", file);
        }

        return playback;
    }

    /**
     * Reads a saved game for loading through the format that recognizes it.
     *
     * @param file the saved game, in this folder or anywhere else
     * @return the read saved game
     * @throws IOException if the file cannot be read or no format loads it
     */
    public @NotNull SavedGame readSave(@NotNull LocalFile file) throws IOException {
        byte[] contents = file.readAllBytes();
        GameFileFormat<?> format = GameFileFormat.find(this.formats, contents);
        SavedGame saved = format != null ? format.readSave(contents) : null;

        if (saved == null) {
            throw Exceptions.newIOException("The mod has no format that loads {0}.", file);
        }

        return saved;
    }

    private @NotNull GameFileFormat<?> requireFormat(byte @NotNull [] contents) {
        GameFileFormat<?> format = GameFileFormat.find(this.formats, contents);

        if (format == null) {
            throw Exceptions.newIllegalArgumentException("No format of the library of {0} recognizes the contents.", this.folder);
        }

        return format;
    }

    private @NotNull LocalFile getNamedFile(@NotNull String baseName, @NotNull String ending) {
        if (baseName.isBlank() || baseName.chars().anyMatch(character -> PATH_SEPARATORS.indexOf(character) >= 0)) {
            throw Exceptions.newIllegalArgumentException("Not the name of a file directly in {0}: {1}", this.folder, baseName);
        }

        return this.folder.getFile(baseName + ending);
    }
}
