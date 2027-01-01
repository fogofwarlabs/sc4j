package org.fogofwarlabs.sc4j.base.prompt;

import org.fogofwarlabs.sc4j.base.permission.PermissionKind;
import org.jetbrains.annotations.NotNull;

/**
 * Lists what a file window picks and the permission the pick gives.
 */
public enum FileChoiceKind {
    /**
     * One file to read.
     */
    FILE(PermissionKind.READ_FILE),
    /**
     * Any number of files to read.
     */
    FILES(PermissionKind.READ_FILE),
    /**
     * One folder to read with everything in it.
     */
    FOLDER(PermissionKind.READ_FOLDER),
    /**
     * The name of one file to write.
     */
    SAVE_FILE(PermissionKind.WRITE_FILE);

    private final @NotNull PermissionKind permissionKind;

    /**
     * Creates a {@link FileChoiceKind} instance.
     *
     * @param permissionKind the kind of permission a pick gives
     */
    FileChoiceKind(@NotNull PermissionKind permissionKind) {
        this.permissionKind = permissionKind;
    }

    /**
     * @return the kind of permission a pick gives
     */
    public @NotNull PermissionKind getPermissionKind() {
        return this.permissionKind;
    }
}
