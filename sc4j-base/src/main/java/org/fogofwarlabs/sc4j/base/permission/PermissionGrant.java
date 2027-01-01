package org.fogofwarlabs.sc4j.base.permission;

import org.fogofwarlabs.sc4j.base.io.LocalPathUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Holds one granted permission and the place on the disk that it leads to, found when it is first needed: the granted folder itself may be a link or
 * have a short name.
 */
final class PermissionGrant {
    private final @NotNull Permission permission;

    private volatile @Nullable Permission realPermission;

    /**
     * Creates a {@link PermissionGrant} instance.
     *
     * @param permission the granted permission
     */
    PermissionGrant(@NotNull Permission permission) {
        this.permission = permission;

        this.realPermission = null;
    }

    /**
     * @return the granted permission
     */
    @NotNull Permission getPermission() {
        return this.permission;
    }

    /**
     * Checks whether the place that the granted permission leads to covers a permission. Reads the disk at the granted place only.
     *
     * @param permission the permission of a real place
     * @return {@code true} if it is covered, {@code false} otherwise
     */
    boolean coversReal(@NotNull Permission permission) {
        Permission real = this.realPermission;
        Path path = this.permission.findPath();

        if (real == null && path != null) {
            try {
                Path realPath = LocalPathUtils.resolveRealPath(path);

                real = Permission.of(this.permission.getKind(), realPath.toString());

                // The place of a folder that does not exist yet can still change.
                if (Files.exists(realPath)) {
                    this.realPermission = real;
                }
            } catch (IOException exception) {
                return false;
            }
        }

        return real != null && real.covers(permission);
    }
}
