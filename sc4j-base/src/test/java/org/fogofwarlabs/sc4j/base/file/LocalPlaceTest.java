package org.fogofwarlabs.sc4j.base.file;

import org.fogofwarlabs.sc4j.base.io.LinkTestUtils;
import org.fogofwarlabs.sc4j.base.permission.*;
import org.fogofwarlabs.sc4j.base.work.NoWaitSection;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.*;

/**
 * Tests which permission each use of a file or folder needs, also through links, and what the user is asked for it.
 */
final class LocalPlaceTest {
    private static final int GAME_FILE_COUNT = 20;
    private static final int THREAD_COUNT = 8;
    private static final long WAIT_SECONDS = 10L;

    private final @NotNull List<@NotNull Path> links;

    @TempDir
    private Path directory;

    private Path root;
    private Path own;
    private Path game;
    private Path away;

    LocalPlaceTest() {
        this.links = new ArrayList<>();
    }

    private static @NotNull Permission readFolder(@NotNull Path path) {
        return Permission.ofReadFolder(path.toString());
    }

    private static @NotNull Permission writeFolder(@NotNull Path path) {
        return Permission.ofWriteFolder(path.toString());
    }

    private static @NotNull Permission readFile(@NotNull Path path) {
        return Permission.ofReadFile(path.toString());
    }

    private static @NotNull Permission writeFile(@NotNull Path path) {
        return Permission.ofWriteFile(path.toString());
    }

    private static void assertDenied(@NotNull Permission permission, @NotNull Executable use) {
        Assertions.assertEquals(permission, Assertions.assertThrows(PermissionDeniedException.class, use).getPermission());
    }

    @BeforeEach
    void createFiles() throws IOException {
        this.root = this.directory.toRealPath();
        this.own  = Files.createDirectories(this.root.resolve("mods/scr"));
        this.game = Files.createDirectories(this.root.resolve("game"));
        this.away = Files.createDirectories(this.root.resolve("away"));

        Files.writeString(this.own.resolve("own"), "own");
        Files.writeString(this.away.resolve("x"), "secret");
        Files.writeString(this.away.resolve("y"), "secret");

        for (int index = 0; index < GAME_FILE_COUNT; index++) {
            Files.writeString(this.game.resolve("f" + index), "" + index);
        }
    }

    @AfterEach
    void deleteLinks() throws IOException {
        for (Path link : this.links) {
            Files.deleteIfExists(link);
        }
    }

    private @NotNull Path createLink(@NotNull Path link, @NotNull Path target) throws IOException {
        this.links.add(LinkTestUtils.createFolderLink(link, target));

        return link;
    }

    private @NotNull PermissionStore createStore(@NotNull PermissionPrompt prompt) {
        return new PermissionStore(this.own, prompt, Runnable::run);
    }

    @Test
    void naming_a_place_asks_nothing() {
        RecordingPermissionPrompt prompt = RecordingPermissionPrompt.refusing();
        PermissionStore store = this.createStore(prompt);
        LocalFile file = LocalFolder.of(this.game, store).getFile("f0");

        Assertions.assertEquals("f0", file.getName());
        Assertions.assertEquals(LocalFolder.of(this.game), file.findFolder());
        Assertions.assertEquals(List.of(), prompt.getQuestions());
        Assertions.assertEquals(PermissionStatus.UNDECIDED, store.getStatus(readFolder(this.game)));
    }

    @Test
    void the_own_folder_and_engine_objects_ask_nothing() throws IOException {
        RecordingPermissionPrompt prompt = RecordingPermissionPrompt.refusing();
        LocalFolder folder = LocalFolder.of(this.own, this.createStore(prompt));

        try (var ignored = NoWaitSection.enter()) {
            folder.getFile("own").copyTo(folder.getFile("a/b"));
            folder.getFile("a/b").moveTo(folder.getFile("c/d"));

            Assertions.assertEquals("own", folder.getFile("c/d").readText());
            Assertions.assertEquals("0", LocalFolder.of(this.game).getFile("f0").readText());
        }

        Assertions.assertEquals(List.of(), prompt.getQuestions());
    }

    @Test
    void the_files_of_a_folder_ask_once_for_the_folder() throws IOException {
        RecordingPermissionPrompt prompt = RecordingPermissionPrompt.allowing();
        LocalFolder folder = LocalFolder.of(this.game, this.createStore(prompt));
        int sum = 0;

        for (LocalFile file : folder.getFiles()) {
            sum += Integer.parseInt(file.readText());
        }

        Assertions.assertEquals(GAME_FILE_COUNT * (GAME_FILE_COUNT - 1) / 2, sum);
        Assertions.assertEquals(List.of(List.of(readFolder(this.game))), prompt.getQuestions());
    }

