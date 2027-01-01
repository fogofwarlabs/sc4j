package org.fogofwarlabs.sc4j.launcher.app;

import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.prompt.FileChoice;
import org.fogofwarlabs.sc4j.base.prompt.FileChoiceKind;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.install.PermissionsFile;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Tests {@link RunPrompts}: one window at a time in the order of the questions, a second file window and website that count as refused, what
 * is kept for always, SC4J's own files, late answers and the end of the run.
 */
final class RunPromptsTest {
    private static final @NotNull String MOD_ID = "example";
    private static final @NotNull FileChoice CHOICE = new FileChoice.Builder().build();

    /**
     * Records the questions that are shown and closed.
     */
    private static final class RecordingView implements RunPrompts.View {
        private final @NotNull List<@NotNull RunPrompt<?>> opened;
        private final @NotNull List<@NotNull RunPrompt<?>> closed;

        private RecordingView() {
            this.opened = new ArrayList<>();
            this.closed = new ArrayList<>();
        }

        /**
         * Called when a question comes to its turn; its window ends in one of the answer methods.
         *
         * @param prompt the question
         */
        @Override
        public void onPromptOpened(@NotNull RunPrompt<?> prompt) {
            Assertions.assertEquals(this.opened.size(), this.closed.size(), "one window at a time");

            this.opened.add(prompt);
        }

        /**
         * Called when the shown question is answered or refused.
         *
         * @param prompt the question
         */
        @Override
        public void onPromptClosed(@NotNull RunPrompt<?> prompt) {
            Assertions.assertSame(this.opened.getLast(), prompt);

            this.closed.add(prompt);
        }

        private <T extends RunPrompt<?>> @NotNull T getShown(@NotNull Class<T> type) {
            Assertions.assertEquals(this.opened.size(), this.closed.size() + 1, "a window is open");

            return Assertions.assertInstanceOf(type, this.opened.getLast());
        }
    }


    @TempDir
    private Path directory;
    private InstallLayout install;
    private PermissionsFile permissionsFile;
    private Permission game;
    private Permission music;

    private @Nullable PromptRequester running;
    private List<String> websites;
    private RecordingView view;
    private RunPrompts prompts;

    @BeforeEach
    void createPrompts() {
        this.install         = InstallLayout.of(this.directory.resolve("install"));
        this.permissionsFile = new PermissionsFile(this.install.getLauncherFiles().getPermissionsFile());
        this.game            = Permission.ofReadFolder(this.directory.resolve("game").toString());
        this.music           = Permission.ofReadFolder(this.directory.resolve("music").toString());

        this.running  = new PromptRequester(MOD_ID, "Example", "owner/example");
        this.websites = new ArrayList<>();
        this.view     = new RecordingView();
        this.prompts  = new RunPrompts(this.install, this.permissionsFile, () -> this.running, this.websites::add, Runnable::run);

        this.prompts.setView(this.view);
    }

    @Test
    void questions_should_be_shown_one_at_a_time_in_their_order() {
        CompletableFuture<List<Permission>> first = this.prompts.ask(List.of(this.game, Permission.ofNetwork()));
        CompletableFuture<List<Permission>> second = this.prompts.ask(List.of(this.music));
        CompletableFuture<Boolean> third = this.prompts.openWebsite("https://example.org/a");
        RunPrompt.Permissions firstPrompt = this.view.getShown(RunPrompt.Permissions.class);

        Assertions.assertEquals(List.of(this.game, Permission.ofNetwork()), firstPrompt.getPermissions());
        Assertions.assertEquals("owner/example", firstPrompt.getRequester().getOrigin());

        this.prompts.answerPermissions(firstPrompt, List.of(this.game), false);

        Assertions.assertEquals(List.of(this.game), first.join());
        Assertions.assertFalse(second.isDone());

        this.prompts.answerPermissions(this.view.getShown(RunPrompt.Permissions.class), List.of(), true);

        Assertions.assertEquals(List.of(), second.join());

        RunPrompt.Website website = this.view.getShown(RunPrompt.Website.class);

        Assertions.assertEquals("https://example.org/a", website.getAddress());
        Assertions.assertEquals(List.of(), this.websites);

        this.prompts.answerWebsite(website, true);

        Assertions.assertTrue(third.join());
        Assertions.assertEquals(List.of("https://example.org/a"), this.websites);
        Assertions.assertEquals(3, this.view.closed.size());
    }

    @Test
    void answer_permissions_should_keep_only_what_is_allowed_for_always() throws IOException {
        this.prompts.ask(List.of(this.game));
        this.prompts.answerPermissions(this.view.getShown(RunPrompt.Permissions.class), List.of(this.game), false);

        Assertions.assertEquals(List.of(), this.permissionsFile.read(MOD_ID), "for the run");

        this.prompts.ask(List.of(this.game, this.music));
        this.prompts.answerPermissions(this.view.getShown(RunPrompt.Permissions.class), List.of(this.music), true);

        Assertions.assertEquals(List.of(this.music), this.permissionsFile.read(MOD_ID), "for always");
    }

