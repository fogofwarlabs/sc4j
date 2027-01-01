package org.fogofwarlabs.sc4j.base.file;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.io.AtomicFileUtils;
import org.fogofwarlabs.sc4j.base.io.LocalPathUtils;
import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.fogofwarlabs.sc4j.base.permission.PermissionDeniedException;
import org.fogofwarlabs.sc4j.base.permission.PermissionStore;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;

/**
 * Names a file on this computer, which need not exist. Creating the object touches no disk and asks nothing.
 * <p>
 * Every use of the disk checks the permission: a file in the mod's own folder needs none, one outside is asked for when it is undecided, and the call
 * waits for the answer. A file that came from a {@link LocalFolder} asks for that folder, not for itself. Every method that throws
 * {@link IOException} throws {@link PermissionDeniedException} for a missing permission. Any thread may use it.
 */
public final class LocalFile {
    /**
     * Creates a {@link LocalFile} instance of the engine, a tool or a test, which needs no permission.
     *
     * @param path the file
     * @return the created {@link LocalFile} instance
     */
    public static @NotNull LocalFile of(@NotNull Path path) {
        return new LocalFile(new LocalPlace(path.toAbsolutePath().normalize(), null, false, null));
    }

    /**
     * Creates a {@link LocalFile} instance that needs the permission of its file.
     *
     * @param path  the file
     * @param store the permissions of the run
     * @return the created {@link LocalFile} instance
     */
    public static @NotNull LocalFile of(@NotNull Path path, @NotNull PermissionStore store) {
        return new LocalFile(new LocalPlace(path.toAbsolutePath().normalize(), null, false, store));
    }

