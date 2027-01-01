package org.fogofwarlabs.sc4j.install;

import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.jetbrains.annotations.NotNull;

/**
 * Holds one permission the user allowed a mod for always ({@link PermissionsFile}).
 */
public final class ModPermission {
    private final @NotNull String modId;
    private final @NotNull Permission permission;

    /**
     * Creates a {@link ModPermission} instance.
     *
     * @param modId      the mod id
     * @param permission the permission
     */
    public ModPermission(@NotNull String modId, @NotNull Permission permission) {
        this.modId      = modId;
        this.permission = permission;
    }

    /**
     * @return the mod id
     */
    public @NotNull String getModId() {
        return this.modId;
    }

    /**
     * @return the permission
     */
    public @NotNull Permission getPermission() {
        return this.permission;
    }
}