    @Test
    void writing_asks_after_reading_was_allowed() throws IOException {
        RecordingPermissionPrompt prompt = RecordingPermissionPrompt.allowing();
        LocalFolder folder = LocalFolder.of(this.game, this.createStore(prompt));

        folder.getFile("f0").readText();
        folder.getFile("new/n").writeText("n");

        Assertions.assertTrue(folder.getFolder("new").exists());
        Assertions.assertTrue(folder.getFolder("new").deleteTree());
        Assertions.assertEquals(List.of(List.of(readFolder(this.game)), List.of(writeFolder(this.game))), prompt.getQuestions());
    }

    @Test
    void a_refused_folder_stays_closed_and_looks_missing() {
        RecordingPermissionPrompt prompt = RecordingPermissionPrompt.refusing();
        LocalFolder folder = LocalFolder.of(this.game, this.createStore(prompt));

        assertDenied(readFolder(this.game), folder.getFile("f0")::readText);
        assertDenied(readFolder(this.game), folder.getFile("f1")::getSize);
        assertDenied(readFolder(this.game), folder.getFile("f1")::getModifiedTime);
        assertDenied(readFolder(this.game), folder.getFile("f1")::openInput);
        assertDenied(readFolder(this.game), folder.getFile("f1")::openChannel);
        assertDenied(readFolder(this.game), () -> folder.getFile("missing").readAllBytes());
        assertDenied(readFolder(this.game), folder::getFiles);
        assertDenied(readFolder(this.game), folder::getAllFiles);
        assertDenied(readFolder(this.game), () -> folder.getFreeFile("f0"));
        assertDenied(readFolder(this.game), () -> folder.getFile("f0").resolvePath(false));

        Assertions.assertFalse(folder.exists());
        Assertions.assertFalse(folder.getFile("f0").exists());
        Assertions.assertNull(folder.findFile("f0"));
        Assertions.assertNull(folder.getFolder("a").findFolder("b"));
        Assertions.assertEquals(1, prompt.getQuestions().size());
    }

    @Test
    void every_way_to_write_needs_writing() {
        PermissionStore store = this.createStore(RecordingPermissionPrompt.refusing());
        Permission writing = writeFolder(this.game);

        store.grant(readFolder(this.game));

        LocalFolder folder = LocalFolder.of(this.game, store);
        LocalFile file = folder.getFile("f0");

        assertDenied(writing, () -> file.write(new byte[1]));
        assertDenied(writing, () -> file.writeText("x"));
        assertDenied(writing, () -> file.writeNew(new byte[1]));
        assertDenied(writing, file::openOutput);
        assertDenied(writing, file::openAppend);
        assertDenied(writing, file::delete);
        assertDenied(writing, () -> file.copyTo(folder.getFile("copy")));
        assertDenied(writing, () -> file.moveTo(LocalFolder.of(this.own, store).getFile("moved")));
        assertDenied(writing, () -> file.resolvePath(true));
        assertDenied(writing, folder.getFolder("new")::create);
        assertDenied(writing, folder.getFolder("new")::delete);
        assertDenied(writing, folder.getFolder("new")::deleteTree);
        Assertions.assertEquals(GAME_FILE_COUNT, this.game.toFile().list().length);
    }

    @Test
    void a_picked_file_is_open_for_what_was_picked_only() throws IOException {
        RecordingPermissionPrompt prompt = RecordingPermissionPrompt.refusing();
        PermissionStore store = this.createStore(prompt);
        LocalFolder folder = LocalFolder.of(this.game, store);

        assertDenied(readFolder(this.game), folder.getFile("f0")::readText);
        store.grant(readFile(this.game.resolve("f0")));

        Assertions.assertEquals("0", folder.getFile("f0").readText());
        Assertions.assertEquals("0", LocalFile.of(this.game.resolve("f0"), store).readText());
        assertDenied(readFolder(this.game), folder.getFile("f1")::readText);
        assertDenied(writeFile(this.game.resolve("f0")), () -> LocalFile.of(this.game.resolve("f0"), store).write(new byte[1]));
    }

