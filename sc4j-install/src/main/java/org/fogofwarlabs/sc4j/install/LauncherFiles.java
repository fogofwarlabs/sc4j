package org.fogofwarlabs.sc4j.install;

import org.jetbrains.annotations.NotNull;

import java.nio.file.Path;

/**
 * Resolves the files of the launcher in an install ({@link InstallLayout#getLauncherFiles()}):
 * {@snippet lang = "text":
 * <userdata>/launcher.json       the launcher's own settings
 * <userdata>/mod-sources.json    the repository and release of each mod installed from a release
 * <userdata>/permissions.json    what the user allowed the mods for always
 * <userdata>/run/                the link sockets of the running launchers
 * <install>/.cache/update/       the downloads of a launcher update or a mod install, emptied at the launcher's start but for the updater's log
 *}
 */
public final class LauncherFiles {
    private static final @NotNull String SETTINGS_FILE = "launcher.json";
    private static final @NotNull String MOD_SOURCES_FILE = "mod-sources.json";
    private static final @NotNull String PERMISSIONS_FILE = "permissions.json";
    private static final @NotNull String RUN_FOLDER = "run";

    private static final @NotNull String CACHE_FOLDER = ".cache";
    private static final @NotNull String UPDATE_FOLDER = "update";

    private final @NotNull Path settingsFile;
    private final @NotNull Path modSourcesFile;
    private final @NotNull Path permissionsFile;
    private final @NotNull Path runDirectory;

    private final @NotNull Path updateDirectory;

    /**
     * Creates a {@link LauncherFiles} instance.
     *
     * @param root     the absolute, normalized install folder
     * @param userData the absolute, normalized user data folder of the install
     */
    LauncherFiles(@NotNull Path root, @NotNull Path userData) {
        this.settingsFile    = userData.resolve(SETTINGS_FILE);
        this.modSourcesFile  = userData.resolve(MOD_SOURCES_FILE);
        this.permissionsFile = userData.resolve(PERMISSIONS_FILE);
        this.runDirectory    = userData.resolve(RUN_FOLDER);

        this.updateDirectory = root.resolve(CACHE_FOLDER).resolve(UPDATE_FOLDER);
    }

    /**
     * @return {@code <userdata>/launcher.json}, the launcher's own settings
     */
    public @NotNull Path getSettingsFile() {
        return this.settingsFile;
    }

    /**
     * @return {@code <userdata>/mod-sources.json}, the repository and release of each mod installed from a release
     */
    public @NotNull Path getModSourcesFile() {
        return this.modSourcesFile;
    }

    /**
     * @return {@code <userdata>/permissions.json}, what the user allowed the mods for always ({@link PermissionsFile})
     */
    public @NotNull Path getPermissionsFile() {
        return this.permissionsFile;
    }

    /**
     * @return {@code <userdata>/run}, the folder of the link sockets of the running launchers
     */
    public @NotNull Path getRunDirectory() {
        return this.runDirectory;
    }

    /**
     * @return {@code <install>/.cache/update}, the folder of the downloads of a launcher update or a mod install
     */
    public @NotNull Path getUpdateDirectory() {
        return this.updateDirectory;
    }
}
