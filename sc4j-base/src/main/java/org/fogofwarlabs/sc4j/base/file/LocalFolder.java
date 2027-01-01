package org.fogofwarlabs.sc4j.base.file;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.io.LocalPathUtils;
import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.fogofwarlabs.sc4j.base.permission.PermissionStore;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Names a folder on this computer, which need not exist, and gives the files and folders in it. Creating the object touches no disk and asks nothing.
 * <p>
 * The permission is the one of the folder that was named first: files and subfolders reached from it ask for that folder. The rules are those of
 * {@link LocalFile}.
 */
public final class LocalFolder {
    /**
     * Creates a {@link LocalFolder} instance of the engine, a tool or a test, which needs no permission.
     *
     * @param path the folder
     * @return the created {@link LocalFolder} instance
     */
    public static @NotNull LocalFolder of(@NotNull Path path) {
        Path folder = path.toAbsolutePath().normalize();

        return new LocalFolder(new LocalPlace(folder, folder, true, null));
    }

    /**
     * Creates a {@link LocalFolder} instance that needs the permission of its folder.
     *
     * @param path  the folder
     * @param store the permissions of the run
     * @return the created {@link LocalFolder} instance
     */
    public static @NotNull LocalFolder of(@NotNull Path path, @NotNull PermissionStore store) {
        Path folder = path.toAbsolutePath().normalize();

        return new LocalFolder(new LocalPlace(folder, folder, true, store));
    }

