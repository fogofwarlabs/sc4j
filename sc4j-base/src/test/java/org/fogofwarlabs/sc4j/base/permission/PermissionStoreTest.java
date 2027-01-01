package org.fogofwarlabs.sc4j.base.permission;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.io.LinkTestUtils;
import org.fogofwarlabs.sc4j.base.work.NoWaitSection;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Tests what a permission store asks, when and how often, and what an answer or a grant reaches.
 */
final class PermissionStoreTest {
    private static final long WAIT_SECONDS = 10L;
    /**
     * Less than the time that Windows tries to reach a computer that does not answer.
     */
    private static final @NotNull Duration CONTACT_LIMIT = Duration.ofSeconds(2L);

    @TempDir
    private Path directory;

    private Path own;
    private Path game;
    private Path away;

    private static @NotNull Permission readFolder(@NotNull Path path) {
        return Permission.ofReadFolder(path.toString());
    }

    private static @NotNull Permission writeFolder(@NotNull Path path) {
        return Permission.ofWriteFolder(path.toString());
    }

    private static @NotNull Permission readFile(@NotNull Path path) {
        return Permission.ofReadFile(path.toString());
    }

    @BeforeEach
    void createFolders() throws IOException {
        Path root = this.directory.toRealPath();

        this.own  = Files.createDirectories(root.resolve("mods/scr"));
        this.game = Files.createDirectories(root.resolve("game"));
        this.away = Files.createDirectories(root.resolve("away"));
    }

    private @NotNull PermissionStore createStore(@NotNull PermissionPrompt prompt) {
        return new PermissionStore(this.own, prompt, Runnable::run);
    }

    @Test
    void get_status_should_grant_the_own_folder_only() {
        RecordingPermissionPrompt prompt = RecordingPermissionPrompt.allowing();
        PermissionStore store = this.createStore(prompt);

        Assertions.assertEquals(this.own, store.getOwnFolder());
        Assertions.assertEquals(PermissionStatus.GRANTED, store.getStatus(writeFolder(this.own.resolve("maps"))));
        Assertions.assertEquals(PermissionStatus.UNDECIDED, store.getStatus(readFolder(this.own.getParent())));
        Assertions.assertEquals(PermissionStatus.UNDECIDED, store.getStatus(readFolder(this.game)));
        Assertions.assertEquals(PermissionStatus.UNDECIDED, store.getStatus(Permission.ofNetwork()));
        Assertions.assertEquals(List.of(), prompt.getQuestions());
    }

    @Test
    void check_should_ask_once_and_keep_a_yes() throws IOException {
        RecordingPermissionPrompt prompt = RecordingPermissionPrompt.allowing();
        PermissionStore store = this.createStore(prompt);

        store.check(readFolder(this.game));
        store.check(readFolder(this.game), readFile(this.game.resolve("f")));

        Assertions.assertEquals(List.of(List.of(readFolder(this.game))), prompt.getQuestions());
        Assertions.assertEquals(PermissionStatus.UNDECIDED, store.getStatus(writeFolder(this.game)));
    }

    @Test
    void check_should_ask_once_and_keep_a_no() {
        RecordingPermissionPrompt prompt = RecordingPermissionPrompt.refusing();
        PermissionStore store = this.createStore(prompt);

        for (int index = 0; index < 2; index++) {
            PermissionDeniedException exception = Assertions.assertThrows(PermissionDeniedException.class, () -> store.check(readFolder(this.game)));

            Assertions.assertEquals(readFolder(this.game), exception.getPermission());
        }

        Assertions.assertEquals(1, prompt.getQuestions().size());
    }

    @Test
    void a_refusal_reaches_what_lies_inside_and_writing() {
        PermissionStore store = this.createStore(RecordingPermissionPrompt.refusing());

        store.getPermissions().request(readFolder(this.game));

        Assertions.assertEquals(PermissionStatus.DENIED, store.getStatus(readFile(this.game.resolve("f"))));
        Assertions.assertEquals(PermissionStatus.DENIED, store.getStatus(readFolder(this.game.resolve("a"))));
        Assertions.assertEquals(PermissionStatus.DENIED, store.getStatus(writeFolder(this.game)));
        Assertions.assertEquals(PermissionStatus.UNDECIDED, store.getStatus(readFolder(this.game.getParent())));
    }

    @Test
    void a_refusal_of_writing_leaves_reading_undecided() {
        PermissionStore store = this.createStore(RecordingPermissionPrompt.refusing());

        store.getPermissions().request(writeFolder(this.game));

        Assertions.assertEquals(PermissionStatus.DENIED, store.getStatus(writeFolder(this.game)));
        Assertions.assertEquals(PermissionStatus.UNDECIDED, store.getStatus(readFolder(this.game)));
    }