    @Test
    void a_copy_asks_for_both_places_in_one_window() throws IOException {
        RecordingPermissionPrompt prompt = RecordingPermissionPrompt.allowing();
        PermissionStore store = this.createStore(prompt);

        LocalFolder.of(this.game, store).getFile("f0").copyTo(LocalFolder.of(this.away, store).getFile("copied"));

        Assertions.assertEquals(List.of(List.of(readFolder(this.game), writeFolder(this.away))), prompt.getQuestions());
        Assertions.assertEquals("0", Files.readString(this.away.resolve("copied")));
    }

    @Test
    void a_copy_out_of_the_own_folder_asks_for_the_target() throws IOException {
        RecordingPermissionPrompt prompt = RecordingPermissionPrompt.allowing();
        PermissionStore store = this.createStore(prompt);
        LocalFile target = LocalFile.of(this.away.resolve("copied"), store);

        LocalFolder.of(this.own, store).getFile("own").copyTo(target);

        Assertions.assertEquals("own", target.readText());
        Assertions.assertEquals(List.of(List.of(writeFile(this.away.resolve("copied")))), prompt.getQuestions());
    }

    @Test
    void a_move_needs_writing_at_its_source() {
        PermissionStore store = this.createStore(RecordingPermissionPrompt.refusing());

        store.grant(readFolder(this.away));

        assertDenied(writeFile(this.away.resolve("x")),
                     () -> LocalFile.of(this.away.resolve("x"), store).moveTo(LocalFolder.of(this.own, store).getFile("moved")));
        Assertions.assertTrue(Files.exists(this.away.resolve("x")));
    }

    @Test
    void a_link_out_of_the_own_folder_asks_once_for_the_folder_it_leads_to() throws IOException {
        RecordingPermissionPrompt prompt = RecordingPermissionPrompt.allowing();
        LocalFolder folder = LocalFolder.of(this.own, this.createStore(prompt));

        this.createLink(this.own.resolve("outward"), this.away);

        Assertions.assertEquals("secret", folder.getFile("outward/x").readText());
        Assertions.assertEquals("secret", folder.getFile("outward/y").readText());

        folder.getFile("outward/new").writeText("n");

        Assertions.assertEquals(List.of(List.of(readFolder(this.away)), List.of(writeFolder(this.away))), prompt.getQuestions());
    }

    @Test
    void a_refused_link_is_closed_for_every_use() throws IOException {
        LocalFolder folder = LocalFolder.of(this.own, this.createStore(RecordingPermissionPrompt.refusing()));
        Permission reading = readFolder(this.away);
        Permission writing = writeFolder(this.away);

        Files.createDirectories(this.away.resolve("deep"));
        this.createLink(this.own.resolve("outward"), this.away);

        assertDenied(reading, folder.getFile("outward/x")::readText);
        assertDenied(reading, folder.getFolder("outward")::getFiles);
        assertDenied(reading, folder.getFolder("outward")::getAllFiles);
        assertDenied(reading, folder.getFolder("outward").getFile("x")::readText);
        assertDenied(writing, () -> folder.getFile("outward/new").write(new byte[1]));
        assertDenied(writing, () -> folder.getFile("outward/deep/new/new").write(new byte[1]));
        assertDenied(writing, folder.getFile("outward/x")::delete);
        assertDenied(writing, folder.getFolder("outward/deep")::delete);
        assertDenied(writing, () -> folder.getFile("outward/x").moveTo(folder.getFile("x")));

        Assertions.assertFalse(folder.getFile("outward/x").exists());
        Assertions.assertArrayEquals(new String[]{"deep", "x", "y"}, Arrays.stream(this.away.toFile().list()).sorted().toArray());
    }

    @Test
    void a_link_inside_the_own_folder_asks_nothing() throws IOException {
        RecordingPermissionPrompt prompt = RecordingPermissionPrompt.refusing();
        LocalFolder folder = LocalFolder.of(this.own, this.createStore(prompt));

        folder.getFile("maps/a.scx").writeText("map");
        this.createLink(this.own.resolve("inward"), this.own.resolve("maps"));

        Assertions.assertEquals("map", folder.getFile("inward/a.scx").readText());
        Assertions.assertEquals(List.of(), prompt.getQuestions());
    }

    @Test
    void a_link_made_after_the_file_was_named_is_checked() throws IOException {
        LocalFile file = LocalFolder.of(this.own, this.createStore(RecordingPermissionPrompt.refusing())).getFile("later/x");

        this.createLink(this.own.resolve("later"), this.away);

        assertDenied(readFolder(this.away), file::readText);
    }