    @Test
    void answer_permissions_should_allow_for_the_run_when_the_file_cannot_be_written() throws IOException {
        Path file = this.install.getLauncherFiles().getPermissionsFile();

        Files.createDirectories(file.getParent());
        Files.writeString(file, "broken");

        CompletableFuture<List<Permission>> answer = this.prompts.ask(List.of(this.game));

        this.prompts.answerPermissions(this.view.getShown(RunPrompt.Permissions.class), List.of(this.game), true);

        Assertions.assertEquals(List.of(this.game), answer.join());
        Assertions.assertEquals("broken", Files.readString(file));
    }

    @Test
    void an_answer_to_a_closed_question_should_have_no_effect() throws IOException {
        this.prompts.ask(List.of(this.game));

        RunPrompt.Permissions closed = this.view.getShown(RunPrompt.Permissions.class);

        this.prompts.answerPermissions(closed, List.of(), false);

        CompletableFuture<List<Permission>> open = this.prompts.ask(List.of(this.music));

        this.prompts.answerPermissions(closed, List.of(this.game), true);

        Assertions.assertFalse(open.isDone());
        Assertions.assertEquals(List.of(this.music), this.view.getShown(RunPrompt.Permissions.class).getPermissions());
        Assertions.assertEquals(List.of(), this.permissionsFile.read(MOD_ID));
    }

    @Test
    void a_second_file_window_or_website_should_be_refused_while_the_first_is_open_or_waits() {
        CompletableFuture<List<Permission>> asked = this.prompts.ask(List.of(this.game));
        CompletableFuture<List<Permission>> files = this.prompts.choose(FileChoiceKind.FILES, CHOICE);
        CompletableFuture<Boolean> website = this.prompts.openWebsite("https://example.org/a");

        Assertions.assertEquals(List.of(), this.prompts.choose(FileChoiceKind.FOLDER, CHOICE).join(), "the first one waits");
        Assertions.assertFalse(this.prompts.openWebsite("https://example.org/b").join(), "the first one waits");

        this.prompts.answerPermissions(this.view.getShown(RunPrompt.Permissions.class), List.of(), false);

        Assertions.assertEquals(List.of(), this.prompts.choose(FileChoiceKind.FOLDER, CHOICE).join(), "the first one is open");
        Assertions.assertTrue(asked.isDone());
        Assertions.assertFalse(files.isDone());
        Assertions.assertFalse(website.isDone());
    }

    @Test
    void answer_files_should_permit_what_the_user_picked() {
        String map = this.directory.resolve("map").toString();
        CompletableFuture<List<Permission>> files = this.prompts.choose(FileChoiceKind.FILES, CHOICE);

        this.prompts.answerFiles(this.view.getShown(RunPrompt.Files.class), List.of(Path.of(map)));

        CompletableFuture<List<Permission>> saved = this.prompts.choose(FileChoiceKind.SAVE_FILE, CHOICE);

        this.prompts.answerFiles(this.view.getShown(RunPrompt.Files.class), List.of(Path.of(map)));

        CompletableFuture<List<Permission>> cancelled = this.prompts.choose(FileChoiceKind.FOLDER, CHOICE);

        this.prompts.answerFiles(this.view.getShown(RunPrompt.Files.class), List.of());

        Assertions.assertEquals(List.of(Permission.ofReadFile(map)), files.join());
        Assertions.assertEquals(List.of(Permission.ofWriteFile(map)), saved.join());
        Assertions.assertEquals(List.of(), cancelled.join());
    }

    @Test
    void ask_should_refuse_sc4js_own_files_without_a_window() {
        Permission own = Permission.ofReadFolder(this.install.getRoot().toString());
        Permission around = Permission.ofReadFolder(this.directory.toString());

        Assertions.assertEquals(List.of(), this.prompts.ask(List.of(own, around)).join());
        Assertions.assertEquals(List.of(), this.view.opened);

        this.prompts.ask(List.of(own, this.music));

        Assertions.assertEquals(List.of(this.music), this.view.getShown(RunPrompt.Permissions.class).getPermissions());
    }

    @Test
    void open_website_should_refuse_an_address_that_is_not_a_website() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> this.prompts.openWebsite("file:///c:/windows"));
        Assertions.assertEquals(List.of(), this.view.opened);
    }

    @Test
    void close_all_should_refuse_the_open_and_the_waiting_questions() {
        CompletableFuture<List<Permission>> open = this.prompts.ask(List.of(this.game));
        CompletableFuture<List<Permission>> waiting = this.prompts.ask(List.of(this.music));
        CompletableFuture<Boolean> website = this.prompts.openWebsite("https://example.org/a");

        this.prompts.closeAll();

        Assertions.assertEquals(List.of(), open.join());
        Assertions.assertEquals(List.of(), waiting.join());
        Assertions.assertFalse(website.join());
        Assertions.assertEquals(1, this.view.opened.size());
        Assertions.assertEquals(1, this.view.closed.size());
    }

    @Test
    void a_question_without_a_running_mod_should_fail() {
        this.running = null;

        Assertions.assertTrue(this.prompts.ask(List.of(this.game)).isCompletedExceptionally());
        Assertions.assertEquals(List.of(), this.view.opened);
    }
}
