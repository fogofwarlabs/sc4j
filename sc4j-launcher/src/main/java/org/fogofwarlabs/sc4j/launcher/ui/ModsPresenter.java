package org.fogofwarlabs.sc4j.launcher.ui;

import javafx.scene.control.Button;
import org.fogofwarlabs.sc4j.base.text.WebAddressUtils;
import org.fogofwarlabs.sc4j.catalog.mods.ModRelease;
import org.fogofwarlabs.sc4j.launcher.app.InstalledMods;
import org.fogofwarlabs.sc4j.launcher.app.LauncherController;
import org.fogofwarlabs.sc4j.launcher.app.LauncherServices;
import org.fogofwarlabs.sc4j.launcher.app.RunControl;
import org.fogofwarlabs.sc4j.launcher.catalog.ModCatalog;
import org.fogofwarlabs.sc4j.launcher.catalog.ModEntry;
import org.fogofwarlabs.sc4j.launcher.i18n.LauncherTexts;
import org.fogofwarlabs.sc4j.launcher.install.ModReleaseState;
import org.fogofwarlabs.sc4j.launcher.install.ModSource;
import org.fogofwarlabs.sc4j.launcher.ui.mods.ModArt;
import org.fogofwarlabs.sc4j.launcher.ui.mods.ModPermissionsDialog;
import org.fogofwarlabs.sc4j.launcher.ui.mods.ModReleaseDialogs;
import org.fogofwarlabs.sc4j.launcher.ui.mods.ModsScreen;
import org.fogofwarlabs.sc4j.manifest.ModFolder;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.settings.form.SettingsForm;
import org.jetbrains.annotations.NotNull;

import java.nio.file.Path;

/**
 * Shows the Mods screen of a {@link LauncherWindow} and runs its actions: the mod selected last, the newer releases of the mods, the dialogs
 * that install, update, switch and remove mods ({@link ModReleaseDialogs}), and the start of a run, which asks first if the mod is not known
 * to be its latest release ({@link ModReleaseState}).
 */
final class ModsPresenter {
    private final @NotNull LauncherWindow window;
    private final @NotNull LauncherController controller;
    private final @NotNull LauncherServices services;

    private @NotNull ModsScreen screen;

    /**
     * Creates a {@link ModsPresenter} instance and its Mods screen, in the window's current shell and texts.
     *
     * @param window     the launcher window
     * @param controller the launcher's state and actions
     */
    ModsPresenter(@NotNull LauncherWindow window, @NotNull LauncherController controller) {
        this.window     = window;
        this.controller = controller;
        this.services   = controller.getServices();

        this.screen = this.createScreen();
    }

    /**
     * @return the Mods screen
     */
    @NotNull ModsScreen getScreen() {
        return this.screen;
    }

    /**
     * Builds the Mods screen again, in the window's current shell and texts, with the mods scanned last.
     */
    void rebuild() {
        this.screen = this.createScreen();
    }

    /**
     * Shows the newer releases of the mods on the Mods screen.
     */
    void showUpdates() {
        this.screen.setUpdates(this.controller.getMods().getUpdateTags());
    }

    /**
     * Selects the mod selected last, or the first mod if that one is not listed.
     */
    void selectLastMod() {
        ModCatalog catalog = this.controller.getMods().getCatalog();
        String selectedJar = this.controller.getMods().findSelectedJar();
        ModEntry entry = selectedJar == null ? null : catalog.findByJarName(selectedJar);

        if (entry == null && !catalog.getEntries().isEmpty()) {
            entry = catalog.getEntries().getFirst();
        }

        if (entry != null) {
            this.screen.select(entry);
        }
    }

