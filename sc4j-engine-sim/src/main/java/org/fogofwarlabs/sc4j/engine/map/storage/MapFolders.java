package org.fogofwarlabs.sc4j.engine.map.storage;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;

/**
 * Holds the map folders of a mod: the ordered folders a lobby's map is searched in and the folder a received map is saved to. The engine's
 * mod context gives a mod's default folders ({@code ModContext.createMapFolders()}).
 * <p>
 * A search ({@link #findFile}) takes the first file, in folder order, that the given {@link MapFileMatch} accepts; the file name is not
 * compared, so a renamed copy is found. Within a folder its files come before its subfolders, which are searched the same way in their
 * listing order. A save ({@link #saveFile}, {@link #moveFile}) never replaces another file: it reuses a file of the same contents under the
 * received name or a numbered one ({@code "<name> (2)<extension>"}), else a complete file takes the first free name, so two runs that save one
 * map at the same time never write into one file. The partial files of the save folder ({@code map-*.part}: a save's temporary file, or a map
 * being received, {@link #getPartialFile}) are never found; a partial file that no run holds and that did not change for
 * {@value #STALE_PARTIAL_FILE_MILLIS} ms is stale ({@link #deleteStalePartialFiles}).
 */
public final class MapFolders {
    /**
     * The subfolder of the first map folder that a mod's storage saves received maps to.
     */
    public static final @NotNull String DOWNLOAD_FOLDER = "downloads";
    /**
     * The time after its last change from which a partial file that no run holds is stale, in milliseconds.
     */
    public static final long STALE_PARTIAL_FILE_MILLIS = 3_600_000L;

    private static final @NotNull Logger LOGGER = Logger.of(MapFolders.class);

    /**
     * The most names a save tries: the received name, then {@code "<name> (2)<extension>"} up to this number.
     */
    private static final int SAVE_NAME_LIMIT = 99;
    /**
     * The first number of a save name taken when the received name holds another file.
     */
    private static final int FIRST_NAME_NUMBER = 2;
    /**
     * The prefix and suffix of a partial file: the temporary file a save is written to before it takes its name, or a map being received.
     */
    private static final @NotNull String PARTIAL_PREFIX = "map-";
    private static final @NotNull String PARTIAL_SUFFIX = ".part";

    /**
     * Creates a {@link MapFolders} instance that searches the folders in order and saves into a subfolder of the first one.
     *
     * @param readFolders   the map folders in search order, the player's own map folder first
     * @param saveSubfolder the name of the subfolder of the first map folder that received maps are saved to
     * @return the created {@link MapFolders} instance, without a save folder when no folder is given
     */
    public static @NotNull MapFolders of(@NotNull List<Path> readFolders, @NotNull String saveSubfolder) {
        return new MapFolders(readFolders, readFolders.isEmpty() ? null : readFolders.getFirst().resolve(saveSubfolder));
    }


    /**
     * Searches one folder: its files in listing order, then its subfolders the same way. A folder that cannot be read is skipped.
     */
    private static @Nullable Path searchFolder(@NotNull Path folder, @NotNull MapFileMatch match) {
        List<Path> entries = new ArrayList<>();

        try (DirectoryStream<Path> children = Files.newDirectoryStream(folder)) {
            for (Path child : children) {
                entries.add(child);
            }
        } catch (IOException | RuntimeException exception) {
            LOGGER.debug("MAP SEARCH: {0} skipped: {1}", folder, exception.getMessage());

            return null;
        }

        for (Path entry : entries) {
            if (Files.isRegularFile(entry) && !isPartialFile(entry) && isMatchingFile(entry, match)) {
                return entry;
            }
        }

        for (Path entry : entries) {
            if (!Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS)) {
                continue;
            }

            Path found = searchFolder(entry, match);

            if (found != null) {
                return found;
            }
        }

