package org.fogofwarlabs.sc4j.base.permission;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Allows nothing and logs what was asked for.
 */
final class UnavailablePermissionPrompt implements PermissionPrompt {
    static final @NotNull UnavailablePermissionPrompt INSTANCE = new UnavailablePermissionPrompt();

    private static final @NotNull Logger LOGGER = Logger.of(UnavailablePermissionPrompt.class);

    private UnavailablePermissionPrompt() {
    }

    /**
     * Asks for permissions in one window. Questions may overlap; the prompt shows them one after another. A failed future allows nothing.
     *
     * @param permissions the permissions, at least one
     * @return the future of the permissions the user allowed; the user refused the others
     */
    @Override
    public @NotNull CompletableFuture<@NotNull List<@NotNull Permission>> ask(@NotNull List<@NotNull Permission> permissions) {
        LOGGER.warning("PERMISSION: the run has no launcher that could ask, refused: {0}", permissions);

        return CompletableFuture.completedFuture(List.of());
    }
}
