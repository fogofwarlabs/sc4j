package org.fogofwarlabs.sc4j.engine.mod;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.fogofwarlabs.sc4j.engine.file.GameFileFormat;
import org.fogofwarlabs.sc4j.engine.file.GameFileLibrary;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHostOptions;
import org.fogofwarlabs.sc4j.engine.mod.identity.ModIdentity;
import org.fogofwarlabs.sc4j.engine.resource.ResourceProvider;
import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.SettingsSchema;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValueStore;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesFile;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.fogofwarlabs.sc4j.net.discovery.LanRoomNetwork;
import org.fogofwarlabs.sc4j.net.udp.LanNetwork;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;

/**
 * Holds what a loaded mod's run is given: the mod's context, the mod identity computed for the run, the definition of the mod's games and the
 * games the engine creates from it, the provider of its resources, the formats of its replays and saved games created with the run's
 * identity, the values of its in-game options, and the services of the run. The mod host creates it once the mod is loaded and hands it to the
 * mod's client and tasks; what to start is the separate {@link LaunchRequest}. The replays and the saved games of the mod are
 * listed, stored and read through one {@link GameFileLibrary} each ({@link #getReplays()}, {@link #getSaves()}).
 * <p>
 * The run's settings ({@link ModContext#getSettings()}: the mod's pre-run settings and the engine's) and its options may change while it runs,
 * for example on the mod's options screen. The engine saves what changed in the mod's files by itself ({@link #saveChangedSettings}): the
 * client after each frame and the mod host when the run ends, so a mod only changes the values; {@link #saveSettings} saves both files at once,
 * for a mod that needs them on disk before a step of its own. The values of typed settings ({@link ModHostOptions#getTypedSettings()}) are not
 * saved.
 */
public final class ModRun {
    private final @NotNull ModContext context;
    private final @NotNull ModIdentity identity;

    private final @NotNull GameDefinition gameDefinition;
    private final @Nullable ModPlaybackGames games;
    private final @Nullable ResourceProvider resourceProvider;

    private final @NotNull GameFileLibrary replays;
    private final @NotNull GameFileLibrary saves;

    private final @NotNull SettingValues options;
    private final @NotNull SettingValueStore settingsStore;
    private final @NotNull SettingsSchema savedSettings;
    private final @NotNull SettingValuesFile optionsFile;

    private final @NotNull ModServices services;

    private long savedSettingsChanges;
    private long savedOptionsChanges;

    /**
     * Creates a {@link ModRun} instance; only the mod host creates it ({@link ModHost}).
     *
     * @param context          the mod's context
     * @param identity         the mod identity of the run
     * @param gameDefinition   the definition the mod registered for its games
     * @param games            the games or the playback games the engine creates for the mod, or {@code null} if the mod registered none
     * @param resourceProvider the provider of the mod's resources, or {@code null} if the mod registered none
     * @param replayFormats    the formats of the mod's replays in registration order, copied
     * @param saveFormats      the formats of the mod's saved games in registration order, copied
     * @param options          the values of the mod's in-game options
     * @param settingsStore    where the run's settings are saved: the mod's settings file and the shared one
     * @param savedSettings    the settings whose values are saved; the settings files keep their stored values of all other settings
     * @param optionsFile      where the run's options are saved
     * @param services         the services of the run
     */
    @ApiStatus.Internal
    public ModRun(@NotNull ModContext context, @NotNull ModIdentity identity,
                  @NotNull GameDefinition gameDefinition, @Nullable ModPlaybackGames games, @Nullable ResourceProvider resourceProvider,
                  @NotNull List<@NotNull GameFileFormat<?>> replayFormats, @NotNull List<@NotNull GameFileFormat<?>> saveFormats,
                  @NotNull SettingValues options, @NotNull SettingValueStore settingsStore, @NotNull SettingsSchema savedSettings,
                  @NotNull SettingValuesFile optionsFile,
                  @NotNull ModServices services) {
        this.context  = context;
        this.identity = identity;

        this.gameDefinition   = gameDefinition;
        this.games            = games;
        this.resourceProvider = resourceProvider;

        this.replays = new GameFileLibrary(context.getFiles().getReplaysFolder(), replayFormats);
        this.saves   = new GameFileLibrary(context.getFiles().getSavesFolder(), saveFormats);

        this.options       = options;
        this.settingsStore = settingsStore;
        this.savedSettings = savedSettings;
        this.optionsFile   = optionsFile;

        this.services = services;

        this.savedSettingsChanges = context.getSettings().getChangeCount();
        this.savedOptionsChanges  = options.getChangeCount();
    }

    /**
     * @return the mod's context: manifest, settings, files, locale, arguments, logger and translator
     */
    public @NotNull ModContext getContext() {
        return this.context;
    }

    /**
     * @return the mod identity of the run
     */
    public @NotNull ModIdentity getIdentity() {
        return this.identity;
    }

    /**
     * @return the definition the mod registered for its games; the run creates its games from it
     */
    public @NotNull GameDefinition getGameDefinition() {
        return this.gameDefinition;
    }

