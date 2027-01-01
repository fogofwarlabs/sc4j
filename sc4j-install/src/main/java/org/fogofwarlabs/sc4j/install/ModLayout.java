package org.fogofwarlabs.sc4j.install;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.nio.file.Path;

/**
 * Resolves the files of one mod in an install ({@link InstallLayout#getModLayout}). Mods never share these files:
 * {@snippet lang = "text":
 * <userdata>/logs/<modId>/                     the runtime logs of the mod's runs
 * <userdata>/mods/<modId>/                     the mod's storage
 * <userdata>/mods/<modId>/settings.json        the pre-run settings the launcher asks for, with the engine's
 * <userdata>/mods/<modId>/options.json         the in-game options the mod registers
 * <userdata>/mods/<modId>/maps/                the maps, with the received ones in maps/downloads
 * <userdata>/mods/<modId>/replays/             the replays
 * <userdata>/mods/<modId>/saves/               the saved games
 * <userdata>/mods/<modId>/cache/               what the mod can build again
 *}
 */
public final class ModLayout {
    /**
     * The pre-run settings file in the mod's storage folder.
     */
    public static final @NotNull String SETTINGS_FILE = "settings.json";
    /**
     * The in-game options file in the mod's storage folder.
     */
    public static final @NotNull String OPTIONS_FILE = "options.json";
    /**
     * The map folder in the mod's storage folder.
     */
    public static final @NotNull String MAPS_FOLDER = "maps";
    /**
     * The replay folder in the mod's storage folder.
     */
    public static final @NotNull String REPLAYS_FOLDER = "replays";
    /**
     * The saved game folder in the mod's storage folder.
     */
    public static final @NotNull String SAVES_FOLDER = "saves";
    /**
     * The cache folder in the mod's storage folder.
     */
    public static final @NotNull String CACHE_FOLDER = "cache";

    private static final @NotNull String LOG_FOLDER = "logs";
    private static final @NotNull String STORAGE_FOLDER = "mods";

    private final @NotNull String modId;

    private final @NotNull Path settingsFile;
    private final @NotNull Path logDirectory;
    private final @NotNull Path storageDirectory;

    /**
     * Creates a {@link ModLayout} instance.
     *
     * @param userData the absolute, normalized user data folder of the install
     * @param modId    the mod id
     * @throws IllegalArgumentException if the mod id is not one folder name
     */
    ModLayout(@NotNull Path userData, @NotNull String modId) {
        Path storage = userData.resolve(STORAGE_FOLDER);
        Path modStorage = FolderPathUtils.resolve(storage, modId);

        if (!storage.equals(modStorage.getParent())) {
            throw Exceptions.newIllegalArgumentException("A mod id is one folder name: {0}", modId);
        }

        this.modId = modId;

        this.settingsFile     = modStorage.resolve(SETTINGS_FILE);
        this.logDirectory     = userData.resolve(LOG_FOLDER).resolve(modId);
        this.storageDirectory = modStorage;
    }

    /**
     * Creates a {@link ModLayout} instance with every location given.
     *
     * @param modId            the mod id
     * @param settingsFile     the absolute, normalized settings file
     * @param logDirectory     the absolute, normalized log folder
     * @param storageDirectory the absolute, normalized storage folder
     */
    private ModLayout(@NotNull String modId, @NotNull Path settingsFile, @NotNull Path logDirectory, @NotNull Path storageDirectory) {
        this.modId = modId;

        this.settingsFile     = settingsFile;
        this.logDirectory     = logDirectory;
        this.storageDirectory = storageDirectory;
    }

    /**
     * @return the mod id
     */
    public @NotNull String getModId() {
        return this.modId;
    }

    /**
     * @return {@code <userdata>/mods/<modId>/settings.json}, the values of the pre-run settings of the mod
     */
    public @NotNull Path getSettingsFile() {
        return this.settingsFile;
    }