    @Test
    void grant_should_win_over_a_refusal_for_its_place_only() {
        PermissionStore store = this.createStore(RecordingPermissionPrompt.refusing());

        store.getPermissions().request(readFolder(this.game));

        Assertions.assertTrue(store.grant(readFile(this.game.resolve("picked"))));
        Assertions.assertEquals(PermissionStatus.GRANTED, store.getStatus(readFile(this.game.resolve("picked"))));
        Assertions.assertEquals(PermissionStatus.DENIED, store.getStatus(readFile(this.game.resolve("beside"))));
    }

    @Test
    void get_grants_should_give_each_grant_once_without_the_own_folder() {
        PermissionStore store = this.createStore(RecordingPermissionPrompt.allowing());

        store.grant(readFile(this.game.resolve("f")));
        store.grant(readFile(this.game.resolve("f")));
        store.grant(writeFolder(this.own.resolve("maps")));
        store.getPermissions().request(Permission.ofNetwork());

        Assertions.assertEquals(List.of(readFile(this.game.resolve("f")), Permission.ofNetwork()), store.getGrants());
    }

    @Test
    void request_should_ask_for_the_undecided_ones_in_one_window() {
        RecordingPermissionPrompt prompt = RecordingPermissionPrompt.answering(permissions -> List.of(permissions.getFirst()));
        PermissionStore store = this.createStore(prompt);
        Permissions permissions = store.getPermissions();

        Assertions.assertEquals(PermissionStatus.DENIED,
                                permissions.request(writeFolder(this.own), readFolder(this.game), readFolder(this.away)).join());
        Assertions.assertEquals(PermissionStatus.GRANTED, permissions.getStatus(readFolder(this.game)));
        Assertions.assertEquals(PermissionStatus.DENIED, permissions.getStatus(readFolder(this.away)));
        Assertions.assertEquals(PermissionStatus.GRANTED, permissions.request(readFile(this.game.resolve("f")), writeFolder(this.own)).join());
        Assertions.assertEquals(PermissionStatus.DENIED, permissions.request(readFolder(this.away)).join());
        Assertions.assertEquals(List.of(List.of(readFolder(this.game), readFolder(this.away))), prompt.getQuestions());
    }

    @Test
    void request_should_complete_through_the_executor() {
        AtomicReference<Runnable> handed = new AtomicReference<>();
        Executor executor = handed::set;
        PermissionStore store = new PermissionStore(this.own, RecordingPermissionPrompt.allowing(), executor);
        CompletableFuture<PermissionStatus> status = store.getPermissions().request(Permission.ofNetwork());

        Assertions.assertFalse(status.isDone());

        handed.get().run();

        Assertions.assertEquals(PermissionStatus.GRANTED, status.join());
    }

    @Test
    void an_answer_grants_only_what_was_asked() {
        List<Permission> others = List.of(writeFolder(this.game), Permission.ofNetwork());
        PermissionStore store = this.createStore(RecordingPermissionPrompt.answering(permissions -> others));

        Assertions.assertEquals(PermissionStatus.DENIED, store.getPermissions().request(readFolder(this.game)).join());
        Assertions.assertEquals(PermissionStatus.UNDECIDED, store.getStatus(Permission.ofNetwork()));
        Assertions.assertEquals(List.of(), store.getGrants());
    }

    @Test
    void a_prompt_that_fails_refuses() {
        List<PermissionPrompt> prompts = List.of(
                permissions -> CompletableFuture.failedFuture(Exceptions.newIOException("The launcher has ended.")),
                permissions -> CompletableFuture.completedFuture(null),
                permissions -> {
                    throw Exceptions.newIllegalStateException("The prompt is broken.");
                },
                permissions -> null,
                PermissionPrompt.unavailable()
        );

        for (PermissionPrompt prompt : prompts) {
            PermissionStore store = this.createStore(prompt);
            CompletableFuture<PermissionStatus> status = store.getPermissions().request(Permission.ofNetwork());

            Assertions.assertEquals(PermissionStatus.DENIED, status.getNow(null));
            Assertions.assertThrows(PermissionDeniedException.class, () -> store.check(Permission.ofNetwork()));
        }
    }

    @Test
    void open_questions_are_shared() {
        RecordingPermissionPrompt prompt = RecordingPermissionPrompt.holding();
        Permissions permissions = this.createStore(prompt).getPermissions();

        CompletableFuture<PermissionStatus> folder = permissions.request(readFolder(this.game));
        CompletableFuture<PermissionStatus> sameFolder = permissions.request(readFolder(this.game));
        CompletableFuture<PermissionStatus> file = permissions.request(readFile(this.game.resolve("f")));

        Assertions.assertEquals(1, prompt.getQuestions().size());
        Assertions.assertFalse(folder.isDone() || sameFolder.isDone() || file.isDone());

        prompt.allow(0);

        Assertions.assertEquals(PermissionStatus.GRANTED, folder.join());
        Assertions.assertEquals(PermissionStatus.GRANTED, sameFolder.join());
        Assertions.assertEquals(PermissionStatus.GRANTED, file.join());
        Assertions.assertEquals(1, prompt.getQuestions().size());
    }