    /**
     * @return the mod's games ({@link ModRegistration#registerGames}), or {@code null} if the mod registered none or only playback games
     */
    public @Nullable ModGames findGames() {
        return this.games instanceof ModGames registered ? registered : null;
    }

    /**
     * Returns the games the engine creates for the mod, for a part of the engine that cannot run without them.
     *
     * @return the games
     * @throws ModException if the mod registered none or only playback games
     */
    public @NotNull ModGames requireGames() throws ModException {
        ModGames registered = this.findGames();

        if (registered == null) {
            throw ModException.create("The mod {0} registered no games.", this.context.getManifest().getId());
        }

        return registered;
    }

    /**
     * @return the mod's games or playback games ({@link ModRegistration#registerPlaybackGames}) for its replays, or {@code null} if the mod registered neither
     */
    public @Nullable ModPlaybackGames findPlaybackGames() {
        return this.games;
    }

    /**
     * Returns the games the engine creates for the playback of the mod's replays, for a part of the engine that plays replays back.
     *
     * @return the games or the playback games
     * @throws ModException if the mod registered neither
     */
    public @NotNull ModPlaybackGames requirePlaybackGames() throws ModException {
        ModPlaybackGames registered = this.games;

        if (registered == null) {
            throw ModException.create("The mod {0} registered no games.", this.context.getManifest().getId());
        }

        return registered;
    }

    /**
     * @return the provider of the mod's resources, or {@code null} if the mod registered none
     */
    public @Nullable ResourceProvider findResourceProvider() {
        return this.resourceProvider;
    }

    /**
     * @return the replays of the mod in its replay folder, read and written in its replay formats
     */
    public @NotNull GameFileLibrary getReplays() {
        return this.replays;
    }

    /**
     * @return the saved games of the mod in its save folder, read and written in its save formats
     */
    public @NotNull GameFileLibrary getSaves() {
        return this.saves;
    }

    /**
     * @return the values of the mod's in-game options ({@link ModRegistration#registerOptions}); empty when the mod registered none
     */
    public @NotNull SettingValues getOptions() {
        return this.options;
    }

    /**
     * @return the services of the run, such as its Beacon.Link and its release status
     */
    public @NotNull ModServices getServices() {
        return this.services;
    }


    /**
     * Opens the rooms of the local network for the run's games, at the address of the engine setting {@link EngineSettings#LAN_BIND_ADDRESS} (every
     * interface while it is empty) and the engine's port ({@link LanNetwork#DEFAULT_PORT}). They need no permission of the user.
     *
     * @return the room network, which the caller updates and closes
     */
    public @NotNull LanRoomNetwork createLanRooms() {
        String address = this.context.getSettings().get(EngineSettings.LAN_BIND_ADDRESS);

        if (address.isEmpty()) {
            return new LanRoomNetwork(this.identity);
        }

        return new LanRoomNetwork(this.identity, NetworkAddress.parse(address, LanNetwork.DEFAULT_PORT));
    }

    /**
     * @return {@code true} if the run's settings or options changed since they were read or last saved, {@code false} otherwise
     */
    public boolean hasUnsavedSettings() {
        return this.context.getSettings().getChangeCount() != this.savedSettingsChanges || this.options.getChangeCount() != this.savedOptionsChanges;
    }


    /**
     * Saves the run's settings ({@link ModContext#getSettings()}) to the mod's settings file and, for shared settings, the shared one, and the
     * run's options ({@link #getOptions()}) to the mod's options file, each replaced atomically where the file system allows.
     *
     * @throws IOException if a file cannot be read or written, or the shared settings file is not valid
     */
    @OpenToMods("Writes the settings of the mod.")
    public void saveSettings() throws IOException {
        this.writeSettings();
        this.writeOptions();
    }

    /**
     * Saves what changed since the values were read or last saved: the run's settings to their files when they changed, the run's options to
     * their file when they changed. The engine calls it after each frame of the client and when the run ends. A failed save of a file is tried
     * again after its values change again.
     *
     * @throws IOException if a file cannot be read or written, or the shared settings file is not valid
     */
    @OpenToMods("Writes the settings of the mod.")
    public void saveChangedSettings() throws IOException {
        if (this.context.getSettings().getChangeCount() != this.savedSettingsChanges) {
            this.writeSettings();
        }

        if (this.options.getChangeCount() != this.savedOptionsChanges) {
            this.writeOptions();
        }
    }

    private void writeSettings() throws IOException {
        this.savedSettingsChanges = this.context.getSettings().getChangeCount();

        try {
            this.settingsStore.write(this.savedSettings, this.context.getSettings().toSavedValues());
        } catch (SettingValuesException exception) {
            throw Exceptions.newIOException(exception, "The shared settings file is not valid: {0}", exception.getMessage());
        }
    }

    private void writeOptions() throws IOException {
        this.savedOptionsChanges = this.options.getChangeCount();

        this.optionsFile.write(this.options.toSavedValues());
    }
}