        return null;
    }

    /**
     * Checks a file with a match; a file that cannot be read does not match.
     */
    private static boolean isMatchingFile(@NotNull Path file, @NotNull MapFileMatch match) {
        try {
            return match.matches(file);
        } catch (IOException | RuntimeException exception) {
            LOGGER.debug("MAP SEARCH: {0} skipped: {1}", file, exception.getMessage());

            return false;
        }
    }

    /**
     * Checks whether a file is a partial file of a save folder.
     */
    private static boolean isPartialFile(@NotNull Path file) {
        String name = file.getFileName().toString();

        return name.startsWith(PARTIAL_PREFIX) && name.endsWith(PARTIAL_SUFFIX);
    }

    /**
     * Deletes a partial file unless a run holds it: the file is locked and deleted while the lock is held, so no run opens it meanwhile.
     *
     * @return {@code true} if the file was deleted, {@code false} if a run holds it
     */
    private static boolean deleteUnheldFile(@NotNull Path file) throws IOException {
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.WRITE)) {
            FileLock lock;

            try {
                lock = channel.tryLock();
            } catch (OverlappingFileLockException exception) {
                // A run of this process holds the file.
                return false;
            }

            if (lock == null) {
                return false;
            }

            Files.delete(file);

            return true;
        }
    }

    /**
     * Checks whether two files hold the same contents, compared in blocks; a file that cannot be read does not.
     */
    private static boolean hasSameContents(@NotNull Path file, @NotNull Path other) {
        try {
            return Files.size(file) == Files.size(other) && Files.mismatch(file, other) < 0L;
        } catch (IOException exception) {
            return false;
        }
    }

    /**
     * Gives a save name: the received name for number {@code 1}, else {@code "<stem> (<number>)<extension>"}.
     */
    private static @NotNull String getSaveName(@NotNull String name, int number) {
        if (number < FIRST_NAME_NUMBER) {
            return name;
        }

        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        String extension = dot > 0 ? name.substring(dot) : "";

        return stem + " (" + number + ")" + extension;
    }

    /**
     * Moves a complete file to the first save name that is free or holds the same contents; a file moved onto the same contents is deleted.
     */
    private static @NotNull Path placeFile(@NotNull Path folder, @NotNull String fileName, @NotNull Path file) throws IOException {
        for (int number = 1; number <= SAVE_NAME_LIMIT; number++) {
            Path target = folder.resolve(getSaveName(fileName, number));

            if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                if (hasSameContents(target, file)) {
                    Files.delete(file);

                    return target;
                }

                continue;
            }

            try {
                Files.move(file, target);

                return target;
            } catch (FileAlreadyExistsException exception) {
                // Another run took the name meanwhile: its file is taken when it holds the same contents, else the next name is tried.
                if (hasSameContents(target, file)) {
                    Files.delete(file);

                    return target;
                }
            }
        }

        throw Exceptions.newIOException("Every name of the map file {0} holds another file.", fileName);
    }


    private final @NotNull List<Path> readFolders;
    private final @Nullable Path saveFolder;

    /**
     * Creates a {@link MapFolders} instance.
     *
     * @param readFolders the map folders in search order
     * @param saveFolder  the folder received maps are saved to, or {@code null} for none (a save then fails)
     */
    public MapFolders(@NotNull List<Path> readFolders, @Nullable Path saveFolder) {
        this.readFolders = List.copyOf(readFolders);
        this.saveFolder  = saveFolder;
    }

    /**
     * @return the map folders in search order
     */
    public @NotNull List<Path> getReadFolders() {
        return this.readFolders;
    }

    /**
     * @return the folder received maps are saved to, or {@code null} for none
     */
    public @Nullable Path getSaveFolder() {
        return this.saveFolder;
    }


    /**
     * Finds a local copy of a map: the first file, searching the folders in order and in each folder its files before its subfolders, that the
     * match accepts. File names are not compared; a folder or file that cannot be read is skipped.
     *
     * @param match the match of the wanted map
     * @return the first matching file, or {@code null} if no folder holds one
     */
    public @Nullable Path findFile(@NotNull MapFileMatch match) {
        for (Path folder : this.readFolders) {
            if (!Files.isDirectory(folder)) {
                continue;
            }

            Path found = searchFolder(folder, match);

            if (found != null) {
                return found;
            }
        }

        return null;
    }

    /**
     * Returns the partial file a map being received is written to until it is complete: a file of the save folder, created if missing, named
     * by a key. A search never finds it ({@link #findFile}).
     *
     * @param key the key of the received map, for example its digest, which must make one name directly inside the folder
     * @return the absolute, normalized partial file, which may exist with the bytes received before
     * @throws IOException if there is no save folder, the key makes no single name inside it, or the folder cannot be created
     */
    public @NotNull Path getPartialFile(@NotNull String key) throws IOException {
        String fileName = PARTIAL_PREFIX + key + PARTIAL_SUFFIX;

        return this.requireSaveFolder(fileName).resolve(fileName);
    }


    /**
     * Deletes the stale partial files of the save folder: the ones that no run holds and that did not change for
     * {@value #STALE_PARTIAL_FILE_MILLIS} ms, such as the leftovers of a run that ended while it received a map. A file that cannot be checked
     * or deleted is skipped.
     *
     * @param nowMillis the current wall-clock time in milliseconds since the epoch, compared with the files' modification times
     * @return the number of deleted files; {@code 0} without a save folder or when the folder does not exist
     */
    public int deleteStalePartialFiles(long nowMillis) {
        Path folder = this.saveFolder;

        if (folder == null || !Files.isDirectory(folder)) {
            return 0;
        }

        long staleTime = nowMillis - STALE_PARTIAL_FILE_MILLIS;
        int deleted = 0;

        try (DirectoryStream<Path> children = Files.newDirectoryStream(folder)) {
            for (Path child : children) {
                if (!isPartialFile(child) || !Files.isRegularFile(child, LinkOption.NOFOLLOW_LINKS)) {
                    continue;
                }

                try {
                    if (Files.getLastModifiedTime(child).toMillis() < staleTime && deleteUnheldFile(child)) {
                        deleted++;
                        LOGGER.debug("MAP FOLDERS: the stale partial file {0} is deleted.", child);
                    }
                } catch (IOException exception) {
                    LOGGER.debug("MAP FOLDERS: the partial file {0} is skipped: {1}", child, exception.getMessage());
                }
            }
        } catch (IOException | RuntimeException exception) {
            LOGGER.debug("MAP FOLDERS: {0} skipped: {1}", folder, exception.getMessage());
        }

        return deleted;
    }


    /**
     * Saves a received map into the save folder, created if missing, under its file name, which must be one name directly inside the folder.
     * A file of that name and the same contents is taken as it is; a file of other contents is never replaced (another run or the host may
     * have it open), the map takes the next free name {@code "<stem> (<number>)<extension>"} instead. The bytes go to a temporary file of a
     * unique name first, which then takes the name only while the name is free; the temporary file never stays.
     *
     * @param fileName the received file name
     * @param contents the map file contents
     * @return the absolute, normalized file that holds the contents
     * @throws IOException if there is no save folder, the name is no single name inside it, writing fails, or every name holds another file
     */
    public @NotNull Path saveFile(@NotNull String fileName, byte @NotNull [] contents) throws IOException {
        Path folder = this.requireSaveFolder(fileName);
        Path partial = Files.createTempFile(folder, PARTIAL_PREFIX, PARTIAL_SUFFIX);

        try {
            Files.write(partial, contents);

            return placeFile(folder, fileName, partial);
        } finally {
            Files.deleteIfExists(partial);
        }
    }

    /**
     * Moves a received map file into the save folder, created if missing, under its file name, which must be one name directly inside the
     * folder, by the rules of {@link #saveFile}: a file of that name and the same contents is taken as it is and the received file is deleted, a
     * file of other contents is never replaced. A received file in the save folder, such as its partial file ({@link #getPartialFile}), takes
     * its name without being copied.
     *
     * @param fileName the received file name
     * @param file     the complete received file, which stays where it is if the move fails
     * @return the absolute, normalized file that holds the contents
     * @throws IOException if there is no save folder, the name is no single name inside it, moving fails, or every name holds another file
     */
    public @NotNull Path moveFile(@NotNull String fileName, @NotNull Path file) throws IOException {
        return placeFile(this.requireSaveFolder(fileName), fileName, file);
    }

    /**
     * Returns the save folder, created if missing, after checking that a file name is one name directly inside it.
     */
    private @NotNull Path requireSaveFolder(@NotNull String fileName) throws IOException {
        Path folder = this.saveFolder;

        if (folder == null) {
            throw Exceptions.newIOException("There is no folder to save the map {0} to.", fileName);
        }

        Path base = folder.toAbsolutePath().normalize();

        try {
            Path name = base.getFileSystem().getPath(fileName);

            if (name.isAbsolute() || name.getRoot() != null || name.getNameCount() != 1 || !base.equals(base.resolve(name).normalize().getParent())) {
                throw Exceptions.newIOException("The map file name {0} is not a name inside the save folder.", fileName);
            }
        } catch (InvalidPathException exception) {
            throw Exceptions.newIOException(exception, "Invalid map file name: {0}", fileName);
        }

        return Files.createDirectories(base);
    }
}
