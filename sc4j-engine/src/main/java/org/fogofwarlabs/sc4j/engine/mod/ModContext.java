package org.fogofwarlabs.sc4j.engine.mod;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.net.lobby.FolderLobbyMaps;
import org.fogofwarlabs.sc4j.install.ModFiles;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.translate.TranslationStatus;
import org.fogofwarlabs.sc4j.translate.Translator;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Locale;

/**
 * Holds what a mod host prepared for a mod's run: the validated manifest and pre-run settings, the mod's own files, the user's locale, the
 * mod's own arguments, a logger, a translator for texts shown to the player and the work scope of the run. The mod receives it in
 * {@link Mod#load}, and every part of the run reaches it through {@link ModRun#getContext()}.
 */
public final class ModContext {
    private final @NotNull ModManifest manifest;
    private final @NotNull SettingValues settings;
    private final @NotNull ModFiles files;

    private final @NotNull Locale locale;
    private final @NotNull List<@NotNull String> arguments;

    private final @NotNull Logger logger;
    private final @NotNull Translator translator;
    private final @NotNull WorkScope work;

    /**
     * Creates a {@link ModContext} instance; only the mod host creates it ({@link ModHost}).
     *
     * @param manifest   the validated manifest
     * @param settings   the validated pre-run settings
     * @param files      the mod's files
     * @param locale     the user's locale
     * @param arguments  the mod's own arguments, copied
     * @param logger     the logger of the mod
     * @param translator the translator of the run
     * @param work       the work scope of the run, which the mod host closes after the mod
     */
    @ApiStatus.Internal
    public ModContext(@NotNull ModManifest manifest, @NotNull SettingValues settings, @NotNull ModFiles files,
                      @NotNull Locale locale, @NotNull List<@NotNull String> arguments,
                      @NotNull Logger logger, @NotNull Translator translator, @NotNull WorkScope work) {
        this.manifest = manifest;
        this.settings = settings;
        this.files    = files;

        this.locale    = locale;
        this.arguments = List.copyOf(arguments);

        this.logger     = logger;
        this.translator = translator;
        this.work       = work;
    }

    /**
     * @return the validated manifest of the mod
     */
    public @NotNull ModManifest getManifest() {
        return this.manifest;
    }

    /**
     * Returns the run's settings: the validated values of the mod's pre-run settings and of the engine's settings
     * ({@link EngineSettings}) the launcher saved, with the defaults of the settings that have none. They
     * are read by typed key and may change while the run lasts, for example on the mod's options screen; the engine saves the changes
     * ({@link ModRun#saveChangedSettings}).
     *
     * @return the run's settings
     */
    public @NotNull SettingValues getSettings() {
        return this.settings;
    }

    /**
     * Returns the mod's own files: its storage folder (in-game options, maps, replays, saved games, caches), its settings file and its log
     * folder. Every mod has its own, so mods never share files; the storage folder exists when the mod loads.
     *
     * @return the mod's files
     */
    public @NotNull ModFiles getFiles() {
        return this.files;
    }

    /**
     * Creates the map folders of the mod, the folders of the engine's default lobby maps
     * ({@link FolderLobbyMaps}): the mod's map folder ({@link ModFiles#getMapsDirectory()}), searched
     * with its subfolders, and its subfolder {@value MapFolders#DOWNLOAD_FOLDER} that received maps are saved to.
     *
     * @return the created {@link MapFolders} instance
     */
    public @NotNull MapFolders createMapFolders() {
        return MapFolders.of(List.of(this.files.getMapsDirectory()), MapFolders.DOWNLOAD_FOLDER);
    }

    /**
     * Returns the user's locale: the language the launcher shows, or the operating system's when the run was started without the launcher.
     * The mod shows its texts in it where it has them.
     *
     * @return the user's locale
     */
    public @NotNull Locale getLocale() {
        return this.locale;
    }

    /**
     * @return the mod's own arguments (the runtime's command line arguments after {@code --}), which only the mod interprets
     */
    public @NotNull List<@NotNull String> getArguments() {
        return this.arguments;
    }

    /**
     * @return the logger of the mod, writing to the run's log
     */
    public @NotNull Logger getLogger() {
        return this.logger;
    }

    /**
     * Returns the translator of the run: the launcher's translation model when the launcher started the run, else the model the command line
     * names, else a translator that answers every request with
     * {@link TranslationStatus#UNAVAILABLE}. Translations are for display only.
     *
     * @return the translator of the run
     */
    public @NotNull Translator getTranslator() {
        return this.translator;
    }

    /**
     * Returns the work scope of the run: the tasks and threads of the mod's run, which end when the run ends, after {@link Mod#close()}. The
     * client's scope and the game sessions' scopes are its children.
     *
     * @return the work scope of the run
     */
    public @NotNull WorkScope getWork() {
        return this.work;
    }
}
