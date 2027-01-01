package org.fogofwarlabs.sc4j.runtime.session;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.prompt.FileChoice;
import org.fogofwarlabs.sc4j.base.prompt.FileChoiceKind;
import org.fogofwarlabs.sc4j.base.prompt.UserPrompt;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Answers yes to every question for permissions and logs each one: the prompt of a run with {@code --allow all}. The permission store still
 * refuses SC4J's own files. File windows and websites go to the prompt the run would have without the option.
 */
final class AllowingUserPrompt implements UserPrompt {
    private static final @NotNull Logger LOGGER = Logger.of(AllowingUserPrompt.class);

    private final @NotNull UserPrompt windows;

    /**
     * Creates an {@link AllowingUserPrompt} instance.
     *
     * @param windows shows the file windows and asks before a website opens
     */
    AllowingUserPrompt(@NotNull UserPrompt windows) {
        this.windows = windows;
    }

    /**
     * Allows every permission without asking.
     *
     * @param permissions the permissions
     * @return the completed future of the same permissions
     */
    @Override
    public @NotNull CompletableFuture<@NotNull List<@NotNull Permission>> ask(@NotNull List<@NotNull Permission> permissions) {
        for (Permission permission : permissions) {
            LOGGER.warning("PERMISSION: ALLOWED without asking: {0}", permission);
        }

        return CompletableFuture.completedFuture(permissions);
    }

    /**
     * Opens the file window of the system. What the user picks is the permission to use it for the run.
     *
     * @param kind   what is picked
     * @param choice what the window offers
     * @return the future of the permissions of the picked places, empty if the user cancelled
     */
    @Override
    public @NotNull CompletableFuture<@NotNull List<@NotNull Permission>> choose(@NotNull FileChoiceKind kind, @NotNull FileChoice choice) {
        return this.windows.choose(kind, choice);
    }

    /**
     * Shows a web address and opens it in the user's browser once the user confirms. Every call asks.
     *
     * @param address the {@code http} or {@code https} address
     * @return the future of whether the address was opened
     */
    @Override
    public @NotNull CompletableFuture<@NotNull Boolean> openWebsite(@NotNull String address) {
        return this.windows.openWebsite(address);
    }
}
