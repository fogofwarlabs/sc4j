package org.fogofwarlabs.sc4j.engine.map.storage;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.base.io.LocalPathUtils;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.*;
import java.util.List;
import java.util.UUID;

/**
 * Holds the map folders of a mod: the ordered folders maps are searched in and the folder received maps are saved to.
 * <p>
 * A search ({@link #findFile}) takes the first file that a {@link MapFileMatch} accepts, in folder order and in each folder its files before
 * its subfolders; file names are not compared. A save ({@link #saveFile}, {@link #moveFile}) never replaces another file: it takes the first of
 * the received name and the numbered names ({@code "<stem> (2)<extension>"} and up) that is free or holds the same contents. Partial
 * files of the save folder ({@code map-*.part}, {@link #getPartialFile}) are never found; one that no run holds and that did not change for
 * {@value #STALE_PARTIAL_FILE_MILLIS} ms is stale ({@link #deleteStalePartialFiles}).
 */
public final class MapFolders {
    /**
     * The subfolder of the first map folder that received maps are saved to.
     */
    public static final @NotNull String DOWNLOAD_FOLDER = "downloads";
    /**
     * The time after its last change from which a partial file that no run holds is stale, in milliseconds.
     */
    public static final long STALE_PARTIAL_FILE_MILLIS = 3_600_000L;

    private static final @NotNull Logger LOGGER = Logger.of(MapFolders.class);

    /**
     * The most names a save tries: the received name, then numbered names up to this number.
     */
    private static final int SAVE_NAME_LIMIT = 99;
    /**
     * The first number of a numbered save name.
     */
    private static final int FIRST_NAME_NUMBER = 2;
    /**
     * The prefix and suffix of a partial file: a save's temporary file or a map being received.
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
    public static @NotNull MapFolders of(@NotNull List<@NotNull LocalFolder> readFolders, @NotNull String saveSubfolder) {
        return new MapFolders(readFolders, readFolders.isEmpty() ? null : readFolders.getFirst().getFolder(saveSubfolder));
    }


    /**
     * Searches one folder: its files in listing order, then its subfolders the same way. A folder that cannot be read is skipped.
     */
    private static @Nullable LocalFile searchFolder(@NotNull LocalFolder folder, @NotNull MapFileMatch match) {
        List<LocalFile> files;
        List<LocalFolder> folders;

        try {
            files   = folder.getFiles();
            folders = folder.getFolders();
        } catch (IOException | RuntimeException exception) {
            LOGGER.debug("MAP SEARCH: {0} skipped: {1}", folder, exception.getMessage());

            return null;
        }

        for (LocalFile file : files) {
            if (!isPartialFile(file) && isMatchingFile(file, match)) {
                return file;
            }
        }

        for (LocalFolder subfolder : folders) {
            LocalFile found = isLink(subfolder) ? null : searchFolder(subfolder, match);

            if (found != null) {
                return found;
            }
        }

        return null;
    }

    /**
     * Checks whether a folder is a symbolic link or a junction, which a search does not enter; one that cannot be read counts as a link.
     */
    private static boolean isLink(@NotNull LocalFolder folder) {
        try {
            return LocalPathUtils.isLink(Path.of(folder.getLocation()));
        } catch (IOException exception) {
            return true;
        }
    }

