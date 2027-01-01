package org.fogofwarlabs.sc4j.runtime.link.prompt;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.prompt.FileChoice;
import org.fogofwarlabs.sc4j.base.prompt.FileChoiceKind;
import org.fogofwarlabs.sc4j.base.prompt.UserPrompt;
import org.fogofwarlabs.sc4j.runtime.link.LauncherLinkClient;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Asks through the {@value UserPromptLinkService#SERVICE_NAME} service of the launcher that started the runtime. A question fails, and so is
 * refused, if the link is closed, closes before the answer, or carries an answer that cannot be read.
 */
public final class LinkUserPrompt implements UserPrompt {
    /**
     * Reads an answer.
     *
     * @param <T> the type of the answer
     */
    @FunctionalInterface
    private interface Decoder<T> {
        @NotNull T decode(byte @NotNull [] payload) throws IOException;
    }


    private final @NotNull LauncherLinkClient link;

    /**
     * Creates a {@link LinkUserPrompt} instance.
     *
     * @param link the link to the launcher, which the caller closes
     */
    public LinkUserPrompt(@NotNull LauncherLinkClient link) {
        this.link = link;
    }

    /**
     * Asks for permissions in one window. Questions may overlap; the prompt shows them one after another. A failed future allows nothing.
     *
     * @param permissions the permissions, at least one
     * @return the future of the permissions the user allowed; the user refused the others
     */
    @Override
    public @NotNull CompletableFuture<@NotNull List<@NotNull Permission>> ask(@NotNull List<@NotNull Permission> permissions) {
        return this.request(UserPromptCodecUtils.encodePermissionQuestion(permissions), UserPromptCodecUtils::decodePermissions);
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
        return this.request(UserPromptCodecUtils.encodeFileQuestion(kind, choice), UserPromptCodecUtils::decodePermissions);
    }

    /**
     * Shows a web address and opens it in the user's browser once the user confirms. Every call asks.
     *
     * @param address the {@code http} or {@code https} address
     * @return the future of whether the address was opened
     */
    @Override
    public @NotNull CompletableFuture<@NotNull Boolean> openWebsite(@NotNull String address) {
        return this.request(UserPromptCodecUtils.encodeWebsiteQuestion(address), UserPromptCodecUtils::decodeOpened);
    }

    private <T> @NotNull CompletableFuture<T> request(byte @NotNull [] question, @NotNull Decoder<T> decoder) {
        return this.link.request(UserPromptLinkService.SERVICE_NAME, question).thenApply(payload -> {
            try {
                return decoder.decode(payload);
            } catch (IOException exception) {
                throw Exceptions.newUncheckedIOException(exception);
            }
        });
    }
}
