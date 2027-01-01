package org.fogofwarlabs.sc4j.install;

import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Tests the file of what the user allowed for always: the permissions per mod, what a wider one replaces, removing them and broken files.
 */
final class PermissionsFileTest {
    private static final @NotNull String FIRST_MOD = "first";
    private static final @NotNull String SECOND_MOD = "second";

    private @NotNull Path directory;
    private @NotNull Path path;
    private @NotNull PermissionsFile file;

    @BeforeEach
    void createFile(@TempDir @NotNull Path directory) {
        this.directory = directory;
        this.path      = directory.resolve("userdata").resolve("permissions.json");
        this.file      = new PermissionsFile(this.path);
    }

    private @NotNull Permission createReadFolder(@NotNull String name) {
        return Permission.ofReadFolder(this.directory.resolve(name).toString());
    }

    private @NotNull Permission createReadFile(@NotNull String name) {
        return Permission.ofReadFile(this.directory.resolve(name).toString());
    }

    @Test
    void read_should_find_nothing_in_a_missing_file() throws IOException {
        Assertions.assertEquals(List.of(), this.file.read(FIRST_MOD));

        this.file.remove(FIRST_MOD, Permission.ofNetwork());
        this.file.removeMod(FIRST_MOD);

        Assertions.assertFalse(Files.exists(this.path));
    }

    @Test
    void add_should_keep_the_permissions_of_each_mod_in_order() throws IOException {
        Permission folder = this.createReadFolder("game");
        Permission document = this.createReadFile("map.txt");

        this.file.add(FIRST_MOD, List.of(document, Permission.ofNetwork()));
        this.file.add(SECOND_MOD, List.of(folder));
        this.file.add(FIRST_MOD, List.of(folder));

        PermissionsFile reopened = new PermissionsFile(this.path);

        Assertions.assertEquals(List.of(document, Permission.ofNetwork(), folder), reopened.read(FIRST_MOD));
        Assertions.assertEquals(List.of(folder), reopened.read(SECOND_MOD));
        Assertions.assertEquals(List.of(), reopened.read("third"));
    }

    @Test
    void add_should_keep_only_the_widest_permission() throws IOException {
        Permission folder = this.createReadFolder("game");
        Permission wider = Permission.ofWriteFolder(this.directory.resolve("game").toString());

        this.file.add(FIRST_MOD, List.of(this.createReadFile("game/a.txt"), Permission.ofNetwork()));
        this.file.add(FIRST_MOD, List.of(folder));

        Assertions.assertEquals(List.of(Permission.ofNetwork(), folder), this.file.read(FIRST_MOD));

        this.file.add(FIRST_MOD, List.of(this.createReadFile("game/b.txt")));

        Assertions.assertEquals(List.of(Permission.ofNetwork(), folder), this.file.read(FIRST_MOD));

        this.file.add(FIRST_MOD, List.of(wider));

        Assertions.assertEquals(List.of(Permission.ofNetwork(), wider), this.file.read(FIRST_MOD));
    }

    @Test
    void remove_should_take_only_the_named_permissions() throws IOException {
        Permission folder = this.createReadFolder("game");

        this.file.add(FIRST_MOD, List.of(folder, Permission.ofNetwork()));
        this.file.add(SECOND_MOD, List.of(folder));

        this.file.remove(FIRST_MOD, folder);

        Assertions.assertEquals(List.of(Permission.ofNetwork()), this.file.read(FIRST_MOD));
        Assertions.assertEquals(List.of(folder), this.file.read(SECOND_MOD));

        this.file.removeMod(FIRST_MOD);

        Assertions.assertEquals(List.of(), this.file.read(FIRST_MOD));
        Assertions.assertEquals(List.of(folder), this.file.read(SECOND_MOD));
    }

    @Test
    void a_broken_file_is_neither_read_nor_overwritten() throws IOException {
        Files.createDirectories(this.path.getParent());

        for (String contents : List.of("{", "{\"format\": 2, \"permissions\": []}", "{\"format\": 1}",
                                       "{\"format\": 1, \"permissions\": [{\"mod\": \"first\", \"kind\": \"ALL\"}]}",
                                       "{\"format\": 1, \"permissions\": [{\"kind\": \"NETWORK\"}]}",
                                       "{\"format\": 1, \"permissions\": [{\"mod\": \"first\", \"kind\": \"READ_FOLDER\"}]}",
                                       "{\"format\": 1, \"permissions\": [{\"mod\": \"first\", \"kind\": \"READ_FOLDER\", \"location\": \"maps\"}]}")) {
            Files.writeString(this.path, contents);

            Assertions.assertThrows(IOException.class, () -> this.file.read(FIRST_MOD), contents);
            Assertions.assertThrows(IOException.class, () -> this.file.add(FIRST_MOD, List.of(Permission.ofNetwork())), contents);
            Assertions.assertThrows(IOException.class, () -> this.file.removeMod(FIRST_MOD), contents);
            Assertions.assertEquals(contents, Files.readString(this.path));
        }
    }
}
