package org.fogofwarlabs.sc4j.launcher.ui.mods;

import javafx.scene.control.Button;
import javafx.scene.control.ListView;
import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.install.PermissionsFile;
import org.fogofwarlabs.sc4j.launcher.i18n.LauncherTexts;
import org.fogofwarlabs.sc4j.launcher.ui.*;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.List;

/**
 * Shows what the user allowed a mod for always, with Remove for the selected permission. The next run asks again for a removed one.
 */
public final class ModPermissionsDialog {
    private final @NotNull LauncherShell shell;
    private final @NotNull LauncherTexts texts;

    private final @NotNull PermissionsFile file;
    private final @NotNull String modId;

    private final @NotNull ModalDialog dialog;
    private final @NotNull ListView<Permission> list;
    private final @NotNull Button close;

    /**
     * Creates a {@link ModPermissionsDialog} instance.
     *
     * @param shell the shell that shows the dialog
     * @param texts the launcher texts of the display language
     * @param file  what the user allowed the mods for always
     * @param modId the id of the mod
     */
    public ModPermissionsDialog(@NotNull LauncherShell shell, @NotNull LauncherTexts texts, @NotNull PermissionsFile file, @NotNull String modId) {
        Button remove = ButtonUtils.createButton(texts.get("mods.permissions.remove"), ButtonRole.SECONDARY);

        this.shell = shell;
        this.texts = texts;

        this.file  = file;
        this.modId = modId;

        this.dialog = new ModalDialog(texts.get("mods.permissions.title"), ModalDialog.Width.WIDE);
        this.list   = ListViewUtils.createSunkenListView(ListItemSize.COMPACT);
        this.close  = ButtonUtils.createButton(texts.get("mods.permissions.close"), ButtonRole.SECONDARY);

        this.list.setCellFactory(view -> new ListItemCell<>(this::createItem));
        this.list.setPlaceholder(LabelUtils.createParagraph(texts.get("mods.permissions.empty"), "text-caption"));

        remove.disableProperty().bind(this.list.getSelectionModel().selectedItemProperty().isNull());
        remove.setOnAction(event -> this.remove(this.list.getSelectionModel().getSelectedItem()));
        this.close.setOnAction(event -> this.shell.closeDialog(this.dialog));

        this.dialog.addGrowingContent(this.list);
        this.dialog.setButtons(List.of(remove), this.close, null);
    }

    /**
     * Opens the dialog.
     */
    public void open() {
        this.update();
        this.shell.showDialog(this.dialog);
        this.close.requestFocus();
    }

    private @NotNull ListItem createItem(@NotNull Permission permission) {
        ListItem item = new ListItem(PromptViewUtils.describe(this.texts, permission));
        String location = permission.findLocation();

        return location == null ? item : item.addCaption(PromptViewUtils.escape(location));
    }

    /**
     * Lists the permissions of the file.
     */
    private void update() {
        try {
            this.list.getItems().setAll(this.file.read(this.modId));
        } catch (IOException exception) {
            this.showFailure(exception);
        }
    }

    private void remove(@NotNull Permission permission) {
        try {
            this.file.remove(this.modId, permission);
        } catch (IOException exception) {
            this.showFailure(exception);

            return;
        }

        this.dialog.showMessage(null);
        this.update();
    }

    private void showFailure(@NotNull IOException exception) {
        this.dialog.showMessage(this.texts.format("mods.failed", exception.getMessage()));
    }
}
