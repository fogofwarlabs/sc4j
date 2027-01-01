package org.fogofwarlabs.sc4j.launcher.ui.mods;

import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ListView;
import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.install.PermissionsFile;
import org.fogofwarlabs.sc4j.launcher.i18n.LauncherTexts;
import org.fogofwarlabs.sc4j.launcher.i18n.UiLanguage;
import org.fogofwarlabs.sc4j.launcher.ui.LauncherFxScenario;
import org.fogofwarlabs.sc4j.launcher.ui.LauncherShell;
import org.fogofwarlabs.sc4j.launcher.ui.ThemeUtils;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

/**
 * Tests the dialog of what a mod is allowed for always: it lists the permissions of the mod only, and Remove deletes the selected one from
 * the file.
 */
final class ModPermissionsDialogTest {
    private static final double SCENE_WIDTH = 1280;
    private static final double SCENE_HEIGHT = 800;
    private static final @NotNull String DIALOG_SELECTOR = ".modal-scrim";
    private static final @NotNull LauncherTexts TEXTS = LauncherTexts.of(UiLanguage.ENGLISH);

    @BeforeAll
    static void startToolkit() {
        LauncherFxScenario.startToolkit();
    }

    private static @NotNull LauncherShell createShell(@NotNull InstallLayout install) {
        LauncherShell shell = new LauncherShell(TEXTS, install, 1, section -> {
        }, () -> {
        }, () -> {
        });

        ThemeUtils.apply(new Scene(shell.getRoot(), SCENE_WIDTH, SCENE_HEIGHT), TEXTS.getLanguage());

        return shell;
    }

    @Test
    void remove_should_delete_the_selected_permission_of_the_mod(@TempDir @NotNull Path directory) throws Exception {
        InstallLayout install = InstallLayout.of(directory);
        PermissionsFile file = new PermissionsFile(install.getLauncherFiles().getPermissionsFile());
        Permission folder = Permission.ofReadFolder(directory.resolve("game").toString());

        file.add("example", List.of(folder, Permission.ofNetwork()));
        file.add("other", List.of(Permission.ofNetwork()));

        LauncherFxScenario.run(() -> {
            LauncherShell shell = createShell(install);

            new ModPermissionsDialog(shell, TEXTS, file, "example").open();
            shell.getRoot().applyCss();
            shell.getRoot().layout();

            Node dialog = shell.getRoot().lookup(DIALOG_SELECTOR);
            ListView<?> list = (ListView<?>) dialog.lookup(".list-view");
            Button remove = LauncherFxScenario.findButton(dialog, TEXTS.get("mods.permissions.remove"));

            Assertions.assertEquals(List.of(folder, Permission.ofNetwork()), list.getItems());
            Assertions.assertTrue(remove.isDisabled(), "nothing is selected");

            list.getSelectionModel().select(1);
            remove.fire();

            Assertions.assertEquals(List.of(folder), list.getItems());

            LauncherFxScenario.findButton(dialog, TEXTS.get("mods.permissions.close")).fire();

            Assertions.assertNull(shell.getRoot().lookup(DIALOG_SELECTOR));

            return null;
        });

        Assertions.assertEquals(List.of(folder), file.read("example"));
        Assertions.assertEquals(List.of(Permission.ofNetwork()), file.read("other"));
    }
}
