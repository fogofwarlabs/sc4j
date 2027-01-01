package org.fogofwarlabs.sc4j.base.permission;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;

/**
 * Tests which place a permission names and which other permissions it includes.
 */
final class PermissionTest {
    @TempDir
    private @NotNull Path root;

    private @NotNull String locate(@NotNull String path) {
        return this.root.resolve(path).toString();
    }

    @Test
    void of_should_take_a_location_for_places_only() {
        Assertions.assertSame(Permission.ofNetwork(), Permission.of(PermissionKind.NETWORK, null));
        Assertions.assertEquals(Permission.ofReadFile(this.locate("x")), Permission.of(PermissionKind.READ_FILE, this.locate("x")));
        Assertions.assertThrows(IllegalArgumentException.class, () -> Permission.of(PermissionKind.NETWORK, this.locate("x")));
        Assertions.assertThrows(IllegalArgumentException.class, () -> Permission.of(PermissionKind.READ_FOLDER, null));
        Assertions.assertThrows(IllegalArgumentException.class, () -> Permission.ofReadFolder("maps"));
    }

    @ParameterizedTest
    @EnabledOnOs(OS.WINDOWS)
    @ValueSource(strings = {
            "", "C:maps", "\\\\.\\pipe\\x", "\\\\.\\C:\\x", "//./pipe/x", "\\??\\C:\\x", "\\\\?\\UNC\\.\\pipe\\x",
            "C:\\x\\nul", "C:\\x:y", "C:\\x."
    })
    void of_read_file_should_refuse_devices_and_alias_names(@NotNull String location) {
        Assertions.assertThrows(IllegalArgumentException.class, () -> Permission.ofReadFile(location));
    }

    @Test
    void equals_should_compare_the_kind_and_the_place() {
        Permission folder = Permission.ofReadFolder(this.locate("game"));
        Permission sameFolder = Permission.ofReadFolder(this.locate("game") + "/x/../");

        Assertions.assertEquals(folder, sameFolder);
        Assertions.assertEquals(folder.hashCode(), sameFolder.hashCode());
        Assertions.assertNotEquals(folder, Permission.ofWriteFolder(this.locate("game")));
        Assertions.assertNotEquals(folder, Permission.ofReadFolder(this.locate("game2")));
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void equals_should_ignore_case_slashes_and_the_long_path_prefix() {
        Permission file = Permission.ofReadFile("C:\\Games\\x");

        Assertions.assertEquals(file, Permission.ofReadFile("c:/GAMES/X"));
        Assertions.assertEquals(file.hashCode(), Permission.ofReadFile("c:/GAMES/X").hashCode());
        Assertions.assertEquals(file, Permission.ofReadFile("\\\\?\\C:\\Games\\x"));
    }

    @Test
    void find_location_should_give_the_normalized_path() {
        Permission folder = Permission.ofWriteFolder(this.locate("x/../game"));

        Assertions.assertEquals(this.locate("game"), folder.findLocation());
        Assertions.assertEquals(this.root.resolve("game"), folder.findPath());
        Assertions.assertEquals(PermissionKind.WRITE_FOLDER, folder.getKind());
        Assertions.assertNull(Permission.ofNetwork().findLocation());
        Assertions.assertNull(Permission.ofNetwork().findPath());
    }

    @Test
    void covers_should_include_everything_in_a_folder_and_nothing_beside_it() {
        Permission folder = Permission.ofReadFolder(this.locate("game"));

        Assertions.assertTrue(folder.covers(folder));
        Assertions.assertTrue(folder.covers(Permission.ofReadFile(this.locate("game/f"))));
        Assertions.assertTrue(folder.covers(Permission.ofReadFolder(this.locate("game/a/b"))));
        Assertions.assertFalse(folder.covers(Permission.ofReadFolder(this.locate("game2"))));
        Assertions.assertFalse(folder.covers(Permission.ofReadFolder(this.root.toString())));
    }

    @Test
    void covers_should_include_reading_in_writing_only() {
        Permission writing = Permission.ofWriteFolder(this.locate("game"));
        Permission reading = Permission.ofReadFolder(this.locate("game"));

        Assertions.assertTrue(writing.covers(Permission.ofReadFile(this.locate("game/f"))));
        Assertions.assertFalse(reading.covers(Permission.ofWriteFile(this.locate("game/f"))));
        Assertions.assertTrue(Permission.ofWriteFile(this.locate("f")).covers(Permission.ofReadFile(this.locate("f"))));
    }

    @Test
    void covers_should_include_no_folder_in_a_file() {
        Permission file = Permission.ofWriteFile(this.locate("game"));

        Assertions.assertFalse(file.covers(Permission.ofReadFolder(this.locate("game"))));
        Assertions.assertFalse(file.covers(Permission.ofReadFile(this.locate("game/f"))));
    }

    @Test
    void covers_should_keep_the_network_apart_from_places() {
        Permission everything = Permission.ofWriteFolder(this.root.getRoot().toString());

        Assertions.assertTrue(Permission.ofNetwork().covers(Permission.ofNetwork()));
        Assertions.assertFalse(Permission.ofNetwork().covers(everything));
        Assertions.assertFalse(everything.covers(Permission.ofNetwork()));
    }
}