    private static void deleteTree(@NotNull Path path) throws IOException {
        if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS) && !LocalPathUtils.isLink(path)) {
            try (DirectoryStream<Path> entries = Files.newDirectoryStream(path)) {
                for (Path entry : entries) {
                    deleteTree(entry);
                }
            } catch (DirectoryIteratorException exception) {
                throw exception.getCause();
            }
        }

        Files.delete(path);
    }


    private final @NotNull LocalPlace place;

    /**
     * Creates a {@link LocalFolder} instance.
     *
     * @param place the place of the folder
     */
    LocalFolder(@NotNull LocalPlace place) {
        this.place = place;
    }

    /**
     * @return the folder name, or the location of a whole drive
     */
    public @NotNull String getName() {
        Path name = this.place.getPath().getFileName();

        return name == null ? this.getLocation() : name.toString();
    }

    /**
     * @return the absolute path as text, to show, to save or to name a permission with
     */
    public @NotNull String getLocation() {
        return this.place.getPath().toString();
    }

    /**
     * Checks whether the folder is there. Asks as the other methods do; a folder that may not be read counts as missing.
     *
     * @return {@code true} if it is an existing folder that may be read, {@code false} otherwise
     */
    @OpenToMods("Checks the permission of the run.")
    public boolean exists() {
        Path path = this.place.findReadable();

        return path != null && Files.isDirectory(path);
    }

    /**
     * Returns a file in the folder or below it, which need not exist.
     *
     * @param path the relative path, or an absolute path inside the folder
     * @return the file
     * @throws IllegalArgumentException if the text does not name a file inside the folder
     */
    public @NotNull LocalFile getFile(@NotNull String path) {
        return new LocalFile(this.place.createEntry(LocalPathUtils.resolveInside(this.place.getPath(), path), false));
    }

    /**
     * Finds an existing file in the folder or below it, for a text that comes from a saved file or from the user.
     *
     * @param path the relative path, or an absolute path inside the folder
     * @return the file, or {@code null} if the text names no existing file inside the folder that may be read
     */
    public @Nullable LocalFile findFile(@NotNull String path) {
        try {
            LocalFile file = this.getFile(path);

            return file.exists() ? file : null;
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    /**
     * Returns a folder in the folder or below it, which need not exist.
     *
     * @param path the relative path, or an absolute path inside the folder
     * @return the folder
     * @throws IllegalArgumentException if the text does not name a folder inside the folder
     */
    public @NotNull LocalFolder getFolder(@NotNull String path) {
        return new LocalFolder(this.place.createEntry(LocalPathUtils.resolveInside(this.place.getPath(), path), true));
    }

    /**
     * Finds an existing folder in the folder or below it, for a text that comes from a saved file or from the user.
     *
     * @param path the relative path, or an absolute path inside the folder
     * @return the folder, or {@code null} if the text names no existing folder inside the folder that may be read
     */
    public @Nullable LocalFolder findFolder(@NotNull String path) {
        try {
            LocalFolder folder = this.getFolder(path);

            return folder.exists() ? folder : null;
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    /**
     * Finds the path of a file relative to the folder, from the locations alone.
     *
     * @param file the file
     * @return the relative path with {@code /}, or {@code null} if the file does not lie inside the folder
     */
    public @Nullable String findRelativePath(@NotNull LocalFile file) {
        String path = this.findRelativePath(Path.of(file.getLocation()));

        return path == null || path.isEmpty() ? null : path;
    }

    /**
     * Finds the path of a folder relative to this one, from the locations alone.
     *
     * @param folder the folder
     * @return the relative path with {@code /}, empty for this folder itself, or {@code null} if the folder does not lie inside this one
     */
    public @Nullable String findRelativePath(@NotNull LocalFolder folder) {
        return this.findRelativePath(folder.place.getPath());
    }

    private @Nullable String findRelativePath(@NotNull Path path) {
        Path folder = this.place.getPath();

        return path.startsWith(folder) ? folder.relativize(path).toString().replace('\\', '/') : null;
    }

    /**
     * Returns the first file name that is still free: the name itself, else {@code name-2}, {@code name-3} and so on before the extension.
     *
     * @param path the relative path wanted
     * @return the file, which does not exist
     * @throws IOException              if the folder may not be read
     * @throws IllegalArgumentException if the text does not name a file inside the folder
     */
    @OpenToMods("Checks the permission of the run.")
    public @NotNull LocalFile getFreeFile(@NotNull String path) throws IOException {
        LocalFile file = this.getFile(path);
        String name = file.getName();
        Path parent = Path.of(file.getLocation()).getParent();
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        String extension = dot > 0 ? name.substring(dot) : "";

        for (int number = 2; Files.exists(file.resolvePath(false), LinkOption.NOFOLLOW_LINKS); number++) {
            file = this.getFile(parent.resolve(stem + "-" + number + extension).toString());
        }

        return file;
    }


    /**
     * Returns the files directly in the folder. A link to a file outside is listed only if that file is granted; no question is asked for it.
     *
     * @return the files, in no fixed order
     * @throws IOException if the folder is missing or may not be read
     */
    @OpenToMods("Checks the permission of the run.")
    public @NotNull List<@NotNull LocalFile> getFiles() throws IOException {
        return this.readEntries(false, LocalFile::new);
    }

    /**
     * Returns the folders directly in the folder. A link to a folder outside is listed only if that folder is granted; no question is asked for it.
     *
     * @return the folders, in no fixed order
     * @throws IOException if the folder is missing or may not be read
     */
    @OpenToMods("Checks the permission of the run.")
    public @NotNull List<@NotNull LocalFolder> getFolders() throws IOException {
        return this.readEntries(true, LocalFolder::new);
    }

    private <T> @NotNull List<@NotNull T> readEntries(boolean folder, @NotNull Function<@NotNull LocalPlace, @NotNull T> factory) throws IOException {
        List<T> listed = new ArrayList<>();

        try (DirectoryStream<Path> entries = Files.newDirectoryStream(this.place.resolve(false))) {
            for (Path entry : entries) {
                // The entry keeps the location the folder was named with, not the real one.
                LocalPlace entryPlace = this.place.createEntry(this.place.getPath().resolve(entry.getFileName()), folder);

                if (entryPlace.isListed(entry)) {
                    listed.add(factory.apply(entryPlace));
                }
            }
        } catch (DirectoryIteratorException exception) {
            throw exception.getCause();
        }

        return listed;
    }

    /**
     * Returns the files in the folder and its subfolders. Does not enter a subfolder that is a link.
     *
     * @return the files, in no fixed order
     * @throws IOException if the folder is missing or may not be read
     */
    @OpenToMods("Checks the permission of the run.")
    public @NotNull List<@NotNull LocalFile> getAllFiles() throws IOException {
        List<LocalFile> files = new ArrayList<>(this.getFiles());

        for (LocalFolder folder : this.getFolders()) {
            if (!LocalPathUtils.isLink(folder.place.getPath())) {
                files.addAll(folder.getAllFiles());
            }
        }

        return files;
    }

    /**
     * Creates the folder and those above it that are missing.
     *
     * @throws IOException if the folder cannot or may not be created
     */
    @OpenToMods("Checks the permission of the run.")
    public void create() throws IOException {
        Files.createDirectories(this.place.resolve(true));
    }

    /**
     * Deletes the folder if it is empty. A link is deleted itself, not what it leads to.
     *
     * @return {@code true} if the folder was deleted, {@code false} if it was missing
     * @throws IOException if the folder is not empty, is a file or the mod's own folder, or cannot or may not be deleted
     */
    @OpenToMods("Checks the permission of the run.")
    public boolean delete() throws IOException {
        Path path = this.findDeletable();

        if (path == null) {
            return false;
        }

        Files.delete(path);

        return true;
    }

    /**
     * Deletes the folder with everything in it. A link is deleted itself, not what it leads to.
     *
     * @return {@code true} if the folder was deleted, {@code false} if it was missing
     * @throws IOException if the folder is a file or the mod's own folder, or cannot or may not be deleted
     */
    @OpenToMods("Checks the permission of the run.")
    public boolean deleteTree() throws IOException {
        Path path = this.findDeletable();

        if (path == null) {
            return false;
        }

        deleteTree(path);

        return true;
    }

    /**
     * Finds the path of the folder to delete, or {@code null} if it is missing.
     */
    private @Nullable Path findDeletable() throws IOException {
        if (this.place.isOwnFolder()) {
            throw Exceptions.newIOException("The mod's own folder cannot be deleted, only what lies in it: {0}", this.getLocation());
        }

        Path path = this.place.resolveEntry();

        if (Files.notExists(path, LinkOption.NOFOLLOW_LINKS)) {
            return null;
        }

        if (!Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS) && !LocalPathUtils.isLink(path)) {
            throw Exceptions.newIOException("The path is a file: {0}", path);
        }

        return path;
    }

    /**
     * Finds the checked real path for code of the engine that needs one.
     *
     * @param writing whether the engine writes in the folder
     * @return the path without links
     * @throws IOException if the permission is missing or a link leads nowhere
     */
    public @NotNull Path resolvePath(boolean writing) throws IOException {
        return this.place.resolve(writing);
    }


    /**
     * Compares the locations as the system does.
     *
     * @param object the object to compare
     * @return {@code true} if the object is a folder with the same location, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object object) {
        return object instanceof LocalFolder folder && this.place.getPath().equals(folder.place.getPath());
    }

    /**
     * @return the hash code of the location
     */
    @Override
    public int hashCode() {
        return this.place.getPath().hashCode();
    }

    /**
     * @return the location
     */
    @Override
    public @NotNull String toString() {
        return this.getLocation();
    }
}
