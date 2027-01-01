package org.fogofwarlabs.sc4j.engine.client.host;

import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.prompt.FileChoice;
import org.fogofwarlabs.sc4j.base.prompt.FileChoiceKind;
import org.fogofwarlabs.sc4j.base.prompt.UserPrompt;
import org.fogofwarlabs.sc4j.engine.client.platform.HeadlessClientHost;
import org.fogofwarlabs.sc4j.engine.client.platform.HeadlessHostWindow;
import org.fogofwarlabs.sc4j.engine.client.platform.HeadlessPlatform;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Tests that a client's questions make its window step aside before they are asked and bring it back after the last answer.
 */
final class ClientUserPromptTest {
    private static final @NotNull String TITLE = "prompt test";
    private static final int WIDTH = 8;
    private static final int HEIGHT = 6;

    private static final @NotNull String ADDRESS = "https://example.org/";
    private static final @NotNull String OTHER_ADDRESS = "https://example.org/other";
    private static final long TIMEOUT_SECONDS = 30;

    /**
     * Notes the questions and leaves the answers to the test.
     */
    private static final class ManualPrompt implements UserPrompt {
        private final @NotNull List<@NotNull Object> questions;

        private final @NotNull CompletableFuture<@NotNull List<@NotNull Permission>> permissions;
        private final @NotNull List<@NotNull CompletableFuture<@NotNull Boolean>> websites;

        private ManualPrompt() {
            this.questions = new ArrayList<>();

            this.permissions = new CompletableFuture<>();
            this.websites    = new ArrayList<>();
        }

        /**
         * Asks for permissions in one window.
         *
         * @param permissions the permissions, at least one
         * @return the future the test completes
         */
        @Override
        public @NotNull CompletableFuture<@NotNull List<@NotNull Permission>> ask(@NotNull List<@NotNull Permission> permissions) {
            this.questions.add(permissions);

            return this.permissions;
        }

        /**
         * Opens the file window of the system.
         *
         * @param kind   what is picked
         * @param choice what the window offers
         * @return the future the test completes
         */
        @Override
        public @NotNull CompletableFuture<@NotNull List<@NotNull Permission>> choose(@NotNull FileChoiceKind kind, @NotNull FileChoice choice) {
            this.questions.add(List.of(kind, choice));

            return this.permissions;
        }

        /**
         * Shows a web address and opens it in the user's browser once the user confirms.
         *
         * @param address the {@code http} or {@code https} address
         * @return the future the test completes
         */
        @Override
        public @NotNull CompletableFuture<@NotNull Boolean> openWebsite(@NotNull String address) {
            CompletableFuture<Boolean> answer = new CompletableFuture<>();

            this.questions.add(address);
            this.websites.add(answer);

            return answer;
        }
    }

    private @NotNull HeadlessClientHost host;
    private @NotNull HeadlessHostWindow window;

    private @NotNull ManualPrompt asked;
    private @NotNull ClientUserPrompt prompt;

    @BeforeEach
    void createPrompt() {
        this.host   = new HeadlessPlatform().createHost();
        this.window = this.host.createWindow(new WindowSettings.Builder(TITLE, WIDTH, HEIGHT).build());

        this.asked  = new ManualPrompt();
        this.prompt = new ClientUserPrompt(this.asked, Runnable::run);
    }

    @AfterEach
    void closeHost() {
        this.host.close();
    }

    @Test
    void a_question_before_the_first_frame_is_asked_at_once() {
        CompletableFuture<Boolean> answer = this.prompt.openWebsite(ADDRESS);

        Assertions.assertEquals(List.of(ADDRESS), this.asked.questions);

        this.asked.websites.getFirst().complete(true);

        Assertions.assertTrue(answer.isDone());
        Assertions.assertTrue(answer.join());
    }

    @Test
    void the_window_steps_aside_before_the_question_and_comes_back_after_the_answer() {
        this.prompt.update(this.window);

        Assertions.assertFalse(this.window.isYielding());

        CompletableFuture<Boolean> answer = this.prompt.openWebsite(ADDRESS);

        this.prompt.update(this.window);

        Assertions.assertTrue(this.window.isYielding());
        Assertions.assertEquals(List.of(ADDRESS), this.asked.questions);
        Assertions.assertFalse(answer.isDone());

        this.asked.websites.getFirst().complete(false);
        this.prompt.update(this.window);

        Assertions.assertFalse(answer.join());
        Assertions.assertFalse(this.window.isYielding());
    }

    @Test
    void overlapping_questions_keep_the_window_aside_until_the_last_answer() {
        this.prompt.update(this.window);
        this.prompt.openWebsite(ADDRESS);
        this.prompt.openWebsite(OTHER_ADDRESS);
        this.prompt.update(this.window);

        Assertions.assertEquals(2, this.asked.questions.size());

        this.asked.websites.getFirst().complete(true);
        this.prompt.update(this.window);

        Assertions.assertTrue(this.window.isYielding());

        this.asked.websites.getLast().complete(true);
        this.prompt.update(this.window);

        Assertions.assertFalse(this.window.isYielding());
    }

    @Test
    void a_failed_question_brings_the_window_back() {
        this.prompt.update(this.window);

        CompletableFuture<Boolean> answer = this.prompt.openWebsite(ADDRESS);

        this.prompt.update(this.window);
        this.asked.websites.getFirst().completeExceptionally(new IllegalStateException("no launcher"));
        this.prompt.update(this.window);

        Assertions.assertTrue(answer.isCompletedExceptionally());
        Assertions.assertFalse(this.window.isYielding());
    }

    @Test
    void a_question_that_no_frame_takes_is_asked_anyway() throws Exception {
        this.prompt.update(this.window);

        CompletableFuture<List<Permission>> answer = this.prompt.ask(List.of(Permission.ofNetwork()));

        this.asked.permissions.complete(List.of(Permission.ofNetwork()));

        Assertions.assertEquals(List.of(Permission.ofNetwork()), answer.get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
        Assertions.assertFalse(this.window.isYielding());
    }

    @Test
    void permissions_and_file_choices_go_to_the_prompt_as_they_are() {
        List<Permission> permissions = List.of(Permission.ofNetwork());
        FileChoice choice = new FileChoice.Builder().build();

        CompletableFuture<List<Permission>> allowed = this.prompt.ask(permissions);
        CompletableFuture<List<Permission>> picked = this.prompt.choose(FileChoiceKind.FOLDER, choice);

        this.asked.permissions.complete(permissions);

        Assertions.assertEquals(List.of(permissions, List.of(FileChoiceKind.FOLDER, choice)), this.asked.questions);
        Assertions.assertEquals(permissions, allowed.join());
        Assertions.assertEquals(permissions, picked.join());
    }
}
