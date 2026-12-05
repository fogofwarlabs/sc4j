package org.fogofwarlabs.sc4j.launcher.app;

import org.fogofwarlabs.sc4j.catalog.mods.ModRelease;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.install.records.InstallationRecords;
import org.fogofwarlabs.sc4j.launcher.catalog.ModCatalog;
import org.fogofwarlabs.sc4j.launcher.catalog.ModEntry;
import org.fogofwarlabs.sc4j.launcher.install.ModInstaller;
import org.fogofwarlabs.sc4j.launcher.install.ModSource;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Executor;

/**
 * Holds the mods of a running launcher's install: the scanned mods folder, the mod selected last and the newer releases of the mods installed
 * from releases. The looks for newer releases run on the background executor of the {@link LauncherServices}, and their results come back on
 * the user interface executor; every method is called on the user interface thread.
 */
public final class InstalledMods {
    private final @NotNull LauncherController controller;
    private final @NotNull LauncherServices services;
    private final @NotNull Executor uiExecutor;

    private @Nullable String problem;
    private @NotNull ModCatalog catalog;

    private @Nullable String selectedJar;

    private @NotNull Map<@NotNull String, @NotNull ModRelease> updates;

    /**
     * Creates an {@link InstalledMods} instance and scans the mods folder.
     *
     * @param controller  the launcher's state, which tells the changes to its listener
     * @param services    the launcher's services
     * @param uiExecutor  runs the results of the looks on the user interface thread
     * @param selectedJar the jar name of the mod selected last, or {@code null} when none was
     */
    InstalledMods(@NotNull LauncherController controller, @NotNull LauncherServices services, @NotNull Executor uiExecutor,
                  @Nullable String selectedJar) {
        this.controller = controller;
        this.services   = services;
        this.uiExecutor = uiExecutor;

        this.problem = null;
        this.catalog = this.scan();

        this.selectedJar = selectedJar;

        this.updates = new LinkedHashMap<>();
    }

    /**
     * @return the mods of the install
     */
    public @NotNull ModCatalog getCatalog() {
        return this.catalog;
    }

    /**
     * @return why the mods folder could not be read, or {@code null} when it could
     */
    public @Nullable String getProblem() {
        return this.problem;
    }

    /**
     * @return the jar name of the mod selected last, or {@code null} when none was
     */
    public @Nullable String getSelectedJar() {
        return this.selectedJar;
    }

    /**
     * Sets the jar name of the selected mod, which the launcher selects again when it lists the mods.
     *
     * @param jarName the jar name
     */
    public void setSelectedJar(@NotNull String jarName) {
        this.selectedJar = jarName;
    }

    /**
     * Finds the newer release of a mod installed from a release.
     *
     * @param jarName the mod's jar name
     * @return the newer release, or {@code null} when none is known
     */
    public @Nullable ModRelease getUpdate(@NotNull String jarName) {
        return this.updates.get(jarName);
    }

    /**
     * @return the tags of the newer releases of the mods installed from releases, by jar name
     */
    public @NotNull Map<@NotNull String, @NotNull String> getUpdateTags() {
        Map<String, String> tags = new LinkedHashMap<>();

        for (Map.Entry<String, ModRelease> update : this.updates.entrySet()) {
            tags.put(update.getKey(), update.getValue().getTag());
        }

        return tags;
    }


    /**
     * Finds the display name of a mod of the install by its id, or the id itself when the install has no such mod.
     *
     * @param modId the mod id
     * @return the display name
     */
    public @NotNull String findName(@NotNull String modId) {
        for (ModEntry entry : this.catalog.getEntries()) {
            ModManifest manifest = entry.getManifest();

            if (manifest != null && manifest.getId().equals(modId)) {
                return this.controller.getTexts().localize(manifest.getName());
            }
        }

        return modId;
    }

    /**
     * Finds the release that a mod was installed from.
     *
     * @param entry the mod
     * @return the release source, or {@code null} when the mod was not installed from a release or the record cannot be read
     */
    public @Nullable ModSource findSource(@NotNull ModEntry entry) {
        try {
            return this.services.getModInstaller().findSource(entry.getJarName());
        } catch (IOException exception) {
            return null;
        }
    }

    /**
     * Scans the mods folder again and tells the listener.
     */
    public void refresh() {
        this.catalog = this.scan();

        this.controller.getListener().onCatalogChanged();
    }

    /**
     * Called after a mod was installed, updated or removed: lists the mods again with that mod selected while it is listed, and looks for
     * newer releases again, as the installed release may be an older one.
     *
     * @param jarName the jar name of the mod
     */
    public void onChanged(@NotNull String jarName) {
        this.updates.remove(jarName);
        this.selectedJar = jarName;

        this.refresh();
        this.checkUpdates();
    }

    /**
     * Looks for newer releases of the mods installed from releases in the background; a repository that cannot be read, or a record that
     * cannot be read, shows none.
     */
    public void checkUpdates() {
        ModCatalog checked = this.catalog;
        ModInstaller installer = this.services.getModInstaller();

        this.services.getBackgroundExecutor().execute(() -> {
            Map<String, ModRelease> found;

            try {
                found = installer.findUpdates(checked);
            } catch (IOException exception) {
                return;
            }

            this.uiExecutor.execute(() -> {
                this.updates = new LinkedHashMap<>(found);

                this.controller.getListener().onModUpdatesChanged();
            });
        });
    }

    private @NotNull ModCatalog scan() {
        InstallLayout install = this.services.getInstall();

        try {
            this.problem = null;

            return ModCatalog.scan(install, InstallationRecords.system(), this.controller.getTexts().getLocale());
        } catch (IOException exception) {
            this.problem = exception.getMessage();

            return ModCatalog.createEmpty(install.getModsDirectory());
        }
    }
}
