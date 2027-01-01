package org.fogofwarlabs.sc4j.base.io;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Tests which file a path text names and where the links of a path lead.
 */
final class LocalPathUtilsTest {
    @ParameterizedTest
    @EnabledOnOs(OS.WINDOWS)
    @ValueSource(strings = {
            "", "maps", "C:maps", "C:", "\\Windows\\win.ini", "/Windows/win.ini",
            "\\\\.\\pipe\\x", "//./pipe/x", "///./pipe/x", "\\\\.\\\\pipe\\x", "\\\\.\\C:\\x", "\\\\.\\nul", "\\??\\C:\\x", "\\\\?\\UNC\\.\\pipe\\x",
            "\\\\?\\UNC\\.\\GLOBALROOT\\Device\\HarddiskVolume1\\x", "\\\\?\\GLOBALROOT\\Device\\x", "\\\\?\\Volume{1}\\x", "\\\\?\\\\\\.\\pipe\\x",
            "\\\\localhost\\pipe\\x", "\\\\localhost\\PIPE\\x", "\\\\?\\UNC\\localhost\\pipe\\x", "\\\\localhost\\mailslot\\x",
            "C:\\x\\nul", "C:\\x\\NUL.txt", "C:\\x\\nul .txt", "C:\\x\\aux\\y", "C:\\x:y", "C:\\x::$DATA", "C:\\x.", "C:\\x ", "C:\\x.\\y",
            "C:\\x\u2028.", "C:\\nul.\u2028", "C:\\a*b", "C:\\a\u0000b", "file:///C:/x"
    })
    void parse_should_refuse_texts_that_name_no_file_on_their_own(@NotNull String text) {
        Assertions.assertThrows(IllegalArgumentException.class, () -> LocalPathUtils.parse(text));
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void parse_should_give_one_path_for_texts_of_one_place() {
        Path path = Path.of("C:\\Games\\maps");

        Assertions.assertEquals(path, LocalPathUtils.parse("C:/Games/maps/"));
        Assertions.assertEquals(path, LocalPathUtils.parse("c:\\GAMES\\x\\..\\.\\maps"));
        Assertions.assertEquals(path, LocalPathUtils.parse("\\\\?\\C:\\Games\\maps"));
        Assertions.assertEquals(Path.of("\\\\server\\share\\x"), LocalPathUtils.parse("\\\\?\\UNC\\server\\share\\x"));
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void is_absolute_should_tell_relative_and_drive_relative_texts() {
        Assertions.assertTrue(LocalPathUtils.isAbsolute("C:\\x"));
        Assertions.assertTrue(LocalPathUtils.isAbsolute("\\\\server\\share\\x"));
        Assertions.assertFalse(LocalPathUtils.isAbsolute("maps/x"));
        Assertions.assertFalse(LocalPathUtils.isAbsolute("C:x"));
        Assertions.assertFalse(LocalPathUtils.isAbsolute("\\x"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> LocalPathUtils.isAbsolute("\\\\.\\pipe\\x"));
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void is_file_name_should_refuse_the_names_that_windows_reads_otherwise() {
        for (String name : new String[]{"con", "CON.txt", "com1", "COM\u00b9.txt", "lpt9.log", "conin$", "aux ", "a.", "...", "a:b.", "a\u2028 "}) {
            Assertions.assertFalse(LocalPathUtils.isFileName(name), name);
        }

        for (String name : new String[]{"console", "com10", "nulls.txt", ".hidden", "...x", "a.b.c", "~x", "\ud55c\uae00.scx"}) {
            Assertions.assertTrue(LocalPathUtils.isFileName(name), name);
        }
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void is_network_share_should_tell_shares_from_drives() {
        Assertions.assertTrue(LocalPathUtils.isNetworkShare(Path.of("\\\\server\\share\\x")));
        Assertions.assertFalse(LocalPathUtils.isNetworkShare(Path.of("C:\\x")));
        Assertions.assertFalse(LocalPathUtils.isNetworkShare(Path.of("x")));
    }

    @Test
    void resolve_inside_should_never_leave_the_folder(@TempDir @NotNull Path root) {
        Path folder = root.resolve("mod");

        Assertions.assertEquals(folder.resolve("maps/a"), LocalPathUtils.resolveInside(folder, "maps/x/../a"));
        Assertions.assertEquals(folder.resolve("maps/a"), LocalPathUtils.resolveInside(folder, folder.resolve("maps/a").toString()));

        for (String text : new String[]{
                "..", "../mod-other/x", "maps/../../x", "", ".", "maps/..", folder.toString(), root.resolve("mod-other").toString()
        }) {
            Assertions.assertThrows(IllegalArgumentException.class, () -> LocalPathUtils.resolveInside(folder, text), text);
        }
    }

    @Test
    void resolve_real_path_should_follow_links_and_keep_the_missing_part(@TempDir @NotNull Path root) throws IOException {
        Path target = Files.createDirectories(root.resolve("target")).toRealPath();
        Path link = LinkTestUtils.createFolderLink(root.resolve("link"), target);

        Assertions.assertEquals(target, LocalPathUtils.resolveRealPath(link));
        Assertions.assertEquals(target.resolve("new/file"), LocalPathUtils.resolveRealPath(link.resolve("new/file")));

        Files.delete(target);

        Assertions.assertThrows(IOException.class, () -> LocalPathUtils.resolveRealPath(link.resolve("new")));

        Files.delete(link);
    }

    @Test
    void find_link_target_should_follow_a_chain_and_stop_where_it_ends(@TempDir @NotNull Path root) throws IOException {
        Path target = Files.createDirectories(root.resolve("target/sub")).toRealPath();
        Path first = LinkTestUtils.createFolderLink(root.resolve("first"), target.getParent());
        Path second = LinkTestUtils.createFolderLink(root.resolve("second"), first.resolve("sub"));

        Assertions.assertTrue(LocalPathUtils.isLink(second));
        Assertions.assertFalse(LocalPathUtils.isLink(target));
        Assertions.assertEquals(target, LocalPathUtils.findLinkTarget(second));

        Files.delete(target);

        Assertions.assertNull(LocalPathUtils.findLinkTarget(second));

        Files.delete(second);
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void find_link_target_should_name_a_share_without_contacting_it(@TempDir @NotNull Path root) {
        Path share = Path.of("\\\\192.0.2.1\\share\\maps");
        Path link = LinkTestUtils.createSymbolicLink(root.resolve("link"), share);
        Path inner = LinkTestUtils.createSymbolicLink(root.resolve("inner"), link.resolve("sub"));

        Assertions.assertEquals(share, LocalPathUtils.findLinkTarget(link));
        Assertions.assertEquals(share.resolve("sub"), LocalPathUtils.findLinkTarget(inner));
    }

    @Test
    void find_link_target_should_give_nothing_for_a_loop(@TempDir @NotNull Path root) {
        Path link = LinkTestUtils.createSymbolicLink(root.resolve("a"), Path.of("b"));

        LinkTestUtils.createSymbolicLink(root.resolve("b"), Path.of("a"));

        Assertions.assertNull(LocalPathUtils.findLinkTarget(link));
    }
}