    /**
     * @return {@code <userdata>/logs/<modId>}, the log folder of the mod's runs
     */
    public @NotNull Path getLogDirectory() {
        return this.logDirectory;
    }

    /**
     * @return {@code <userdata>/mods/<modId>}, the storage folder of the mod
     */
    public @NotNull Path getStorageDirectory() {
        return this.storageDirectory;
    }

    /**
     * @return {@code <storage>/options.json}, the values of the in-game options of the mod
     */
    public @NotNull Path getOptionsFile() {
        return this.storageDirectory.resolve(OPTIONS_FILE);
    }

    /**
     * @return {@code <storage>/maps}, the map folder of the mod
     */
    public @NotNull Path getMapsDirectory() {
        return this.storageDirectory.resolve(MAPS_FOLDER);
    }

    /**
     * @return {@code <storage>/replays}, the replay folder of the mod
     */
    public @NotNull Path getReplaysDirectory() {
        return this.storageDirectory.resolve(REPLAYS_FOLDER);
    }

    /**
     * @return {@code <storage>/saves}, the saved game folder of the mod
     */
    public @NotNull Path getSavesDirectory() {
        return this.storageDirectory.resolve(SAVES_FOLDER);
    }

    /**
     * @return {@code <storage>/cache}, the folder of what the mod can build again
     */
    public @NotNull Path getCacheDirectory() {
        return this.storageDirectory.resolve(CACHE_FOLDER);
    }


    /**
     * Creates a {@link ModLayout} instance that copies this one with another pre-run settings file.
     *
     * @param settingsFile the settings file, made absolute and normalized
     * @return the created {@link ModLayout} instance
     */
    public @NotNull ModLayout withSettingsFile(@NotNull Path settingsFile) {
        return new ModLayout(this.modId, settingsFile.toAbsolutePath().normalize(), this.logDirectory, this.storageDirectory);
    }

    /**
     * Creates a {@link ModLayout} instance that copies this one with another log folder.
     *
     * @param logDirectory the log folder, made absolute and normalized
     * @return the created {@link ModLayout} instance
     */
    public @NotNull ModLayout withLogDirectory(@NotNull Path logDirectory) {
        return new ModLayout(this.modId, this.settingsFile, logDirectory.toAbsolutePath().normalize(), this.storageDirectory);
    }

    /**
     * Creates a {@link ModLayout} instance that copies this one with another storage folder; the storage files and folders move with it.
     *
     * @param storageDirectory the storage folder, made absolute and normalized
     * @return the created {@link ModLayout} instance
     */
    public @NotNull ModLayout withStorageDirectory(@NotNull Path storageDirectory) {
        return new ModLayout(this.modId, this.settingsFile, this.logDirectory, storageDirectory.toAbsolutePath().normalize());
    }


    /**
     * Resolves a path inside the storage folder.
     *
     * @param relativePath the relative path with {@code /} separators, such as {@code replays/last-game.sc4r}
     * @return the absolute, normalized path inside the storage folder
     * @throws IllegalArgumentException if the path is absolute, invalid or leaves the storage folder
     */
    public @NotNull Path resolve(@NotNull String relativePath) {
        return FolderPathUtils.resolve(this.storageDirectory, relativePath);
    }

    /**
     * Resolves a folder of the storage that the mod's manifest declares.
     *
     * @param folderPath the folder's path, an entry of the manifest's {@code folders}
     * @return the absolute, normalized folder inside the storage folder
     * @throws IllegalArgumentException if the path does not name a folder inside the storage folder
     */
    public @NotNull Path resolveFolder(@NotNull String folderPath) {
        Path resolved = this.resolve(folderPath);

        if (resolved.equals(this.storageDirectory)) {
            throw Exceptions.newIllegalArgumentException("A folder of {0} must lie inside its storage folder: {1}", this.modId, folderPath);
        }

        return resolved;
    }
}