    @Test
    void a_link_that_leads_nowhere_cannot_be_written_through() throws IOException {
        Path gone = Files.createDirectories(this.root.resolve("gone"));
        LocalFolder folder = LocalFolder.of(this.own, this.createStore(RecordingPermissionPrompt.refusing()));

        this.createLink(this.own.resolve("dangling"), gone);
        Files.delete(gone);

        Assertions.assertThrows(NoSuchFileException.class, () -> folder.getFile("dangling/new").write(new byte[1]));
        Assertions.assertFalse(Files.exists(gone));
    }

    @Test
    void a_symbolic_link_to_a_file_asks_for_that_file() {
        LocalFolder folder = LocalFolder.of(this.own, this.createStore(RecordingPermissionPrompt.refusing()));

        LinkTestUtils.createSymbolicLink(this.own.resolve("link"), this.away.resolve("x"));

        assertDenied(readFile(this.away.resolve("x")), folder.getFile("link")::readText);
        assertDenied(writeFile(this.away.resolve("x")), () -> folder.getFile("link").write(new byte[1]));
    }

    @Test
    void an_own_folder_that_is_a_link_works() throws IOException {
        Path link = this.createLink(this.root.resolve("ownlink"), this.own);
        LocalFolder folder = LocalFolder.of(link, new PermissionStore(link, RecordingPermissionPrompt.refusing(), Runnable::run));

        Assertions.assertEquals("own", folder.getFile("own").readText());
        Assertions.assertEquals("own", folder.getFile(folder.getFile("own").getLocation()).readText());
        Assertions.assertEquals(List.of(folder.getFile("own")), folder.getFiles());
    }

    @Test
    void a_granted_link_covers_its_target_but_no_link_in_it() throws IOException {
        Path link = this.createLink(this.root.resolve("gamelink"), this.game);
        PermissionStore store = this.createStore(RecordingPermissionPrompt.refusing());

        this.createLink(this.game.resolve("outward"), this.away);
        store.grant(readFolder(link));

        LocalFolder folder = LocalFolder.of(link, store);

        Assertions.assertEquals("0", folder.getFile("f0").readText());
        Assertions.assertEquals(PermissionStatus.GRANTED, store.getStatus(readFile(link.resolve("outward/x"))));
        assertDenied(readFolder(this.away), folder.getFile("outward/x")::readText);
    }

    @Test
    void a_list_shows_a_link_whose_target_is_granted_and_asks_nothing() throws IOException {
        RecordingPermissionPrompt prompt = RecordingPermissionPrompt.allowing();
        PermissionStore store = this.createStore(prompt);
        LocalFolder folder = LocalFolder.of(this.own, store);

        this.createLink(this.own.resolve("outward"), this.away);

        Assertions.assertEquals(List.of(), folder.getFolders());

        store.grant(readFolder(this.away));

        Assertions.assertEquals(List.of(folder.getFolder("outward")), folder.getFolders());
        Assertions.assertEquals(List.of(folder.getFile("own")), folder.getAllFiles());
        Assertions.assertEquals(List.of(), prompt.getQuestions());
    }

