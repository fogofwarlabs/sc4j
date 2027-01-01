package org.fogofwarlabs.sc4j.engine.mod;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.fogofwarlabs.sc4j.base.permission.PermissionStore;
import org.fogofwarlabs.sc4j.base.permission.Permissions;
import org.fogofwarlabs.sc4j.base.prompt.UserPrompt;
import org.fogofwarlabs.sc4j.base.text.WebAddressUtils;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.net.lobby.FolderLobbyMaps;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.net.access.NetworkAccess;
import org.fogofwarlabs.sc4j.translate.TranslationStatus;
import org.fogofwarlabs.sc4j.translate.Translator;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

/**
 * Holds what a mod host prepared for a mod's run: the validated manifest and pre-run settings, the mod's files, network and permissions, the current
 * locale, the mod's own arguments, a logger, a translator for texts shown to the player, the starter of new runs of the runtime and the work scope of
 * the run. The mod receives it in {@link Mod#load}, and every part of the run reaches it through {@link ModRun#getContext()}; a tool receives it in
 * {@link ModTool#run}.
 * <p>
 * The locale starts as the user's and may change while the run lasts ({@link #setLocale}); the engine application texts
 * ({@link org.fogofwarlabs.sc4j.engine.app.AppTexts}) read it when they are read, and the engine scenes follow its changes ({@link LocaleListener}):
 * the menu scene is built again and the session scene sets the locale of its screen's HUD texts. The current locale may be read on any thread; it
 * is changed, and its listeners are added and removed, on one thread, the client's in a run with a client.
 */
public final class ModContext {
    /**
     * Receives the changes of the current locale.
     */
    @FunctionalInterface
    public interface LocaleListener {
        /**
         * Called after the current locale changed.
         *
         * @param locale the new current locale
         */
        void onLocaleChanged(@NotNull Locale locale);
    }


    private final @NotNull ModManifest manifest;
    private final @NotNull SettingValues settings;

    private final @NotNull ModFiles files;
    private final @NotNull NetworkAccess network;
    private final @NotNull PermissionStore permissions;
    private final @NotNull UserPrompt prompt;

    private volatile @NotNull Locale locale;
    private final @NotNull List<@NotNull LocaleListener> localeListeners;
    private final @NotNull ProgramArguments arguments;

    private final @NotNull Logger logger;
    private final @NotNull Translator translator;
    private final @NotNull RuntimeStarter runtimeStarter;
    private final @NotNull WorkScope work;

