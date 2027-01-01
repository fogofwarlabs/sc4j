package org.fogofwarlabs.sc4j.runtime.session;

import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.permission.PermissionDeniedException;
import org.fogofwarlabs.sc4j.base.permission.PermissionStatus;
import org.fogofwarlabs.sc4j.base.permission.PermissionStore;
import org.fogofwarlabs.sc4j.base.prompt.FileChoice;
import org.fogofwarlabs.sc4j.base.prompt.FileChoiceKind;
import org.fogofwarlabs.sc4j.base.prompt.UserPrompt;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Tests a run with {@code --allow all}: every permission is given without a window except SC4J's own files, while file windows and websites
 * still need the launcher.
 */
final class AllowingUserPromptTest {
    @Test
    void ask_should_allow_every_permission_except_sc4js_own_files(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = InstallLayout.of(directory.resolve("install"));
        Path game = Files.createDirectories(directory.resolve("game"));
        PermissionStore store = PermissionStoreUtils.createStore(install, install.getModLayout("example"), List.of(),
                                                                 new AllowingUserPrompt(UserPrompt.unavailable()), Runnable::run);

        Files.writeString(game.resolve("data"), "data");
        Files.createDirectories(install.getUserDataDirectory());

        Assertions.assertEquals("data", LocalFolder.of(game, store).getFile("data").readText());
        Assertions.assertEquals(PermissionStatus.GRANTED, store.getPermissions().request(Permission.ofNetwork()).join());
        Assertions.assertThrows(PermissionDeniedException.class, () -> LocalFolder.of(install.getUserDataDirectory(), store).getFiles());
    }

    @Test
    void windows_should_be_those_of_the_run_without_the_option() {
        AllowingUserPrompt prompt = new AllowingUserPrompt(UserPrompt.unavailable());

        Assertions.assertTrue(prompt.choose(FileChoiceKind.FILE, new FileChoice.Builder().build()).isCompletedExceptionally());
        Assertions.assertTrue(prompt.openWebsite("https://example.org").isCompletedExceptionally());
    }
}