    @Test
    void a_reader_asks_for_itself_when_the_joined_writing_is_refused() {
        RecordingPermissionPrompt prompt = RecordingPermissionPrompt.holding();
        Permissions permissions = this.createStore(prompt).getPermissions();

        CompletableFuture<PermissionStatus> writing = permissions.request(writeFolder(this.game));
        CompletableFuture<PermissionStatus> reading = permissions.request(readFile(this.game.resolve("f")));

        prompt.refuse(0);

        Assertions.assertEquals(PermissionStatus.DENIED, writing.join());
        Assertions.assertFalse(reading.isDone());
        Assertions.assertEquals(List.of(List.of(writeFolder(this.game)), List.of(readFile(this.game.resolve("f")))), prompt.getQuestions());

        prompt.allow(1);

        Assertions.assertEquals(PermissionStatus.GRANTED, reading.join());
    }

    @Test
    void check_should_refuse_at_once_in_a_no_wait_section() throws IOException {
        RecordingPermissionPrompt prompt = RecordingPermissionPrompt.allowing();
        PermissionStore store = this.createStore(prompt);

        try (var ignored = NoWaitSection.enter()) {
            PermissionDeniedException exception = Assertions.assertThrows(PermissionDeniedException.class, () -> store.check(readFolder(this.game)));

            Assertions.assertTrue(exception.getMessage().contains("Permissions.request"), exception.getMessage());
            Assertions.assertEquals(List.of(), prompt.getQuestions());
            Assertions.assertEquals(PermissionStatus.UNDECIDED, store.getStatus(readFolder(this.game)));

            store.check(writeFolder(this.own));

            Assertions.assertEquals(PermissionStatus.GRANTED, store.getPermissions().request(readFolder(this.game)).join());

            store.check(readFolder(this.game));
        }
    }

    @Test
    void an_interrupted_wait_leaves_the_question_open() throws InterruptedException {
        RecordingPermissionPrompt prompt = RecordingPermissionPrompt.holding();
        PermissionStore store = this.createStore(prompt);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        AtomicReference<Boolean> interrupted = new AtomicReference<>();
        Thread waiting = Thread.ofPlatform().daemon().start(() -> {
            try {
                store.check(readFolder(this.game));
            } catch (PermissionDeniedException exception) {
                failure.set(exception);
            }

            interrupted.set(Thread.currentThread().isInterrupted());
        });

        prompt.awaitQuestions(1);
        waiting.interrupt();
        waiting.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));

        Assertions.assertInstanceOf(PermissionDeniedException.class, failure.get());
        Assertions.assertEquals(true, interrupted.get());
        Assertions.assertEquals(PermissionStatus.UNDECIDED, store.getStatus(readFolder(this.game)));

        prompt.allow(0);

        Assertions.assertEquals(PermissionStatus.GRANTED, store.getStatus(readFolder(this.game)));
    }

    @Test
    void is_real_granted_should_follow_the_link_of_a_grant() throws IOException {
        PermissionStore store = this.createStore(RecordingPermissionPrompt.refusing());
        Path link = LinkTestUtils.createFolderLink(this.game.resolveSibling("link"), this.game);

        store.grant(readFolder(link));

        Assertions.assertTrue(store.isRealGranted(readFile(this.game.resolve("f"))));
        Assertions.assertFalse(store.isRealGranted(readFile(this.away.resolve("f"))));
        Assertions.assertFalse(store.isRealGranted(writeFolder(this.game)));

        Files.delete(link);
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void is_real_granted_should_not_look_at_a_share_without_a_grant() {
        ProtectedPlaces places = ProtectedPlaces.of(List.of(this.game), this.own.getParent());
        PermissionStore store = new PermissionStore(this.own, places, RecordingPermissionPrompt.refusing(), Runnable::run);

        Assertions.assertTimeoutPreemptively(CONTACT_LIMIT, () -> Assertions.assertFalse(
                store.isRealGranted(Permission.ofReadFolder("\\\\192.0.2.1\\share\\maps"))
        ));
    }

    @Test
    void get_permissions_should_not_hand_out_the_store() {
        Permissions permissions = this.createStore(RecordingPermissionPrompt.allowing()).getPermissions();

        Assertions.assertFalse((Object) permissions instanceof PermissionStore);
        Assertions.assertFalse((Object) permissions instanceof PermissionPrompt);
    }
}