    @Test
    void deleting_a_link_in_the_own_folder_asks_nothing() throws IOException {
        RecordingPermissionPrompt prompt = RecordingPermissionPrompt.refusing();

        this.createLink(this.own.resolve("outward"), this.away);

        Assertions.assertTrue(LocalFolder.of(this.own, this.createStore(prompt)).getFolder("outward").delete());
        Assertions.assertTrue(Files.exists(this.away.resolve("x")));
        Assertions.assertEquals(List.of(), prompt.getQuestions());
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void a_granted_short_name_covers_its_long_name() throws IOException {
        Path programs = Path.of("C:\\PROGRA~1");
        RecordingPermissionPrompt prompt = RecordingPermissionPrompt.refusing();
        PermissionStore store = this.createStore(prompt);

        Assumptions.assumeTrue(Files.exists(programs) && Files.isSameFile(programs, Path.of("C:\\Program Files")));

        store.grant(readFolder(programs));

        Assertions.assertTrue(LocalFolder.of(programs, store).getFolder("Common Files").exists());
        Assertions.assertEquals(List.of(), prompt.getQuestions());
    }

    @Test
    void a_whole_drive_cannot_be_deleted() {
        Path drive = this.root.getRoot();
        PermissionStore store = this.createStore(RecordingPermissionPrompt.refusing());

        assertDenied(writeFolder(drive), LocalFolder.of(drive, store)::delete);
        Assertions.assertThrows(IOException.class, LocalFolder.of(drive)::delete);
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void a_share_is_asked_for_before_it_is_contacted() throws Exception {
        Path share = Path.of("\\\\192.0.2.1\\share\\maps");
        RecordingPermissionPrompt prompt = RecordingPermissionPrompt.holding();
        LocalFile file = LocalFolder.of(share, this.createStore(prompt)).getFile("a.scx");

        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            Future<String> read = executor.submit(file::readText);

            prompt.awaitQuestions(1);

            Assertions.assertEquals(List.of(List.of(readFolder(share))), prompt.getQuestions());
            Assertions.assertFalse(read.isDone());

            prompt.refuse(0);

            ExecutionException exception = Assertions.assertThrows(ExecutionException.class, () -> read.get(WAIT_SECONDS, TimeUnit.SECONDS));

            Assertions.assertInstanceOf(PermissionDeniedException.class, exception.getCause());
        }
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void a_list_leaves_out_a_link_to_a_share_without_asking() throws IOException {
        RecordingPermissionPrompt prompt = RecordingPermissionPrompt.allowing();

        LinkTestUtils.createSymbolicLink(this.own.resolve("share"), Path.of("\\\\192.0.2.1\\share\\maps"));

        LocalFolder folder = LocalFolder.of(this.own, this.createStore(prompt));

        Assertions.assertEquals(List.of(), folder.getFolders());
        Assertions.assertEquals(List.of(folder.getFile("own")), folder.getFiles());
        Assertions.assertEquals(List.of(), prompt.getQuestions());
    }

    @Test
    void a_thread_that_must_not_wait_is_refused_until_the_answer_is_there() throws IOException {
        RecordingPermissionPrompt prompt = RecordingPermissionPrompt.allowing();
        PermissionStore store = this.createStore(prompt);
        LocalFolder folder = LocalFolder.of(this.game, store);

        try (var ignored = NoWaitSection.enter()) {
            assertDenied(readFolder(this.game), folder::getFiles);
            Assertions.assertFalse(folder.exists());
            Assertions.assertEquals(List.of(), prompt.getQuestions());
            Assertions.assertEquals(PermissionStatus.GRANTED, store.getPermissions().request(readFolder(this.game)).join());
            Assertions.assertEquals("0", folder.getFile("f0").readText());
        }
    }

    @Test
    void several_threads_wait_for_one_answer() throws Exception {
        RecordingPermissionPrompt prompt = RecordingPermissionPrompt.holding();
        PermissionStore store = this.createStore(prompt);
        List<Future<String>> reads = new ArrayList<>();

        try (ExecutorService executor = Executors.newFixedThreadPool(THREAD_COUNT)) {
            for (int index = 0; index < THREAD_COUNT; index++) {
                reads.add(executor.submit(LocalFolder.of(this.game, store).getFile("f" + index)::readText));
            }

            prompt.awaitQuestions(1);
            prompt.allow(0);

            for (int index = 0; index < THREAD_COUNT; index++) {
                Assertions.assertEquals("" + index, reads.get(index).get(WAIT_SECONDS, TimeUnit.SECONDS));
            }
        }

        Assertions.assertEquals(List.of(List.of(readFolder(this.game))), prompt.getQuestions());
    }

    @Test
    void a_callback_may_wait_for_another_answer() throws Exception {
        RecordingPermissionPrompt prompt = RecordingPermissionPrompt.holding();

        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            PermissionStore store = new PermissionStore(this.own, prompt, executor);
            CompletableFuture<String> read = store.getPermissions().request(readFolder(this.game)).thenApply(ignored -> {
                try {
                    return LocalFolder.of(this.away, store).getFile("x").readText();
                } catch (IOException exception) {
                    throw new UncheckedIOException(exception);
                }
            });

            prompt.allow(0);
            prompt.awaitQuestions(2);
            prompt.allow(1);

            Assertions.assertEquals("secret", read.get(WAIT_SECONDS, TimeUnit.SECONDS));
        }
    }

    @Test
    void without_a_prompt_only_picks_and_the_own_folder_are_open() throws IOException {
        PermissionStore store = this.createStore(PermissionPrompt.unavailable());

        store.grant(readFile(this.game.resolve("f1")));

        assertDenied(readFolder(this.game), LocalFolder.of(this.game, store)::getFiles);
        Assertions.assertEquals("own", LocalFolder.of(this.own, store).getFile("own").readText());
        Assertions.assertEquals("1", LocalFile.of(this.game.resolve("f1"), store).readText());
    }
}
