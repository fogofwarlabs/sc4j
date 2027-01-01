package org.fogofwarlabs.sc4j.launcher.app;

import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.prompt.FileChoice;
import org.fogofwarlabs.sc4j.base.prompt.FileChoiceKind;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Holds one question of a running mod: who asks and, in its subclasses, what. One question is one window.
 *
 * @param <T> the type of the answer
 */
public abstract sealed class RunPrompt<T> {
    /**
     * Asks for permissions; the answer is the allowed ones.
     */
    public static final class Permissions extends RunPrompt<@NotNull List<@NotNull Permission>> {
        private final @NotNull List<@NotNull Permission> permissions;

        /**
         * Creates a {@link Permissions} instance.
         *
         * @param requester   the mod that asks
         * @param permissions the permissions, at least one
         */
        public Permissions(@NotNull PromptRequester requester, @NotNull List<@NotNull Permission> permissions) {
            super(requester, List.of());

            this.permissions = List.copyOf(permissions);
        }

        /**
         * @return the permissions the mod asks for
         */
        public @NotNull List<@NotNull Permission> getPermissions() {
            return this.permissions;
        }
    }

    /**
     * Lets the user pick files or a folder; the answer is the permissions of the picked places.
     */
    public static final class Files extends RunPrompt<@NotNull List<@NotNull Permission>> {
        private final @NotNull FileChoiceKind kind;
        private final @NotNull FileChoice choice;

        /**
         * Creates a {@link Files} instance.
         *
         * @param requester the mod that asks
         * @param kind      what is picked
         * @param choice    what the window offers
         */
        public Files(@NotNull PromptRequester requester, @NotNull FileChoiceKind kind, @NotNull FileChoice choice) {
            super(requester, List.of());

            this.kind   = kind;
            this.choice = choice;
        }

        /**
         * @return what is picked
         */
        public @NotNull FileChoiceKind getKind() {
            return this.kind;
        }

        /**
         * @return what the window offers
         */
        public @NotNull FileChoice getChoice() {
            return this.choice;
        }
    }

    /**
     * Asks to open a website; the answer is whether it was opened.
     */
    public static final class Website extends RunPrompt<@NotNull Boolean> {
        private final @NotNull String address;

        /**
         * Creates a {@link Website} instance.
         *
         * @param requester the mod that asks
         * @param address   the checked address
         */
        public Website(@NotNull PromptRequester requester, @NotNull String address) {
            super(requester, false);

            this.address = address;
        }

        /**
         * @return the whole address
         */
        public @NotNull String getAddress() {
            return this.address;
        }
    }


    private final @NotNull PromptRequester requester;
    private final @NotNull T refusal;
    private final @NotNull CompletableFuture<@NotNull T> answer;

    private RunPrompt(@NotNull PromptRequester requester, @NotNull T refusal) {
        this.requester = requester;
        this.refusal   = refusal;
        this.answer    = new CompletableFuture<>();
    }

    /**
     * @return the mod that asks
     */
    public @NotNull PromptRequester getRequester() {
        return this.requester;
    }

    /**
     * @return the future of the answer the run gets
     */
    @NotNull CompletableFuture<@NotNull T> getAnswer() {
        return this.answer;
    }

    /**
     * Answers with a refusal, unless the question is answered.
     */
    void refuse() {
        this.answer.complete(this.refusal);
    }
}
