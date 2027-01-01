package org.fogofwarlabs.sc4j.base.prompt;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Fails every question, since the run has nobody to ask.
 */
final class UnavailableUserPrompt implements UserPrompt {
    static final @NotNull UserPrompt INSTANCE = new UnavailableUserPrompt();

    private static <T> @NotNull CompletableFuture<T> fail() {
        return CompletableFuture.failedFuture(
                Exceptions.newIllegalStateException("The run was started without the launcher; it has no window to ask in.")
        );
    }


    private UnavailableUserPrompt() {
    }

    /**
     * Asks for permissions in one window. Questions may overlap; the prompt shows them one after another. A failed future allows nothing.
     *
     * @param permissions the permissions, at least one
     * @return the future of the permissions the user allowed; the user refused the others
     */
    @Override
    public @NotNull CompletableFuture<@NotNull List<@NotNull Permission>> ask(@NotNull List<@NotNull Permission> permissions) {
        return fail();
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
        return fail();
    }

    /**
     * Shows a web address and opens it in the user's browser once the user confirms. Every call asks.
     *
     * @param address the {@code http} or {@code https} address
     * @return the future of whether the address was opened
     */
    @Override
    public @NotNull CompletableFuture<@NotNull Boolean> openWebsite(@NotNull String address) {
        return fail();
    }
}
