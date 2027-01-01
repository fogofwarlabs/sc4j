package org.fogofwarlabs.sc4j.base.permission;

/**
 * Names what a {@link Permission} allows.
 */
public enum PermissionKind {
    /**
     * Reading a folder with everything in it.
     */
    READ_FOLDER,
    /**
     * Reading, writing and deleting in a folder with everything in it.
     */
    WRITE_FOLDER,
    /**
     * Reading one file.
     */
    READ_FILE,
    /**
     * Reading, writing and deleting one file.
     */
    WRITE_FILE,
    /**
     * Sockets of the mod's own, to any address.
     */
    NETWORK;

    /**
     * @return {@code true} if the kind names a folder, {@code false} otherwise
     */
    public boolean isFolder() {
        return this == READ_FOLDER || this == WRITE_FOLDER;
    }

    /**
     * @return {@code true} if the kind names a file, {@code false} otherwise
     */
    public boolean isFile() {
        return this == READ_FILE || this == WRITE_FILE;
    }

    /**
     * @return {@code true} if the kind allows writing, {@code false} otherwise
     */
    public boolean isWriting() {
        return this == WRITE_FOLDER || this == WRITE_FILE;
    }
}
