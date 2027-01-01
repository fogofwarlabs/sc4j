package org.fogofwarlabs.sc4j.base.file;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.io.LocalPathUtils;
import org.fogofwarlabs.sc4j.base.permission.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;

/**
 * Holds the place of a {@link LocalFile} or {@link LocalFolder} and turns it into a path to open: first the permission of the text, then the links,
 * then the permission of the real place if a link leads elsewhere. It keeps no answer; every use goes through it again.
 */
final class LocalPlace {
    /**
     * Finds the real folder that the last folder link of a path leads to, so the user is asked once for it and not for each file.
     */
    private static @Nullable Path findLinkedFolder(@NotNull Path path) throws IOException {
        Path current = path;

        while (current != null) {
            if (Files.exists(current, LinkOption.NOFOLLOW_LINKS) && LocalPathUtils.isLink(current) && Files.isDirectory(current)) {
                return current.toRealPath();
            }

            current = current.getParent();
        }

        return null;
    }

    private static @NotNull Permission createPermission(boolean folder, boolean writing, @NotNull Path path) {
        PermissionKind kind = folder ? writing ? PermissionKind.WRITE_FOLDER : PermissionKind.READ_FOLDER
                                     : writing ? PermissionKind.WRITE_FILE : PermissionKind.READ_FILE;

        return Permission.of(kind, path.toString());
    }


    private final @NotNull Path path;
    private final @Nullable Path topFolder;
    private final boolean folder;
    private final @Nullable PermissionStore store;

    /**
     * Creates a {@link LocalPlace} instance.
     *
     * @param path      the absolute, normalized path
     * @param topFolder the folder object that the place was first reached from, whose permission is asked for, or {@code null} for a file of its own
     * @param folder    whether the place is a folder
     * @param store     the permissions of the run, or {@code null} for a place of the engine that needs none
     */
    LocalPlace(@NotNull Path path, @Nullable Path topFolder, boolean folder, @Nullable PermissionStore store) {
        this.path      = path;
        this.topFolder = topFolder;
        this.folder    = folder;
        this.store     = store;
    }

    /**
     * @return the absolute, normalized path
     */
    @NotNull Path getPath() {
        return this.path;
    }

    /**
     * @return {@code true} if the place was reached from a folder object, {@code false} for a file of its own
     */
    boolean hasFolder() {
        return this.topFolder != null;
    }

    /**
     * @return {@code true} if the place is the mod's own folder itself, {@code false} otherwise
     */
    boolean isOwnFolder() {
        return this.store != null && this.path.equals(this.store.getOwnFolder());
    }


    /**
     * Creates the place of an entry of this folder.
     *
     * @param entry  the absolute, normalized path of the entry
     * @param folder whether the entry is a folder
     * @return the created {@link LocalPlace} instance
     */
    @NotNull LocalPlace createEntry(@NotNull Path entry, boolean folder) {
        return new LocalPlace(entry, this.topFolder, folder, this.store);
    }

    /**
     * Checks the permission of the text and nothing else, so an answer is there before the disk is touched.
     *
     * @param writing whether the use writes
     * @throws PermissionDeniedException if the permission is missing
     */
    void check(boolean writing) throws PermissionDeniedException {
        if (this.store != null) {
            this.store.check(this.createAsked(writing));
        }
    }

    /**
     * Checks the permission to copy or move this place to another one, asked for in one window.
     *
     * @param target the place to write
     * @param moving whether this place is written too
     * @throws PermissionDeniedException if a permission is missing
     */
    void checkTransfer(@NotNull LocalPlace target, boolean moving) throws PermissionDeniedException {
        if (this.store != null && this.store == target.store) {
            this.store.check(this.createAsked(moving), target.createAsked(true));
        } else {
            this.check(moving);
            target.check(true);
        }
    }

    /**
     * Finds the path to open, with every link followed.
     *
     * @param writing whether the use writes
     * @return the path without links
     * @throws PermissionDeniedException if a permission is missing
     * @throws IOException               if a link leads nowhere or the disk cannot be read
     */
    @NotNull Path resolve(boolean writing) throws IOException {
        this.check(writing);

        Path real = LocalPathUtils.resolveRealPath(this.path);

        this.checkReal(real, this.path, writing);

        return real;
    }

    /**
     * Finds the path of the entry itself, to delete or move it: the links before it are followed, the entry is not.
     *
     * @return the path of the entry
     * @throws PermissionDeniedException if a permission is missing
     * @throws IOException               if the place is a whole drive, a link leads nowhere or the disk cannot be read
     */
    @NotNull Path resolveEntry() throws IOException {
        this.check(true);

        Path parent = this.path.getParent();

        if (parent == null) {
            throw Exceptions.newIOException("The path is a whole drive: {0}", this.path);
        }

        Path real = LocalPathUtils.resolveRealPath(parent).resolve(this.path.getFileName());

        this.checkReal(real, parent, true);

        return real;
    }

    /**
     * Finds the path to look at, for a question that has an answer without permission too.
     *
     * @return the path without links, or {@code null} if the place cannot be reached or may not be read
     */
    @Nullable Path findReadable() {
        try {
            return this.resolve(false);
        } catch (IOException exception) {
            return null;
        }
    }

    /**
     * Checks whether a listing shows this place, the entry of a folder, without asking and without following a link to a place that is not granted.
     *
     * @param entry the path of the entry in the listed folder, itself not followed
     * @return {@code true} if the entry is a file or folder as this place says, {@code false} for the other kind, for a link that is left out, for an
     *         entry that was deleted meanwhile and for one whose name no path text can hold
     * @throws IOException if the entry cannot be read
     */
    boolean isListed(@NotNull Path entry) throws IOException {
        if (!LocalPathUtils.isFileName(entry.getFileName().toString())) {
            return false;
        }

        BasicFileAttributes attributes;

        try {
            attributes = Files.readAttributes(entry, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        } catch (NoSuchFileException exception) {
            return false;
        }

        if (!LocalPathUtils.isLink(attributes)) {
            return this.folder ? attributes.isDirectory() : attributes.isRegularFile();
        }

        Path target = LocalPathUtils.findLinkTarget(entry);

        if (target == null || this.store != null && !this.store.isRealGranted(createPermission(this.folder, false, target))) {
            return false;
        }

        return this.folder ? Files.isDirectory(target) : Files.isRegularFile(target);
    }

    /**
     * Creates the permission to name to the user: the top folder's, unless the place itself already has an answer, such as a picked file.
     */
    private @NotNull Permission createAsked(boolean writing) {
        Permission own = createPermission(this.folder, writing, this.path);

        if (this.topFolder == null || this.store == null || this.store.getStatus(own) == PermissionStatus.GRANTED) {
            return own;
        }

        return createPermission(true, writing, this.topFolder);
    }

    private void checkReal(@NotNull Path real, @NotNull Path followed, boolean writing) throws IOException {
        Permission needed = createPermission(this.folder, writing, real);

        if (this.store == null || this.store.isRealGranted(needed)) {
            return;
        }

        Path linked = findLinkedFolder(followed);

        this.store.checkReal(needed, linked != null && real.startsWith(linked) ? createPermission(true, writing, linked) : needed);
    }
}
