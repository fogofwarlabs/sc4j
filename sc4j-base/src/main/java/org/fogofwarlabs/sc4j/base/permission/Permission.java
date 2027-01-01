package org.fogofwarlabs.sc4j.base.permission;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.io.LocalPathUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.Objects;

/**
 * Names one thing outside the mod's own folder that the user can allow a mod: a folder or a file to read or write, or the network. It is a name only;
 * creating it touches no disk and allows nothing. {@link Permissions} asks for it.
 * <p>
 * Writing includes reading, and a folder includes every file and folder in it ({@link #covers}). Two permissions are equal if they have the same kind
 * and the same place; the system decides whether two texts name the same place, so case does not matter on Windows.
 */
public final class Permission {
    private static final @NotNull Permission NETWORK = new Permission(PermissionKind.NETWORK, null);

    /**
     * Creates a {@link Permission} instance to read a folder with everything in it.
     *
     * @param location the absolute path of the folder, which need not exist
     * @return the created {@link Permission} instance
     * @throws IllegalArgumentException if the text is not an absolute path
     */
    public static @NotNull Permission ofReadFolder(@NotNull String location) {
        return of(PermissionKind.READ_FOLDER, location);
    }

    /**
     * Creates a {@link Permission} instance to read, write and delete in a folder with everything in it.
     *
     * @param location the absolute path of the folder, which need not exist
     * @return the created {@link Permission} instance
     * @throws IllegalArgumentException if the text is not an absolute path
     */
    public static @NotNull Permission ofWriteFolder(@NotNull String location) {
        return of(PermissionKind.WRITE_FOLDER, location);
    }

    /**
     * Creates a {@link Permission} instance to read one file.
     *
     * @param location the absolute path of the file, which need not exist
     * @return the created {@link Permission} instance
     * @throws IllegalArgumentException if the text is not an absolute path
     */
    public static @NotNull Permission ofReadFile(@NotNull String location) {
        return of(PermissionKind.READ_FILE, location);
    }

    /**
     * Creates a {@link Permission} instance to read, write and delete one file.
     *
     * @param location the absolute path of the file, which need not exist
     * @return the created {@link Permission} instance
     * @throws IllegalArgumentException if the text is not an absolute path
     */
    public static @NotNull Permission ofWriteFile(@NotNull String location) {
        return of(PermissionKind.WRITE_FILE, location);
    }

    /**
     * Returns the permission for sockets of the mod's own.
     *
     * @return the shared network permission
     */
    public static @NotNull Permission ofNetwork() {
        return NETWORK;
    }

    /**
     * Creates a {@link Permission} instance of a kind, as a file or a message names it.
     *
     * @param kind     the kind
     * @param location the absolute path of a folder or file, or {@code null} for {@link PermissionKind#NETWORK}
     * @return the {@link Permission} instance
     * @throws IllegalArgumentException if the location does not fit the kind or is not an absolute path
     */
    public static @NotNull Permission of(@NotNull PermissionKind kind, @Nullable String location) {
        if ((kind == PermissionKind.NETWORK) != (location == null)) {
            throw Exceptions.newIllegalArgumentException("The permission kind {0} does not fit the location {1}.", kind, location);
        }

        return location == null ? NETWORK : new Permission(kind, LocalPathUtils.parse(location));
    }


    private final @NotNull PermissionKind kind;
    private final @Nullable Path path;

    private Permission(@NotNull PermissionKind kind, @Nullable Path path) {
        this.kind = kind;
        this.path = path;
    }

    /**
     * @return the kind
     */
    public @NotNull PermissionKind getKind() {
        return this.kind;
    }

    /**
     * Finds the place of a folder or file permission.
     *
     * @return the absolute path of the folder or file, or {@code null} for the network
     */
    public @Nullable String findLocation() {
        return this.path == null ? null : this.path.toString();
    }

    /**
     * Finds the place of a folder or file permission for code of the engine.
     *
     * @return the absolute, normalized path of the folder or file, or {@code null} for the network
     */
    public @Nullable Path findPath() {
        return this.path;
    }


    /**
     * Checks whether this permission allows everything that another one allows. Compares the texts only.
     *
     * @param permission the other permission
     * @return {@code true} if the other one needs no answer of its own once this one is granted, {@code false} otherwise
     */
    public boolean covers(@NotNull Permission permission) {
        return (this.kind.isWriting() || !permission.kind.isWriting()) && this.contains(permission);
    }

    /**
     * Checks whether the refusal of this permission also refuses another one: one that lies in the same place and asks for at least as much.
     *
     * @param permission the other permission
     * @return {@code true} if the other one is refused with this one, {@code false} otherwise
     */
    boolean refuses(@NotNull Permission permission) {
        return (permission.kind.isWriting() || !this.kind.isWriting()) && this.contains(permission);
    }

    private boolean contains(@NotNull Permission permission) {
        if (this.path == null || permission.path == null) {
            return this.kind == permission.kind;
        }

        return this.kind.isFolder() ? permission.path.startsWith(this.path)
                                    : permission.kind.isFile() && permission.path.equals(this.path);
    }

    /**
     * Compares the kind and the place.
     *
     * @param object the object to compare
     * @return {@code true} if the object is a permission of the same kind for the same place, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object object) {
        return object instanceof Permission permission && this.kind == permission.kind && Objects.equals(this.path, permission.path);
    }

    /**
     * @return the hash code of the kind and the place
     */
    @Override
    public int hashCode() {
        return Objects.hash(this.kind, this.path);
    }

    /**
     * @return the kind and the location, for logs
     */
    @Override
    public @NotNull String toString() {
        return this.path == null ? this.kind.name() : this.kind + " " + this.path;
    }
}
