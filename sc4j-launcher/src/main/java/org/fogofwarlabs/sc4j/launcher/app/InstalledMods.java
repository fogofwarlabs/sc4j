package org.fogofwarlabs.sc4j.launcher.app;

import org.fogofwarlabs.sc4j.catalog.mods.ModRelease;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.install.records.InstallationRecords;
import org.fogofwarlabs.sc4j.launcher.catalog.ModCatalog;
import org.fogofwarlabs.sc4j.launcher.catalog.ModCodeChecker;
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
 * Holds the mods of the launcher's install: the scanned mods folder, the mod selected last and the newer releases of the mods installed
 * from releases.
 * <p>
 * Update checks run on the background lane of the {@link LauncherServices} and deliver their results on the user interface executor.
 * Every method is called on the user interface thread.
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
     * @param controller  the launcher's state, which reports changes to its listener
     * @param services    the launcher's services
     * @param uiExecutor  the executor that runs update check results on the user interface thread
     * @param selectedJar the jar name of the mod selected last, or {@code null} if none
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
     * @return the error message of the last failed mods folder scan, or {@code null} if the scan succeeded
     */
    public @Nullable String findProblem() {
        return this.problem;
    }

    /**
     * @return the jar name of the mod selected last, or {@code null} if none
     */
    public @Nullable String findSelectedJar() {
        return this.selectedJar;
    }

    /**
     * Sets the jar name of the selected mod, which is selected again when the mods are listed.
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
     * @return the newer release, or {@code null} if none is known
     */
    public @Nullable ModRelease findUpdate(@NotNull String jarName) {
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
     * Finds the display name of a mod of the install by its id.
     *
     * @param modId the mod id
     * @return the display name, or the id itself if the install has no such mod
     */
    public @NotNull String findName(@NotNull String modId) {
        for (ModEntry entry : this.catalog.getEntries()) {
            ModManifest manifest = entry.findManifest();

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
     * @return the release source, or {@code null} if the mod was not installed from a release or the record cannot be read
     */
    public @Nullable ModSource findSource(@NotNull ModEntry entry) {
        try {
            return this.services.getModInstaller().findSource(entry.getJarName());
        } catch (IOException exception) {
            return null;
        }
    }

    /**
     * Scans the mods folder again, tells the listener and checks the code of the mods in the background.
     */
    public void refresh() {
        this.catalog = this.scan();

        this.controller.getListener().onCatalogChanged();
        this.checkCode();
    }

    /**
     * Checks the code of the mods in the background and tells the listener if one did not pass. A mod may be started before it is done: the runtime checks it too.
     */
    public void checkCode() {
        ModCatalog scanned = this.catalog;
        ModCodeChecker checker = this.services.getModCodeChecker();

        this.services.getBackgroundLane().execute(() -> {
            ModCatalog checked = scanned.checkCode(checker);

            if (checked == scanned) {
                return;
            }

            this.uiExecutor.execute(() -> {
                if (this.catalog != scanned) {
                    return;
                }

                this.catalog = checked;

                this.controller.getListener().onCatalogChanged();
            });
        });
    }

    /**
     * Called after a mod is installed, updated or removed: selects that mod, scans the mods folder again and checks for newer releases.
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
     * Checks for newer releases of the mods installed from releases in the background and tells the listener.
     * <p>
     * A mod whose repository cannot be read gets no update. If the install records cannot be read, the known updates stay unchanged.
     */
    public void checkUpdates() {
        ModCatalog checked = this.catalog;
        ModInstaller installer = this.services.getModInstaller();

        this.services.getBackgroundLane().execute(() -> {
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
