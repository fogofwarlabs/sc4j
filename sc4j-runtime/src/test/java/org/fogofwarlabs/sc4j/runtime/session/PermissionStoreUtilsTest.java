package org.fogofwarlabs.sc4j.runtime.session;

import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.permission.PermissionPrompt;
import org.fogofwarlabs.sc4j.base.permission.PermissionStore;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.install.ModLayout;
import org.fogofwarlabs.sc4j.install.PermissionsFile;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Tests what a run may do from its start: what the user always allows this mod and what the command line names, without SC4J's own files.
 */
final class PermissionStoreUtilsTest {
    private static final @NotNull String MOD_ID = "example";

    private static @NotNull PermissionStore createStore(@NotNull InstallLayout install, @NotNull List<@NotNull Permission> allowed) {
        ModLayout modLayout = install.getModLayout(MOD_ID);

        return PermissionStoreUtils.createStore(install, modLayout, allowed, PermissionPrompt.unavailable(), Runnable::run);
    }

    @Test
    void create_store_should_grant_what_is_always_allowed_and_what_the_command_line_names(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = InstallLayout.of(directory.resolve("install"));
        Permission game = Permission.ofReadFolder(directory.resolve("game").toString());
        Permission picture = Permission.ofWriteFile(directory.resolve("out.png").toString());
        PermissionsFile file = new PermissionsFile(install.getLauncherFiles().getPermissionsFile());

        file.add(MOD_ID, List.of(game));
        file.add("other", List.of(Permission.ofNetwork()));

        Assertions.assertEquals(List.of(game, picture), createStore(install, List.of(picture)).getGrants());
    }

    @Test
    void create_store_should_not_grant_sc4js_own_files(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = InstallLayout.of(directory.resolve("install"));
        Permission game = Permission.ofReadFolder(directory.resolve("game").toString());
        List<Permission> closed = List.of(Permission.ofReadFolder(directory.toString()), Permission.ofReadFolder(install.getRoot().toString()),
                                          Permission.ofReadFile(install.getLauncherFiles().getPermissionsFile().toString()));

        new PermissionsFile(install.getLauncherFiles().getPermissionsFile()).add(MOD_ID, closed);

        Assertions.assertEquals(List.of(), createStore(install, closed).getGrants());
        Assertions.assertEquals(List.of(game), createStore(install, List.of(closed.getFirst(), game)).getGrants());
    }

    @Test
    void create_store_should_grant_nothing_from_a_broken_file_and_leave_it_as_it_is(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = InstallLayout.of(directory);
        Path file = install.getLauncherFiles().getPermissionsFile();

        Files.createDirectories(file.getParent());
        Files.writeString(file, "broken");

        Assertions.assertEquals(List.of(), createStore(install, List.of()).getGrants());
        Assertions.assertEquals(List.of(Permission.ofNetwork()), createStore(install, List.of(Permission.ofNetwork())).getGrants());
        Assertions.assertEquals("broken", Files.readString(file));
    }
}
