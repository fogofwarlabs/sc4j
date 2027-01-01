package org.fogofwarlabs.sc4j.base.file;

import org.fogofwarlabs.sc4j.base.io.LinkTestUtils;
import org.fogofwarlabs.sc4j.base.permission.PermissionPrompt;
import org.fogofwarlabs.sc4j.base.permission.PermissionStore;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.*;
import java.util.List;

/**
 * Tests which texts name a place in a folder, what its lists show and what its deletes keep.
 */
final class LocalFolderTest {
    @TempDir
    private Path directory;

    private Path root;
    private Path own;
    private Path beside;
    private LocalFolder folder;

    @BeforeEach
    void createFolders() throws IOException {
        this.root   = this.directory.toRealPath();
        this.own    = Files.createDirectories(this.root.resolve("mods/scr"));
        this.beside = Files.createDirectories(this.root.resolve("mods/scr-other"));
        this.folder = LocalFolder.of(this.own, new PermissionStore(this.own, PermissionPrompt.unavailable(), Runnable::run));

        Files.createDirectories(this.own.resolve("maps/sub"));
        Files.writeString(this.own.resolve("maps/a.scx"), "map");
        Files.writeString(this.beside.resolve("x"), "secret");
    }

    private @NotNull List<@NotNull String> listFolderNames() throws IOException {
        return this.folder.getFolders().stream().map(LocalFolder::getName).sorted().toList();
    }

