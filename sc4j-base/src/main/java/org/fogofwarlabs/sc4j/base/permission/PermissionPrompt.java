package org.fogofwarlabs.sc4j.base.permission;

import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Shows the user a question of a {@link PermissionStore}. The runtime's prompt sends it to the launcher; a test answers by itself.
 */
@FunctionalInterface
@ClosedToMods("Ask with ModContext.getPermissions().")
public interface PermissionPrompt {
    /**
     * Returns the prompt of a run without anyone to ask: it allows nothing.
     *
     * @return the shared unavailable prompt
     */
    static @NotNull PermissionPrompt unavailable() {
        return UnavailablePermissionPrompt.INSTANCE;
    }

    /**
     * Asks for permissions in one window. Questions may overlap; the prompt shows them one after another. A failed future allows nothing.
     *
     * @param permissions the permissions, at least one
     * @return the future of the permissions the user allowed; the user refused the others
     */
    @NotNull CompletableFuture<@NotNull List<@NotNull Permission>> ask(@NotNull List<@NotNull Permission> permissions);
}