    private @NotNull ModsScreen createScreen() {
        InstalledMods mods = this.controller.getMods();
        ModCatalog catalog = mods.getCatalog();
        ModsScreen.Actions actions = new ModsScreen.Actions() {
            /**
             * Called when the user selects a mod.
             *
             * @param entry the mod
             */
            @Override
            public void onSelect(@NotNull ModEntry entry) {
                mods.setSelectedJar(entry.getJarName());
            }

            /**
             * Called when the user opens the mods folder.
             */
            @Override
            public void onOpenModsFolder() {
                ModsPresenter.this.services.getOpenFolder().accept(catalog.getModsDirectory());
            }

            /**
             * Called when the user asks to scan the mods folder again.
             */
            @Override
            public void onRefresh() {
                mods.refresh();
                mods.checkUpdates();
            }

            /**
             * Called when the user installs a mod.
             */
            @Override
            public void onInstall() {
                ModsPresenter.this.createReleaseDialogs().openInstall();
            }

            /**
             * Called when the user updates the mod to its newer release.
             *
             * @param entry the mod
             */
            @Override
            public void onUpdate(@NotNull ModEntry entry) {
                ModRelease release = mods.findUpdate(entry.getJarName());

                if (release != null) {
                    ModsPresenter.this.createReleaseDialogs().openUpdate(entry, release);
                }
            }

            /**
             * Called when the user installs another release of the mod, or the installed one again.
             *
             * @param entry the mod
             */
            @Override
            public void onChangeVersion(@NotNull ModEntry entry) {
                ModsPresenter.this.changeVersion(entry);
            }

            /**
             * Called when the user removes the mod.
             *
             * @param entry the mod
             */
            @Override
            public void onRemove(@NotNull ModEntry entry) {
                ModsPresenter.this.createReleaseDialogs().openRemove(entry);
            }

            /**
             * Called when the user presses Run with a valid form.
             *
             * @param entry the mod
             * @param form  the mod's settings form, to be saved before the start
             */
            @Override
            public void onRun(@NotNull ModEntry entry, @NotNull SettingsForm form) {
                ModsPresenter.this.confirmRun(entry, form);
            }

            /**
             * Called when the user copies text, such as the problems of a mod.
             *
             * @param text the text for the clipboard
             */
            @Override
            public void onCopy(@NotNull String text) {
                ModsPresenter.this.window.copy(text);
            }

            /**
             * Called when the user opens the mod's website.
             *
             * @param address the website address of the manifest
             */
            @Override
            public void onOpenWebsite(@NotNull String address) {
                ModsPresenter.this.services.getShowDocument().accept(WebAddressUtils.parse(address).toASCIIString());
            }

            /**
             * Called when the user opens a folder of the mod's storage that its manifest declares.
             *
             * @param entry  the mod
             * @param folder the folder, an entry of the manifest's folders
             */
            @Override
            public void onOpenFolder(@NotNull ModEntry entry, @NotNull ModFolder folder) {
                ModManifest manifest = entry.findManifest();

                if (manifest != null) {
                    Path storage = ModsPresenter.this.services.getInstall().getModLayout(manifest.getId()).resolveFolder(folder.getPath());

                    ModsPresenter.this.services.getOpenFolder().accept(storage);
                }
            }

            /**
             * Called when the user opens what the mod is allowed for always.
             *
             * @param entry the mod
             */
            @Override
            public void onOpenPermissions(@NotNull ModEntry entry) {
                ModsPresenter.this.openPermissions(entry);
            }
        };
        ModsScreen created = new ModsScreen(this.services.getInstall(), catalog, this.window.getTexts(), this.window.getImageScale(),
                                            this.window.getRunning(), actions);

        created.setUpdates(mods.getUpdateTags());

        return created;
    }

    private void openPermissions(@NotNull ModEntry entry) {
        ModManifest manifest = entry.findManifest();

        if (manifest != null) {
            new ModPermissionsDialog(this.window.getShell(), this.window.getTexts(), this.services.getPermissionsFile(), manifest.getId()).open();
        }
    }

    private @NotNull ModReleaseDialogs createReleaseDialogs() {
        InstalledMods mods = this.controller.getMods();

        return new ModReleaseDialogs(this.window.getShell(), this.window.getTexts(), this.services.getModInstaller(), this.services.getModIndex(),
                                     mods::getCatalog, mods::onChanged, this.services.getBackgroundLane());
    }

    /**
     * Opens Change version for a mod installed from a release, or Install mod for another mod, whose release then replaces it.
     *
     * @param entry the mod
     */
    private void changeVersion(@NotNull ModEntry entry) {
        ModReleaseDialogs dialogs = this.createReleaseDialogs();
        ModSource source = this.controller.getMods().findSource(entry);

        if (source != null) {
            dialogs.openVersions(entry, source);
        } else {
            dialogs.openInstall();
        }
    }

    /**
     * Starts a run, after a notice if the mod is not known to be its latest release ({@link RunControl#findUnconfirmedState}). The notice
     * lets the user start anyway.
     *
     * @param entry the mod
     * @param form  the mod's settings form
     */
    private void confirmRun(@NotNull ModEntry entry, @NotNull SettingsForm form) {
        ModManifest manifest = entry.findManifest();
        RunControl runs = this.controller.getRuns();

        if (manifest == null || !runs.canStart(entry)) {
            return;
        }

        ModReleaseState state = runs.findUnconfirmedState(entry);

        if (state == null) {
            this.startRun(entry, form);

            return;
        }

        LauncherTexts texts = this.window.getTexts();
        LauncherShell shell = this.window.getShell();
        ModRelease newer = this.controller.getMods().findUpdate(entry.getJarName());
        boolean older = state == ModReleaseState.OLDER && newer != null;
        ModalDialog dialog = new ModalDialog(texts.get(older ? "run.version.older.title" : "run.version.unreleased.title"));
        Button cancel = ButtonUtils.createButton(texts.get("mods.cancel"), ButtonRole.SECONDARY);
        Button start = ButtonUtils.createButton(texts.get("run.version.start"), ButtonRole.PRIMARY);
        String name = ModArt.getName(entry, texts);
        String text = older ? texts.format("run.version.older", name, manifest.getVersion(), newer.getTag())
                            : texts.format("run.version.unreleased", name, manifest.getVersion());

        dialog.addContent(LabelUtils.createParagraph(text, "text-body"));
        dialog.setButtons(cancel, start);
        cancel.setOnAction(event -> shell.closeDialog(dialog));
        start.setOnAction(event -> {
            runs.confirmVersion(entry);
            shell.closeDialog(dialog);
            this.startRun(entry, form);
        });

        shell.showDialog(dialog);
        cancel.requestFocus();
    }

    /**
     * Starts a run and shows the Run screen; the window is minimized while the runtime runs.
     *
     * @param entry the mod
     * @param form  the mod's settings form
     */
    private void startRun(@NotNull ModEntry entry, @NotNull SettingsForm form) {
        RunControl runs = this.controller.getRuns();

        if (runs.start(entry, form) == null) {
            return;
        }

        this.window.showSection(LauncherShell.Section.RUN);

        if (runs.isRunning()) {
            this.window.getStage().setIconified(true);
        }
    }
}
