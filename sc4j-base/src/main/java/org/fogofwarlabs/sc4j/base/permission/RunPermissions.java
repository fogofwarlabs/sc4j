package org.fogofwarlabs.sc4j.base.permission;

import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Hands a mod the questions of a {@link PermissionStore} without its grants.
 */
final class RunPermissions implements Permissions {
    private final @NotNull PermissionStore store;

    /**
     * Creates a {@link RunPermissions} instance.
     *
     * @param store the permissions of the run
     */
    RunPermissions(@NotNull PermissionStore store) {
        this.store = store;
    }

    /**
     * Returns what is decided about a permission. Never asks the user and never touches the disk.
     *
     * @param permission the permission
     * @return the status
     */
    @Override
    public @NotNull PermissionStatus getStatus(@NotNull Permission permission) {
        return this.store.getStatus(permission);
    }

    /**
     * Asks the user for the permissions that are still undecided, all in one window, each to allow or refuse. Without an undecided one no window
     * opens. The call never waits, so any thread may make it.
     *
     * @param permissions the permissions
     * @return the future of {@link PermissionStatus#GRANTED} if every permission is granted, otherwise of {@link PermissionStatus#DENIED}, completed
     *         on a worker thread or at once; {@link #getStatus} then tells each one
     */
    @Override
    public @NotNull CompletableFuture<@NotNull PermissionStatus> request(@NotNull Permission @NotNull ... permissions) {
        return this.store.request(List.of(permissions));
    }
}