    /**
     * Creates a {@link ModContext} instance; only the mod host creates it ({@link ModHost}).
     *
     * @param manifest       the validated manifest
     * @param settings       the validated pre-run settings
     * @param files          the mod's files
     * @param network        the mod's access to sockets of its own
     * @param permissions    what the user decided about places outside the mod's folder and the network
     * @param prompt         asks before a website opens
     * @param locale         the user's locale, the first current locale
     * @param arguments      the mod's own arguments
     * @param logger         the logger of the mod
     * @param translator     the translator of the run
     * @param runtimeStarter the starter of new runs of the runtime with the mod
     * @param work           the work scope of the run, which the mod host closes after the mod
     */
    @ApiStatus.Internal
    public ModContext(@NotNull ModManifest manifest, @NotNull SettingValues settings,
                      @NotNull ModFiles files, @NotNull NetworkAccess network, @NotNull PermissionStore permissions, @NotNull UserPrompt prompt,
                      @NotNull Locale locale, @NotNull ProgramArguments arguments,
                      @NotNull Logger logger, @NotNull Translator translator, @NotNull RuntimeStarter runtimeStarter, @NotNull WorkScope work) {
        this.manifest = manifest;
        this.settings = settings;

        this.files       = files;
        this.network     = network;
        this.permissions = permissions;
        this.prompt      = prompt;

        this.locale          = locale;
        this.localeListeners = new ArrayList<>();
        this.arguments       = arguments;

        this.logger         = logger;
        this.translator     = translator;
        this.runtimeStarter = runtimeStarter;
        this.work           = work;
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
     * ({@link ModRun#saveChangedSettings}). In the run of a tool, a setting without a usable value has none ({@link SettingValues#hasValue}) and
     * the changes are not saved ({@link ModTool}).
     *
     * @return the run's settings
     */
    public @NotNull SettingValues getSettings() {
        return this.settings;
    }

    /**
     * Returns the mod's files: its storage folder (in-game options, maps, replays, saved games, caches), which is its own, and by absolute path any
     * other place, which the user allows when it is first used.
     *
     * @return the mod's files
     */
    public @NotNull ModFiles getFiles() {
        return this.files;
    }

    /**
     * Returns the mod's access to sockets of its own, which the user allows when it is first used. Rooms on the local network
     * ({@link ModRun#createLanRooms()}) and on Beacon.Link ({@link ModServices#findBeaconLink()}) need no permission.
     *
     * @return the mod's access to the network
     */
    public @NotNull NetworkAccess getNetwork() {
        return this.network;
    }

    /**
     * Returns the permissions of the run, to ask ahead or to read what the user decided. Files and sockets check them by themselves. A required mod
     * shares those of the running mod.
     *
     * @return the permissions of the run
     */
    public @NotNull Permissions getPermissions() {
        return this.permissions.getPermissions();
    }

    /**
     * @return the permissions of the run with the right to grant, for the parts of the engine that see the user choose a file
     */
    @ApiStatus.Internal
    public @NotNull PermissionStore getPermissionStore() {
        return this.permissions;
    }

    /**
     * Creates the map folders of the mod, the folders of the engine's default lobby maps
     * ({@link FolderLobbyMaps}): the mod's map folder ({@link ModFiles#getMapsFolder()}), searched
     * with its subfolders, and its subfolder {@value MapFolders#DOWNLOAD_FOLDER} that received maps are saved to.
     *
     * @return the created {@link MapFolders} instance
     */
    public @NotNull MapFolders createMapFolders() {
        return MapFolders.of(List.of(this.files.getMapsFolder()), MapFolders.DOWNLOAD_FOLDER);
    }

    /**
     * Returns the current locale: the user's when the run starts (the language the launcher shows, or the operating system's when the run was
     * started without the launcher), then the last one set ({@link #setLocale}). The mod shows its texts in it where it has them.
     *
     * @return the current locale
     */
    public @NotNull Locale getLocale() {
        return this.locale;
    }

    /**
     * Sets the current locale and tells the listeners ({@link #addLocaleListener}) in the order they were added. A locale equal to the current
     * one changes nothing.
     *
     * @param locale the new current locale
     */
    public void setLocale(@NotNull Locale locale) {
        if (locale.equals(this.locale)) {
            return;
        }

        this.locale = locale;

        for (LocaleListener listener : List.copyOf(this.localeListeners)) {
            listener.onLocaleChanged(locale);
        }
    }

    /**
     * @return the mod's own arguments (the runtime's command line arguments after {@code --}), which only the mod interprets
     */
    public @NotNull ProgramArguments getArguments() {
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
     * Returns the starter of new runs of the runtime with the mod: the commands it creates start the runtime the way the running one was
     * started, with the install, the mod and the mod's files. A run whose host sets none has the unavailable starter
     * ({@link RuntimeStarter#unavailable()}).
     *
     * @return the starter of new runs of the runtime
     */
    public @NotNull RuntimeStarter getRuntimeStarter() {
        return this.runtimeStarter;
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


    /**
     * Asks the user to open a website: the launcher shows the whole address, and the user's browser opens it once the user confirms. Every call asks.
     * The future completes on the blocking lane of the run, like those of the file windows ({@link ModFiles#chooseFile}).
     *
     * @param address the {@code http} or {@code https} address, without a user name
     * @return the future of whether the address was opened, {@code false} also if the run has no window
     * @throws IllegalArgumentException if the address is not such an address
     */
    @OpenToMods("Asks the user.")
    public @NotNull CompletableFuture<@NotNull Boolean> openWebsite(@NotNull String address) {
        return this.prompt.openWebsite(WebAddressUtils.parse(address).toASCIIString()).handleAsync((opened, failure) -> {
            if (failure != null) {
                this.logger.warning("WEBSITE: not opened, {0}", failure.getMessage());
            }

            return failure == null && opened;
        }, this.work.getBlocking());
    }

    /**
     * Adds a listener of the changes of the current locale.
     *
     * @param listener the listener
     */
    public void addLocaleListener(@NotNull LocaleListener listener) {
        this.localeListeners.add(listener);
    }

    /**
     * Removes a listener of the changes of the current locale.
     *
     * @param listener the listener
     */
    public void removeLocaleListener(@NotNull LocaleListener listener) {
        this.localeListeners.remove(listener);
    }
}
