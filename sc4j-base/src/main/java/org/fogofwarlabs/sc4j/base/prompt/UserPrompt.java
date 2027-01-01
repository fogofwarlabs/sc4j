package org.fogofwarlabs.sc4j.base.prompt;

import org.fogofwarlabs.sc4j.base.permission.ClosedToMods;
import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.permission.PermissionPrompt;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Asks the user in a window that is not the game's: the launcher's window in a run it started. A mod cannot draw, answer or name it.
 * <p>
 * Questions may overlap; they are shown one after another. A failed future is a refusal.
 */
@ClosedToMods("Ask with ModContext.getPermissions(), ModFiles.chooseFile(..) and ModContext.openWebsite(..).")
public interface UserPrompt extends PermissionPrompt {
    /**
     * Returns the prompt of a run without anyone to ask: every future fails.
     *
     * @return the shared unavailable prompt
     */
    static @NotNull UserPrompt unavailable() {
        return UnavailableUserPrompt.INSTANCE;
    }

    /**
     * Opens the file window of the system. What the user picks is the permission to use it for the run.
     *
     * @param kind   what is picked
     * @param choice what the window offers
     * @return the future of the permissions of the picked places, empty if the user cancelled
     */
    @NotNull CompletableFuture<@NotNull List<@NotNull Permission>> choose(@NotNull FileChoiceKind kind, @NotNull FileChoice choice);

    /**
     * Shows a web address and opens it in the user's browser once the user confirms. Every call asks.
     *
     * @param address the {@code http} or {@code https} address
     * @return the future of whether the address was opened
     */
    @NotNull CompletableFuture<@NotNull Boolean> openWebsite(@NotNull String address);
}
