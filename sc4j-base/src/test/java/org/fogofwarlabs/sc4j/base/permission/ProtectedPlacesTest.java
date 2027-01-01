package org.fogofwarlabs.sc4j.base.permission;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.base.io.LinkTestUtils;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests that SC4J's own files stay closed whoever names them and by whatever path: typed, allowed, through a link or through a share. The install of
 * the tests keeps its mod jars on another drive, reached through the link {@code mods}.
 */
final class ProtectedPlacesTest {
    private final @NotNull List<@NotNull Path> links;

    @TempDir
    private Path directory;

    private Path root;
    private Path install;
    private Path jars;
    private Path own;
    private Path beside;

    ProtectedPlacesTest() {
        this.links = new ArrayList<>();
    }

    private static @NotNull Permission readFolder(@NotNull Path path) {
        return Permission.ofReadFolder(path.toString());
    }

    private static @NotNull Permission writeFolder(@NotNull Path path) {
        return Permission.ofWriteFolder(path.toString());
    }

    private static @NotNull PermissionDeniedException assertDenied(@NotNull Executable use) {
        return Assertions.assertThrows(PermissionDeniedException.class, use);
    }

    @BeforeEach
    void createInstall() throws IOException {
        this.root    = this.directory.toRealPath();
        this.install = this.root.resolve("SC4J");
        this.jars    = Files.createDirectories(this.root.resolve("drive/jars"));
        this.own     = Files.createDirectories(this.install.resolve("userdata/mods/scr"));
        this.beside  = Files.createDirectories(this.root.resolve("game"));

        Files.createDirectories(this.install.resolve("userdata/mods/other"));
        Files.createDirectories(this.install.resolve("runtime"));
        Files.writeString(this.install.resolve("userdata/permissions.json"), "{}");
        Files.writeString(this.install.resolve("userdata/mods/other/save"), "save");
        Files.writeString(this.own.resolve("own"), "own");
        Files.writeString(this.jars.resolve("scr.jar"), "jar");

        this.createLink(this.install.resolve("mods"), this.jars);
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

    private @NotNull ProtectedPlaces createPlaces(@NotNull Path installed) {
        return ProtectedPlaces.of(List.of(installed, installed.resolve("mods"), installed.resolve("userdata")), installed.resolve("userdata/mods"));
    }

    private @NotNull PermissionStore createStore(@NotNull PermissionPrompt prompt) {
        return new PermissionStore(this.own, this.createPlaces(this.install), prompt, Runnable::run);
    }

    /**
     * Names the install through the share that Windows gives its own drives, if this computer has it.
     */
    private @NotNull Path findShare() {
        String drive = this.install.getRoot().toString().substring(0, 1);
        Path share = Path.of("\\\\localhost\\" + drive + "$\\" + this.install.getRoot().relativize(this.install));

        Assumptions.assumeTrue(Files.isDirectory(share), "The computer does not share its drives with itself.");

        return share;
    }

    @Test
    void grant_should_refuse_every_way_to_name_the_own_files() throws IOException {
        Path link = this.createLink(this.root.resolve("link"), this.install);

        for (Path place : List.of(this.install, this.root, this.root.getRoot(), this.install.resolve("runtime"), this.install.resolve("userdata"),
                                  this.install.resolve("userdata/mods"), this.install.resolve("userdata/permissions.json"),
                                  this.install.resolve("mods/scr.jar"), this.install.resolve("new"), this.jars, this.jars.resolve("scr.jar"),
                                  this.jars.getParent(), link, link.resolve("runtime"), link.resolve("userdata/mods"))) {
            PermissionStore store = this.createStore(RecordingPermissionPrompt.allowing());

            Assertions.assertFalse(store.grant(writeFolder(place)), place::toString);
            Assertions.assertEquals(PermissionStatus.DENIED, store.getStatus(writeFolder(place)), place::toString);
            Assertions.assertFalse(store.grant(Permission.ofReadFile(place.toString())), place::toString);
        }
    }

    @Test
    void the_storage_folders_of_the_mods_stay_open_to_a_yes() throws IOException {
        PermissionStore store = this.createStore(RecordingPermissionPrompt.refusing());
        Path storage = this.install.resolve("userdata/mods/other");

        Assertions.assertTrue(store.grant(readFolder(storage)));
        Assertions.assertEquals("save", LocalFolder.of(storage, store).getFile("save").readText());
        Assertions.assertEquals("own", LocalFolder.of(this.own, store).getFile("own").readText());
        Assertions.assertTrue(store.grant(writeFolder(this.beside)));
    }

    @Test
    void a_refused_grant_opens_nothing_in_the_folder() {
        PermissionStore store = this.createStore(RecordingPermissionPrompt.allowing());

        store.grant(writeFolder(this.install));

        Assertions.assertEquals(writeFolder(this.install),
                                assertDenied(() -> LocalFolder.of(this.install, store).getFile("mods/new.jar").write(new byte[1])).getPermission());
        Assertions.assertFalse(Files.exists(this.jars.resolve("new.jar")));
    }

    @Test
    void a_yes_in_the_window_opens_nothing_and_reaches_no_folder_beside_it() {
        RecordingPermissionPrompt prompt = RecordingPermissionPrompt.allowing();
        PermissionStore store = this.createStore(prompt);

        Assertions.assertEquals(PermissionStatus.DENIED, store.getPermissions().request(readFolder(this.install)).join());
        Assertions.assertEquals(PermissionStatus.DENIED, store.getPermissions().request(readFolder(this.root)).join());
        Assertions.assertEquals(PermissionStatus.GRANTED, store.getPermissions().request(readFolder(this.beside)).join());
        Assertions.assertEquals(3, prompt.getQuestions().size());
    }

    @Test
    void a_no_in_the_window_reaches_no_folder_beside_it() {
        PermissionStore store = this.createStore(RecordingPermissionPrompt.refusing());

        store.getPermissions().request(readFolder(this.root));

        Assertions.assertEquals(PermissionStatus.DENIED, store.getStatus(readFolder(this.root)));
        Assertions.assertEquals(PermissionStatus.UNDECIDED, store.getStatus(readFolder(this.beside)));
    }

    @Test
    void a_link_in_a_storage_folder_is_refused_without_a_question() throws IOException {
        RecordingPermissionPrompt prompt = RecordingPermissionPrompt.allowing();
        LocalFolder folder = LocalFolder.of(this.own, this.createStore(prompt));

        this.createLink(this.own.resolve("up"), this.install.resolve("userdata"));

        PermissionDeniedException exception = assertDenied(() -> folder.getFile("up/permissions.json").writeText("x"));

        Assertions.assertEquals(Permission.ofWriteFile(this.install.resolve("userdata/permissions.json").toString()), exception.getPermission());
        assertDenied(folder.getFolder("up")::getFiles);
        Assertions.assertEquals(List.of(), folder.getFolders());
        Assertions.assertEquals(List.of(), prompt.getQuestions());
        Assertions.assertEquals("{}", Files.readString(this.install.resolve("userdata/permissions.json")));
    }

    @Test
    void a_link_made_after_the_yes_is_refused() throws IOException {
        PermissionStore store = this.createStore(RecordingPermissionPrompt.allowing());

        store.grant(readFolder(this.beside));
        this.createLink(this.beside.resolve("in"), this.install.resolve("userdata"));

        assertDenied(LocalFolder.of(this.beside, store).getFile("in/permissions.json")::readText);
    }

    @Test
    void a_granted_folder_that_becomes_a_link_is_refused() throws IOException {
        PermissionStore store = this.createStore(RecordingPermissionPrompt.allowing());
        Path late = this.root.resolve("late");

        Assertions.assertTrue(store.grant(readFolder(late)));
        this.createLink(late, this.install.resolve("userdata"));

        assertDenied(LocalFolder.of(late, store).getFile("permissions.json")::readText);
    }

    @Test
    void an_install_reached_through_a_link_is_protected_at_both_places() throws IOException {
        Path link = this.createLink(Files.createDirectories(this.root.resolve("start")).resolve("SC4J"), this.install);
        ProtectedPlaces places = this.createPlaces(link);

        Assertions.assertTrue(places.isProtected(this.install.resolve("runtime")));
        Assertions.assertTrue(places.isProtected(link.resolve("runtime")));
        Assertions.assertTrue(places.isProtected(link.getParent()));
        Assertions.assertTrue(places.isRealProtected(link.getParent()));
        Assertions.assertFalse(places.isProtected(this.own));
        Assertions.assertFalse(places.isProtected(link.resolve("userdata/mods/scr")));
        Assertions.assertFalse(places.isProtected(this.beside));
    }

    @Test
    void a_storage_root_on_another_drive_is_protected_itself() throws IOException {
        Path storages = Files.createDirectories(this.root.resolve("drive/storages"));

        Files.createDirectories(storages.resolve("scr"));

        ProtectedPlaces places = ProtectedPlaces.of(List.of(this.install), this.createLink(this.install.resolve("storages"), storages));

        Assertions.assertTrue(places.isProtected(storages));
        Assertions.assertTrue(places.isProtected(storages.getParent()));
        Assertions.assertFalse(places.isProtected(storages.resolve("scr")));
    }

    @Test
    void a_missing_install_is_protected_as_written() {
        Path missing = this.root.resolve("missing");
        ProtectedPlaces places = this.createPlaces(missing);

        Assertions.assertTrue(places.isProtected(missing.resolve("runtime")));
        Assertions.assertFalse(places.isProtected(this.beside));
        Assertions.assertFalse(ProtectedPlaces.ofNone().isProtected(this.root));
        Assertions.assertFalse(ProtectedPlaces.ofNone().isRealProtected(this.root));
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void a_share_of_the_own_drive_is_refused_when_it_is_used() throws IOException {
        Path share = this.findShare();
        PermissionStore store = this.createStore(RecordingPermissionPrompt.allowing());

        store.grant(writeFolder(share));
        store.grant(writeFolder(share.getParent()));

        LocalFolder folder = LocalFolder.of(share, store);

        assertDenied(folder.getFile("userdata/permissions.json")::readText);
        assertDenied(folder.getFile("mods/scr.jar")::readText);
        assertDenied(() -> folder.getFile("mods/new.jar").write(new byte[1]));
        assertDenied(() -> folder.getFile("new").write(new byte[1]));
        assertDenied(folder::getFiles);
        assertDenied(LocalFolder.of(share.getParent(), store)::getFiles);
        assertDenied(LocalFolder.of(share.getParent(), store).getFile("drive/jars/scr.jar")::readText);
        Assertions.assertEquals("save", folder.getFile("userdata/mods/other/save").readText());
        Assertions.assertFalse(Files.exists(this.install.resolve("new")));
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void a_share_beside_the_install_stays_open() throws IOException {
        Path file = this.findShare().resolveSibling("game").resolve("f");
        PermissionStore store = this.createStore(RecordingPermissionPrompt.allowing());

        LocalFile.of(file, store).writeText("game");

        Assertions.assertEquals("game", Files.readString(this.beside.resolve("f")));
    }

    @Test
    void the_message_says_whose_files_they_are() {
        PermissionStore store = this.createStore(RecordingPermissionPrompt.allowing());

        store.grant(readFolder(this.install));

        Assertions.assertTrue(assertDenied(() -> store.check(readFolder(this.install))).getMessage().startsWith("SC4J keeps its own files there"));
    }
}
