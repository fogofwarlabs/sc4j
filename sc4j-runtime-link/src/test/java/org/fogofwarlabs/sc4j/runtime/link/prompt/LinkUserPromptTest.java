package org.fogofwarlabs.sc4j.runtime.link.prompt;

import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.prompt.FileChoice;
import org.fogofwarlabs.sc4j.base.prompt.FileChoiceKind;
import org.fogofwarlabs.sc4j.base.prompt.UserPrompt;
import org.fogofwarlabs.sc4j.base.work.NoWaitSection;
import org.fogofwarlabs.sc4j.base.work.WorkService;
import org.fogofwarlabs.sc4j.base.work.WorkSettings;
import org.fogofwarlabs.sc4j.runtime.link.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Tests the questions of a runtime over a launcher link in the same process: the launcher's prompt receives each question as it was asked and
 * its answer comes back, and a refused, unreadable or lost answer fails the question.
 */
final class LinkUserPromptTest {
    private static final @NotNull String VERSION = "0.1.0-TEST";
    private static final @NotNull String SOCKET_NAME = "p.sock";
    private static final @NotNull String WEBSITE = "https://example.org/guide";
    private static final long TIMEOUT_SECONDS = 10L;

    /**
     * Holds the last question and answers it when the test says so.
     */
    private static final class ManualPrompt implements UserPrompt {
        private final @NotNull CompletableFuture<@NotNull List<@NotNull Permission>> asked;
        private final @NotNull CompletableFuture<@NotNull List<@NotNull Permission>> permissionAnswer;
        private final @NotNull CompletableFuture<@NotNull Boolean> websiteAnswer;

        private @Nullable FileChoiceKind kind;
        private @Nullable FileChoice choice;
        private @Nullable String address;

        private ManualPrompt() {
            this.asked            = new CompletableFuture<>();
            this.permissionAnswer = new CompletableFuture<>();
            this.websiteAnswer    = new CompletableFuture<>();

            this.kind    = null;
            this.choice  = null;
            this.address = null;
        }

        @Override
        public @NotNull CompletableFuture<@NotNull List<@NotNull Permission>> ask(@NotNull List<@NotNull Permission> permissions) {
            this.asked.complete(permissions);

            return this.permissionAnswer;
        }

        @Override
        public @NotNull CompletableFuture<@NotNull List<@NotNull Permission>> choose(@NotNull FileChoiceKind kind, @NotNull FileChoice choice) {
            this.kind   = kind;
            this.choice = choice;
            this.asked.complete(List.of());

            return this.permissionAnswer;
        }

        @Override
        public @NotNull CompletableFuture<@NotNull Boolean> openWebsite(@NotNull String address) {
            this.address = address;
            this.asked.complete(List.of());

            return this.websiteAnswer;
        }
    }

    private static <T> @NotNull T await(@NotNull CompletableFuture<T> future) throws Exception {
        return future.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }

    private static void assertRefused(@NotNull CompletableFuture<?> question) {
        Assertions.assertThrows(ExecutionException.class, () -> await(question));
    }


    private @NotNull WorkService service;

    @BeforeEach
    void createService() {
        this.service = WorkService.create(WorkSettings.createDefault());
    }

    @AfterEach
    void closeService() {
        this.service.close();
    }

    @Test
    void ask_should_return_the_launchers_answer(@TempDir(factory = SocketTempDirFactory.class) @NotNull Path directory) throws Exception {
        List<Permission> permissions = List.of(Permission.ofNetwork(), Permission.ofReadFolder(directory.resolve("maps").toString()));
        ManualPrompt launcher = new ManualPrompt();

        try (LauncherLinkServer server = this.openServer(directory); LauncherLinkClient client = this.connect(server)) {
            server.register(UserPromptLinkService.SERVICE_NAME, new UserPromptLinkService(launcher));

            CompletableFuture<List<Permission>> question = new LinkUserPrompt(client).ask(permissions);
            CompletableFuture<Boolean> inNoWaitSection = question.thenApply(allowed -> NoWaitSection.isActive());

            Assertions.assertEquals(permissions, await(launcher.asked));
            Assertions.assertFalse(question.isDone(), "the user has not answered yet");

            launcher.permissionAnswer.complete(permissions.subList(1, 2));

            Assertions.assertEquals(permissions.subList(1, 2), await(question));
            Assertions.assertTrue(await(inNoWaitSection), "what follows on the link's thread cannot ask the user and wait");
        }
    }