    /**
     * Refuses a folder, without following the path if it is a link.
     */
    private static void requireNoFolder(@NotNull Path path) throws IOException {
        if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
            throw Exceptions.newIOException("The path is a folder: {0}", path);
        }
    }


    private final @NotNull LocalPlace place;

    /**
     * Creates a {@link LocalFile} instance.
     *
     * @param place the place of the file
     */
    LocalFile(@NotNull LocalPlace place) {
        this.place = place;
    }

    /**
     * @return the file name, such as {@code lost-temple.scx}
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
     * Finds the folder of the file.
     *
     * @return the folder, or {@code null} for a file that did not come from a folder, such as a picked one
     */
    public @Nullable LocalFolder findFolder() {
        Path parent = this.place.getPath().getParent();

        return parent == null || !this.place.hasFolder() ? null : new LocalFolder(this.place.createEntry(parent, true));
    }

    /**
     * Checks whether the file is there. Asks as the other methods do; a file that may not be read counts as missing.
     *
     * @return {@code true} if it is an existing file that may be read, {@code false} otherwise
     */
    @OpenToMods("Checks the permission of the run.")
    public boolean exists() {
        Path path = this.place.findReadable();

        return path != null && Files.isRegularFile(path);
    }

    /**
     * @return the size in bytes
     * @throws IOException if the file is missing or may not be read
     */
    @OpenToMods("Checks the permission of the run.")
    public long getSize() throws IOException {
        return Files.size(this.place.resolve(false));
    }

    /**
     * @return the time of the last change
     * @throws IOException if the file is missing or may not be read
     */
    @OpenToMods("Checks the permission of the run.")
    public @NotNull Instant getModifiedTime() throws IOException {
        return Files.getLastModifiedTime(this.place.resolve(false)).toInstant();
    }


    /**
     * Opens the file to read it from the start.
     *
     * @return the stream, which the caller closes
     * @throws IOException if the file is missing or may not be read
     */
    @OpenToMods("Checks the permission of the run.")
    public @NotNull InputStream openInput() throws IOException {
        return Files.newInputStream(this.place.resolve(false));
    }

    /**
     * Opens the file to read it at any position. An interrupt of a reading thread does not close the channel.
     *
     * @return the channel, which cannot write and which the caller closes
     * @throws IOException if the file is missing or may not be read
     */
    @OpenToMods("Checks the permission of the run.")
    public @NotNull SeekableByteChannel openChannel() throws IOException {
        return new FileReadChannel(this.place.resolve(false));
    }

    /**
     * Reads the whole file.
     *
     * @return the file bytes
     * @throws IOException if the file is missing or may not be read
     */
    @OpenToMods("Checks the permission of the run.")
    public byte @NotNull [] readAllBytes() throws IOException {
        return Files.readAllBytes(this.place.resolve(false));
    }

    /**
     * Reads the whole file as UTF-8 text.
     *
     * @return the text
     * @throws IOException if the file is missing, may not be read or is no UTF-8 text
     */
    @OpenToMods("Checks the permission of the run.")
    public @NotNull String readText() throws IOException {
        return Files.readString(this.place.resolve(false), StandardCharsets.UTF_8);
    }

    /**
     * Writes the whole file, or leaves it as it was if the write fails. Creates the folders it needs.
     *
     * @param contents the file bytes
     * @throws IOException if the file cannot or may not be written
     */
    @OpenToMods("Checks the permission of the run.")
    public void write(byte @NotNull [] contents) throws IOException {
        AtomicFileUtils.write(this.place.resolve(true), contents);
    }

    /**
     * Writes the whole file as UTF-8 text, as {@link #write} does.
     *
     * @param text the text
     * @throws IOException if the file cannot or may not be written
     */
    public void writeText(@NotNull String text) throws IOException {
        this.write(text.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Writes the whole file if it does not exist yet, in one step. Creates the folders it needs; a write that fails leaves no file.
     *
     * @param contents the file bytes
     * @return {@code true} if the file was written, {@code false} if it exists
     * @throws IOException if the file cannot or may not be written
     */
    @OpenToMods("Checks the permission of the run.")
    public boolean writeNew(byte @NotNull [] contents) throws IOException {
        Path path = this.createParent();
        OutputStream output;

        try {
            output = Files.newOutputStream(path, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        } catch (FileAlreadyExistsException exception) {
            requireNoFolder(path);

            return false;
        }

        try (output) {
            output.write(contents);
        } catch (IOException exception) {
            Files.deleteIfExists(path);

            throw exception;
        }

        return true;
    }

    /**
     * Opens the file to write it anew. The old contents are gone at once.
     *
     * @return the stream, which the caller closes
     * @throws IOException if the file cannot or may not be written
     */
    @OpenToMods("Checks the permission of the run.")
    public @NotNull OutputStream openOutput() throws IOException {
        return Files.newOutputStream(this.createParent());
    }

    /**
     * Opens the file to write behind its end.
     *
     * @return the stream, which the caller closes
     * @throws IOException if the file cannot or may not be written
     */
    @OpenToMods("Checks the permission of the run.")
    public @NotNull OutputStream openAppend() throws IOException {
        return Files.newOutputStream(this.createParent(), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    /**
     * Copies the file over another one, whole or not at all. Reading this file and writing the target are asked for in one window.
     *
     * @param target the file to replace
     * @throws IOException if one of the two is a folder, this file cannot or may not be read, or the target cannot or may not be written
     */
    @OpenToMods("Checks the permission of the run.")
    public void copyTo(@NotNull LocalFile target) throws IOException {
        this.place.checkTransfer(target.place, false);

        Path source = this.place.resolve(false);

        requireNoFolder(source);

        AtomicFileUtils.copy(source, target.place.resolve(true));
    }

    /**
     * Moves the file over another one. Writing both is asked for in one window. A link is not moved, since it could lead elsewhere from its new
     * place.
     *
     * @param target the file to replace
     * @throws IOException if one of the two is a folder, this file is a link, or this file or the target cannot or may not be written
     */
    @OpenToMods("Checks the permission of the run.")
    public void moveTo(@NotNull LocalFile target) throws IOException {
        this.place.checkTransfer(target.place, true);

        Path source = this.place.resolveEntry();

        requireNoFolder(source);

        if (LocalPathUtils.isLink(source)) {
            throw Exceptions.newIOException("The path is a link: {0}", source);
        }

        Path replaced = target.createParent();

        requireNoFolder(replaced);

        Files.move(source, replaced, StandardCopyOption.REPLACE_EXISTING);
    }

    /**
     * Deletes the file. A link is deleted itself, not what it leads to.
     *
     * @return {@code true} if the file was deleted, {@code false} if it was missing
     * @throws IOException if the file is a folder, or cannot or may not be deleted
     */
    @OpenToMods("Checks the permission of the run.")
    public boolean delete() throws IOException {
        Path path = this.place.resolveEntry();

        requireNoFolder(path);

        return Files.deleteIfExists(path);
    }

    /**
     * Finds the checked real path for code of the engine that needs one, such as a native library.
     *
     * @param writing whether the engine writes the file
     * @return the path without links
     * @throws IOException if the permission is missing or a link leads nowhere
     */
    public @NotNull Path resolvePath(boolean writing) throws IOException {
        return this.place.resolve(writing);
    }

    private @NotNull Path createParent() throws IOException {
        Path path = this.place.resolve(true);
        Path parent = path.getParent();

        if (parent != null) {
            Files.createDirectories(parent);
        }

        return path;
    }


    /**
     * Compares the locations as the system does.
     *
     * @param object the object to compare
     * @return {@code true} if the object is a file with the same location, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object object) {
        return object instanceof LocalFile file && this.place.getPath().equals(file.place.getPath());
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