    /**
     * Checks a file with a match; a file that cannot be read does not match.
     */
    private static boolean isMatchingFile(@NotNull LocalFile file, @NotNull MapFileMatch match) {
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
    private static boolean isPartialFile(@NotNull LocalFile file) {
        String name = file.getName();

        return name.startsWith(PARTIAL_PREFIX) && name.endsWith(PARTIAL_SUFFIX);
    }

    /**
     * Deletes a partial file under its lock unless a run holds it.
     *
     * @return {@code true} if the file was deleted, {@code false} if a run holds it
     */
    private static boolean deleteUnheldFile(@NotNull LocalFile file) throws IOException {
        try (FileChannel channel = FileChannel.open(file.resolvePath(true), StandardOpenOption.WRITE)) {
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

            file.delete();

            return true;
        }
    }

    /**
     * Checks whether two files hold the same contents; a file that cannot be read does not.
     */
    private static boolean hasSameContents(@NotNull LocalFile file, @NotNull LocalFile other) {
        try {
            return file.getSize() == other.getSize() && Files.mismatch(file.resolvePath(false), other.resolvePath(false)) < 0L;
        } catch (IOException exception) {
            return false;
        }
    }

    /**
     * Returns a save name: the received name for number {@code 1}, else {@code "<stem> (<number>)<extension>"}.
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
    private static @NotNull LocalFile placeFile(@NotNull LocalFolder folder, @NotNull String fileName, @NotNull LocalFile file) throws IOException {
        for (int number = 1; number <= SAVE_NAME_LIMIT; number++) {
            LocalFile target = folder.getFile(getSaveName(fileName, number));
            Path path = target.resolvePath(true);

            if (Files.notExists(path, LinkOption.NOFOLLOW_LINKS)) {
                try {
                    Files.move(file.resolvePath(true), path);

                    return target;
                } catch (FileAlreadyExistsException exception) {
                    // Another run took the name: its file is checked as any other.
                }
            }

            if (hasSameContents(target, file)) {
                file.delete();

                return target;
            }
        }

        throw Exceptions.newIOException("Every name of the map file {0} holds another file.", fileName);
    }


    private final @NotNull List<@NotNull LocalFolder> readFolders;
    private final @Nullable LocalFolder saveFolder;

    /**
     * Creates a {@link MapFolders} instance.
     *
     * @param readFolders the map folders in search order
     * @param saveFolder  the folder received maps are saved to, or {@code null} for none
     */
    public MapFolders(@NotNull List<@NotNull LocalFolder> readFolders, @Nullable LocalFolder saveFolder) {
        this.readFolders = List.copyOf(readFolders);
        this.saveFolder  = saveFolder;
    }

    /**
     * @return the map folders in search order
     */
    public @NotNull List<@NotNull LocalFolder> getReadFolders() {
        return this.readFolders;
    }

    /**
     * @return the folder received maps are saved to, or {@code null} for none
     */
    public @Nullable LocalFolder findSaveFolder() {
        return this.saveFolder;
    }


    /**
     * Finds the first file that a match accepts, in search order. A folder or file that cannot be read is skipped.
     *
     * @param match the match of the wanted map
     * @return the first matching file, or {@code null} if no folder holds one
     */
    @OpenToMods("Uses LocalFile of the run.")
    public @Nullable LocalFile findFile(@NotNull MapFileMatch match) {
        for (LocalFolder folder : this.readFolders) {
            LocalFile found = folder.exists() ? searchFolder(folder, match) : null;

            if (found != null) {
                return found;
            }
        }

        return null;
    }

    /**
     * Returns the partial file of the save folder that a map being received is written to, named by a key. The save folder is created if
     * missing.
     *
     * @param key the key of the received map, such as its digest; must make one name directly inside the folder
     * @return the partial file, which may already hold received bytes
     * @throws IOException if there is no save folder, the key makes no single name inside it, or the folder cannot be created
     */
    public @NotNull LocalFile getPartialFile(@NotNull String key) throws IOException {
        String fileName = PARTIAL_PREFIX + key + PARTIAL_SUFFIX;

        return this.requireSaveFolder(fileName).getFile(fileName);
    }


    /**
     * Deletes the partial files of the save folder that no run holds and that did not change for {@value #STALE_PARTIAL_FILE_MILLIS} ms. A file
     * that cannot be checked or deleted is skipped.
     *
     * @param nowMillis the current wall-clock time in milliseconds since the epoch
     * @return the number of deleted files; {@code 0} without a save folder or when the folder does not exist
     */
    @OpenToMods("Uses LocalFile of the run.")
    public int deleteStalePartialFiles(long nowMillis) {
        LocalFolder folder = this.saveFolder;

        if (folder == null || !folder.exists()) {
            return 0;
        }

        long staleMillis = nowMillis - STALE_PARTIAL_FILE_MILLIS;
        int deleted = 0;

        try {
            for (LocalFile file : folder.getFiles()) {
                if (!isPartialFile(file)) {
                    continue;
                }

                try {
                    if (file.getModifiedTime().toEpochMilli() < staleMillis && deleteUnheldFile(file)) {
                        deleted++;
                        LOGGER.debug("MAP FOLDERS: the stale partial file {0} is deleted.", file);
                    }
                } catch (IOException exception) {
                    LOGGER.debug("MAP FOLDERS: the partial file {0} is skipped: {1}", file, exception.getMessage());
                }
            }
        } catch (IOException | RuntimeException exception) {
            LOGGER.debug("MAP FOLDERS: {0} skipped: {1}", folder, exception.getMessage());
        }

        return deleted;
    }


    /**
     * Saves a received map into the save folder, created if missing, under its file name, which must be one name directly inside the folder.
     * The map takes the first of the received name and the numbered names {@code "<stem> (<number>)<extension>"} that is free or holds the
     * same contents; a file of other contents is never replaced. The bytes are written to a temporary file first, which is always removed.
     *
     * @param fileName the received file name
     * @param contents the map file contents
     * @return the file that holds the contents
     * @throws IOException if there is no save folder, the name is no single name inside it, writing fails, or every name holds another file
     */
    @OpenToMods("Uses LocalFile of the run.")
    public @NotNull LocalFile saveFile(@NotNull String fileName, byte @NotNull [] contents) throws IOException {
        LocalFolder folder = this.requireSaveFolder(fileName);
        LocalFile partial = folder.getFile(PARTIAL_PREFIX + UUID.randomUUID() + PARTIAL_SUFFIX);

        try {
            partial.write(contents);

            return placeFile(folder, fileName, partial);
        } finally {
            partial.delete();
        }
    }

    /**
     * Moves a received map file into the save folder by the naming rules of {@link #saveFile}. If a file of the same contents is reused, the
     * received file is deleted.
     *
     * @param fileName the received file name
     * @param file     the complete received file, which stays where it is if the move fails
     * @return the file that holds the contents
     * @throws IOException if there is no save folder, the name is no single name inside it, moving fails, or every name holds another file
     */
    @OpenToMods("Uses LocalFile of the run.")
    public @NotNull LocalFile moveFile(@NotNull String fileName, @NotNull LocalFile file) throws IOException {
        return placeFile(this.requireSaveFolder(fileName), fileName, file);
    }

    /**
     * Returns the save folder, created if missing, after checking that a file name is one name directly inside it.
     */
    private @NotNull LocalFolder requireSaveFolder(@NotNull String fileName) throws IOException {
        LocalFolder folder = this.saveFolder;

        if (folder == null) {
            throw Exceptions.newIOException("There is no folder to save the map {0} to.", fileName);
        }

        try {
            LocalFile file = folder.getFile(fileName);

            if (!file.getName().equals(fileName) || !folder.equals(file.findFolder())) {
                throw Exceptions.newIOException("The map file name {0} is not a name inside the save folder.", fileName);
            }
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "Invalid map file name: {0}", fileName);
        }

        folder.create();

        return folder;
    }
}