    @Test
    void choose_should_send_what_the_window_offers_and_return_the_picked_places(@TempDir(factory = SocketTempDirFactory.class) @NotNull Path directory) throws Exception {
        List<Permission> picked = List.of(Permission.ofReadFile(directory.resolve("a.rep").toString()));
        FileChoice choice = new FileChoice.Builder().addExtension("rep").setStartFolder(directory.toString()).build();
        ManualPrompt launcher = new ManualPrompt();

        launcher.permissionAnswer.complete(picked);

        try (LauncherLinkServer server = this.openServer(directory); LauncherLinkClient client = this.connect(server)) {
            server.register(UserPromptLinkService.SERVICE_NAME, new UserPromptLinkService(launcher));

            Assertions.assertEquals(picked, await(new LinkUserPrompt(client).choose(FileChoiceKind.FILES, choice)));
            Assertions.assertEquals(FileChoiceKind.FILES, launcher.kind);
            Assertions.assertNotNull(launcher.choice);
            Assertions.assertEquals(choice.getExtensions(), launcher.choice.getExtensions());
            Assertions.assertEquals(choice.findStartFolder(), launcher.choice.findStartFolder());
        }
    }

    @Test
    void open_website_should_send_the_address_and_return_whether_it_was_opened(@TempDir(factory = SocketTempDirFactory.class) @NotNull Path directory) throws Exception {
        ManualPrompt launcher = new ManualPrompt();

        launcher.websiteAnswer.complete(true);

        try (LauncherLinkServer server = this.openServer(directory); LauncherLinkClient client = this.connect(server)) {
            server.register(UserPromptLinkService.SERVICE_NAME, new UserPromptLinkService(launcher));

            Assertions.assertTrue(await(new LinkUserPrompt(client).openWebsite(WEBSITE)));
            Assertions.assertEquals(WEBSITE, launcher.address);
        }
    }

    @Test
    void a_question_should_fail_without_the_service_with_an_unreadable_answer_and_when_the_link_closes(@TempDir(factory = SocketTempDirFactory.class) @NotNull Path directory) throws Exception {
        List<Permission> permissions = List.of(Permission.ofNetwork());
        ManualPrompt launcher = new ManualPrompt();
        AtomicReference<LinkRequestHandler> handler = new AtomicReference<>(payload -> CompletableFuture.completedFuture(new byte[]{1, 2, 3}));

        try (LauncherLinkServer server = this.openServer(directory); LauncherLinkClient client = this.connect(server)) {
            LinkUserPrompt prompt = new LinkUserPrompt(client);

            assertRefused(prompt.ask(permissions));

            server.register(UserPromptLinkService.SERVICE_NAME, payload -> handler.get().handle(payload));
            assertRefused(prompt.ask(permissions));

            handler.set(new UserPromptLinkService(UserPrompt.unavailable()));
            assertRefused(prompt.ask(permissions));

            handler.set(new UserPromptLinkService(launcher));

            CompletableFuture<List<Permission>> open = prompt.ask(permissions);

            await(launcher.asked);
            server.close();

            assertRefused(open);
            assertRefused(prompt.openWebsite(WEBSITE));
        }
    }

    @Test
    void handle_should_fail_for_a_payload_that_is_no_question() {
        ManualPrompt launcher = new ManualPrompt();
        UserPromptLinkService service = new UserPromptLinkService(launcher);

        assertRefused(service.handle(new byte[0]));
        assertRefused(service.handle(UserPromptCodecUtils.encodeOpened(true)));
        Assertions.assertFalse(launcher.asked.isDone());
    }

    private @NotNull LauncherLinkServer openServer(@NotNull Path directory) throws Exception {
        return LauncherLinkServer.open(LauncherLinkAddress.create(directory.resolve(SOCKET_NAME)), VERSION, this.service.getRoot());
    }

    private @NotNull LauncherLinkClient connect(@NotNull LauncherLinkServer server) throws Exception {
        return LauncherLinkClient.connect(server.getAddress(), VERSION, this.service.getRoot());
    }
}