    @Test
    void get_file_should_read_relative_and_absolute_texts() throws IOException {
        for (String text : List.of("maps/a.scx", "maps/../maps/a.scx", "./maps//a.scx", this.own.resolve("maps/a.scx").toString())) {
            Assertions.assertEquals("map", this.folder.getFile(text).readText(), text);
        }
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void get_file_should_read_the_texts_of_windows() throws IOException {
        String location = this.own.toString();

        for (String text : List.of("maps\\a.scx", "MAPS/A.SCX", location.toUpperCase() + "\\maps\\a.scx", location + "\\..\\scr\\maps\\a.scx",
                                   "\\\\?\\" + location + "\\maps\\a.scx")) {
            Assertions.assertEquals("map", this.folder.getFile(text).readText(), text);
        }
    }

    @Test
    void get_file_should_refuse_texts_that_leave_the_folder() {
        for (String text : List.of("../scr-other/x", "maps/../../scr-other/x", this.beside.resolve("x").toString(), this.beside.toString(), "", ".",
                                   "maps/..", this.own.toString(), "a\u0000b")) {
            Assertions.assertThrows(IllegalArgumentException.class, () -> this.folder.getFile(text), text);
            Assertions.assertThrows(IllegalArgumentException.class, () -> this.folder.getFolder(text), text);
        }

        Assertions.assertThrows(IllegalArgumentException.class, () -> this.folder.getFolder("maps").getFile("../n"));
    }

    @ParameterizedTest
    @EnabledOnOs(OS.WINDOWS)
    @ValueSource(strings = {
            "C:x", "C:", "\\Windows\\win.ini", "/Windows/win.ini", "C:\\Windows\\win.ini", "file:///C:/x", "a*b",
            "\\\\192.0.2.1\\share\\x", "//192.0.2.1/share/x", "\\\\?\\UNC\\192.0.2.1\\share\\x", "\\\\localhost\\C$\\x",
            "\\??\\C:\\x", "\\\\.\\C:\\x", "\\\\.\\pipe\\x", "///./pipe/x", "\\\\?\\UNC\\.\\pipe\\x",
            "nul:", "nul", "NUL.txt", "maps/con", "com1", "COM\u00b9.txt", "aux ", "conin$", "lpt9.log",
            "maps/a.scx:hidden", "maps/a.scx::$DATA", "maps/a.scx.", "maps/a.scx ", "maps./a.scx", "maps/...", "... ", "maps/.../x", "maps/a\u2028."
    })
    void get_file_should_refuse_devices_streams_and_alias_names(@NotNull String text) {
        Assertions.assertThrows(IllegalArgumentException.class, () -> this.folder.getFile(text));
        Assertions.assertNull(this.folder.findFile(text));
        Assertions.assertNull(this.folder.findFolder(text));
    }

    @ParameterizedTest
    @ValueSource(strings = {"nulls.txt", "console", "com10", ".hidden", "a.b.c", "~x", "\ud55c\uae00.scx", "...x"})
    void get_file_should_take_names_that_only_look_special(@NotNull String name) throws IOException {
        LocalFile file = this.folder.getFile(name);

        file.writeText(name);

        Assertions.assertEquals(name, file.readText());
        Assertions.assertTrue(this.folder.getFiles().contains(file));
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void a_short_name_is_followed_but_does_not_count_as_inside() throws IOException {
        Path programs = Path.of("C:\\Program Files");

        Assumptions.assumeTrue(Files.exists(Path.of("C:\\PROGRA~1")) && Files.isSameFile(Path.of("C:\\PROGRA~1"), programs));

        Assertions.assertEquals(programs, LocalFolder.of(Path.of("C:\\")).getFolder("PROGRA~1").resolvePath(false));
        Assertions.assertThrows(IllegalArgumentException.class, () -> LocalFolder.of(programs).getFolder("C:\\PROGRA~1\\Common Files"));
    }

    @Test
    void find_file_should_find_only_existing_files_inside() {
        Assertions.assertEquals(this.folder.getFile("maps/a.scx"), this.folder.findFile("maps/a.scx"));
        Assertions.assertNull(this.folder.findFile("maps/b.scx"));
        Assertions.assertNull(this.folder.findFile("maps"));
        Assertions.assertNull(this.folder.findFile(this.beside.resolve("x").toString()));
        Assertions.assertEquals(this.folder.getFolder("maps"), this.folder.findFolder("maps"));
        Assertions.assertNull(this.folder.findFolder("maps/a.scx"));
        Assertions.assertNull(this.folder.findFolder("missing"));
    }

    @Test
    void find_relative_path_should_compare_the_locations() {
        Assertions.assertEquals("maps/a.scx", this.folder.findRelativePath(this.folder.getFile("maps/a.scx")));
        Assertions.assertEquals("maps", this.folder.findRelativePath(this.folder.getFolder("maps")));
        Assertions.assertEquals("", this.folder.findRelativePath(this.folder));
        Assertions.assertNull(this.folder.getFolder("maps").findRelativePath(this.folder));
        Assertions.assertNull(this.folder.findRelativePath(LocalFile.of(this.beside.resolve("x"))));
        Assertions.assertNull(this.folder.findRelativePath(LocalFile.of(this.own)));
    }

    @Test
    void get_free_file_should_number_a_taken_name() throws IOException {
        Assertions.assertEquals(this.folder.getFile("maps/b.scx"), this.folder.getFreeFile("maps/b.scx"));
        Assertions.assertEquals(this.folder.getFile("maps/a-2.scx"), this.folder.getFreeFile("maps/a.scx"));

        this.folder.getFile("maps/a-2.scx").writeText("");

        Assertions.assertEquals(this.folder.getFile("maps/a-3.scx"), this.folder.getFreeFile("maps/a.scx"));
        Assertions.assertEquals(this.folder.getFile("maps/sub-2"), this.folder.getFreeFile("maps/sub"));
    }

    @Test
    void lists_should_tell_files_from_folders() throws IOException {
        this.folder.getFile("own.txt").writeText("own");

        Assertions.assertEquals(List.of(this.folder.getFile("own.txt")), this.folder.getFiles());
        Assertions.assertEquals(List.of(this.folder.getFolder("maps")), this.folder.getFolders());
        Assertions.assertEquals(List.of("maps/a.scx", "own.txt"),
                                this.folder.getAllFiles().stream().map(this.folder::findRelativePath).sorted().toList());
        Assertions.assertThrows(NoSuchFileException.class, this.folder.getFolder("missing")::getFiles);
        Assertions.assertThrows(IOException.class, this.folder.getFolder("own.txt")::getFiles);
    }

    @Test
    void lists_should_show_links_inside_and_leave_out_the_others() throws IOException {
        Path gone = Files.createDirectories(this.root.resolve("gone"));
        List<Path> links = List.of(LinkTestUtils.createFolderLink(this.own.resolve("inward"), this.own.resolve("maps")),
                                   LinkTestUtils.createFolderLink(this.own.resolve("outward"), this.beside),
                                   LinkTestUtils.createFolderLink(this.own.resolve("dangling"), gone));

        Files.delete(gone);

        Assertions.assertEquals(List.of("inward", "maps"), this.listFolderNames());
        Assertions.assertEquals(List.of("maps/a.scx"), this.folder.getAllFiles().stream().map(this.folder::findRelativePath).toList());

        for (Path link : links) {
            Files.delete(link);
        }
    }

    @Test
    void create_should_create_the_folders_above_too() throws IOException {
        LocalFolder created = this.folder.getFolder("a/b");

        created.create();
        created.create();

        Assertions.assertTrue(created.exists());
        Assertions.assertThrows(IOException.class, this.folder.getFolder("maps/a.scx")::create);
    }

    @Test
    void delete_should_take_an_empty_folder_only() throws IOException {
        Assertions.assertTrue(this.folder.getFolder("maps/sub").delete());
        Assertions.assertFalse(this.folder.getFolder("maps/sub").delete());
        Assertions.assertThrows(DirectoryNotEmptyException.class, this.folder.getFolder("maps")::delete);
        Assertions.assertThrows(IOException.class, this.folder.getFolder("maps/a.scx")::delete);
        Assertions.assertEquals("map", this.folder.getFile("maps/a.scx").readText());
    }

    @Test
    void delete_tree_should_take_everything_in_the_folder() throws IOException {
        Assertions.assertTrue(this.folder.getFolder("maps").deleteTree());
        Assertions.assertFalse(this.folder.getFolder("maps").deleteTree());
        Assertions.assertFalse(Files.exists(this.own.resolve("maps")));
    }

    @Test
    void deletes_should_refuse_the_own_folder_and_a_file() {
        Assertions.assertThrows(IOException.class, this.folder::delete);
        Assertions.assertThrows(IOException.class, this.folder::deleteTree);
        Assertions.assertThrows(IOException.class, this.folder.getFolder("maps/a.scx")::deleteTree);
        Assertions.assertTrue(Files.exists(this.own.resolve("maps/a.scx")));
    }

    @Test
    void deletes_should_take_a_link_and_keep_its_target() throws IOException {
        Path first = LinkTestUtils.createFolderLink(this.own.resolve("first"), this.beside);

        LinkTestUtils.createFolderLink(this.own.resolve("maps/second"), this.beside);

        Assertions.assertTrue(this.folder.getFolder("first").delete());
        Assertions.assertFalse(Files.exists(first, LinkOption.NOFOLLOW_LINKS));
        Assertions.assertTrue(this.folder.getFolder("maps").deleteTree());

        LinkTestUtils.createFolderLink(first, this.beside);

        Assertions.assertTrue(this.folder.getFolder("first").deleteTree());
        Assertions.assertEquals("secret", Files.readString(this.beside.resolve("x")));
    }

    @Test
    void get_name_should_give_a_whole_drive_its_location() {
        Path drive = this.root.getRoot();

        Assertions.assertEquals(drive.toString(), LocalFolder.of(drive).getName());
        Assertions.assertEquals("scr", this.folder.getName());
        Assertions.assertEquals(this.own.toString(), this.folder.toString());
    }
}
