package org.fogofwarlabs.sc4j.base.permission;

import org.jetbrains.annotations.NotNull;

import java.util.concurrent.CompletableFuture;

/**
 * Asks the user for permissions and reports what was decided, nothing else: files and sockets come from their own API, which checks the permission by
 * itself and asks when it is undecided. A mod calls this one to ask ahead, for example in a menu instead of during a game, or to decide what it
 * offers.
 */
public interface Permissions {
    /**
     * Returns what is decided about a permission. Never asks the user and never touches the disk.
     *
     * @param permission the permission
     * @return the status
     */
    @NotNull PermissionStatus getStatus(@NotNull Permission permission);

    /**
     * Asks the user for the permissions that are still undecided, all in one window, each to allow or refuse. Without an undecided one no window
     * opens. The call never waits, so any thread may make it.
     *
     * @param permissions the permissions
     * @return the future of {@link PermissionStatus#GRANTED} if every permission is granted, otherwise of {@link PermissionStatus#DENIED}, completed
     *         on a worker thread or at once; {@link #getStatus} then tells each one
     */
    @OpenToMods("Asks the user.")
    @NotNull CompletableFuture<@NotNull PermissionStatus> request(@NotNull Permission @NotNull ... permissions);
}
