package org.fogofwarlabs.sc4j.engine.mod;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.file.GameFileFormat;
import org.fogofwarlabs.sc4j.engine.file.GameRecording;
import org.fogofwarlabs.sc4j.engine.file.SavedGame;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.mod.identity.ModIdentity;
import org.fogofwarlabs.sc4j.engine.resource.ResourceProvider;
import org.fogofwarlabs.sc4j.install.ModFiles;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValueStore;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesFile;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Holds what a loaded mod's run is given: the mod's context, the mod identity computed for the run, the definition of the mod's games and the
 * games the engine creates from it, the provider of its resources, the formats of its replays and saved games created with the run's
 * identity, the values of its in-game options, and the services of the run. The mod host creates it once the mod is loaded and hands it to the
 * mod's client, headless tasks and tools; what to start is the separate {@link LaunchRequest}. The first replay format is the one the mod
 * records in ({@link #findRecordingFormat()}), and a recorded replay is written to the mod's replay folder under a name of that format
 * ({@link #writeReplay}). The first save format is the one the mod saves games in ({@link #writeSave}, to the mod's save folder); a saved game
 * is read through the save format that recognizes it ({@link #readSave}).
 * <p>
 * The run's settings ({@link ModContext#getSettings()}: the mod's pre-run settings and the engine's) and its options may change while it runs,
 * for example on the mod's options screen. The engine saves what changed in the mod's files by itself ({@link #saveChangedSettings}): the
 * client after each frame and the mod host when the run ends, so a mod only changes the values; {@link #saveSettings} saves both files at once,
 * for a mod that needs them on disk before a step of its own.
 */
public final class ModRun {
    private static final char FILE_EXTENSION_SEPARATOR = '.';

    private final @NotNull ModContext context;
    private final @NotNull ModIdentity identity;

    private final @NotNull GameDefinition gameDefinition;
    private final @Nullable ModPlaybackGames games;
    private final @Nullable ResourceProvider resourceProvider;

    private final @NotNull List<@NotNull GameFileFormat<?>> replayFormats;
    private final @NotNull List<@NotNull GameFileFormat<?>> saveFormats;

    private final @NotNull SettingValues options;
    private final @NotNull SettingValueStore settingsStore;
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
     * @param optionsFile      where the run's options are saved
     * @param services         the services of the run
     */
    @ApiStatus.Internal
    public ModRun(@NotNull ModContext context, @NotNull ModIdentity identity,
                  @NotNull GameDefinition gameDefinition, @Nullable ModPlaybackGames games, @Nullable ResourceProvider resourceProvider,
                  @NotNull List<@NotNull GameFileFormat<?>> replayFormats, @NotNull List<@NotNull GameFileFormat<?>> saveFormats,
                  @NotNull SettingValues options, @NotNull SettingValueStore settingsStore, @NotNull SettingValuesFile optionsFile,
                  @NotNull ModServices services) {
        this.context  = context;
        this.identity = identity;

        this.gameDefinition   = gameDefinition;
        this.games            = games;
        this.resourceProvider = resourceProvider;

        this.replayFormats = List.copyOf(replayFormats);
        this.saveFormats   = List.copyOf(saveFormats);

        this.options       = options;
        this.settingsStore = settingsStore;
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
    public @Nullable ResourceProvider getResourceProvider() {
        return this.resourceProvider;
    }

    /**
     * @return the formats of the mod's replays in registration order, created with the run's mod identity; the first is the one the mod records
     */
    public @NotNull List<@NotNull GameFileFormat<?>> getReplayFormats() {
        return this.replayFormats;
    }

    /**
     * @return the format the mod records its replays in, the first of {@link #getReplayFormats()}, or {@code null} if the mod registered none
     */
    public @Nullable GameFileFormat<?> findRecordingFormat() {
        return this.replayFormats.isEmpty() ? null : this.replayFormats.getFirst();
    }

    /**
     * @return the formats of the mod's saved games in registration order, created with the run's mod identity
     */
    public @NotNull List<@NotNull GameFileFormat<?>> getSaveFormats() {
        return this.saveFormats;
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
     * Writes a recorded replay to the mod's replay folder ({@link ModFiles#getReplaysDirectory()}), created when missing. The file name is the
     * base name with the file name extension of the format the mod records in ({@link #findRecordingFormat()}); a file of the name is replaced.
     *
     * @param recording the recording, created by the format the mod records in ({@link GameFileFormat#createRecording})
     * @param baseName  the file name without the extension, such as {@code game-1}
     * @return the file name of the written replay in the replay folder, such as {@code game-1.sc4r}
     * @throws IOException           if the file cannot be written
     * @throws IllegalStateException if the mod registered no replay format
     */
    public @NotNull String writeReplay(@NotNull GameRecording recording, @NotNull String baseName) throws IOException {
        GameFileFormat<?> format = this.findRecordingFormat();

        if (format == null) {
            throw Exceptions.newIllegalStateException("The mod {0} registered no replay format.", this.context.getManifest().getId());
        }

        return writeFile(this.context.getFiles().getReplaysDirectory(), baseName, format, recording.write());
    }

    /**
     * Saves a game to the mod's save folder ({@link ModFiles#getSavesDirectory()}), created when missing, in the first of the run's save formats
     * ({@link GameFileFormat#writeSave}). The file name is the base name with the file name extension of that format; a file of the name is
     * replaced.
     *
     * @param game     the game, between two ticks
     * @param baseName the file name without the extension, such as {@code save-1}
     * @return the file name of the written saved game in the save folder, such as {@code save-1.sc4s}
     * @throws IOException              if the file cannot be written
     * @throws IllegalStateException    if the mod registered no save format, its first one saves no games, or the game cannot be saved
     * @throws IllegalArgumentException if the format cannot write the game's setup
     */
    public @NotNull String writeSave(@NotNull Game game, @NotNull String baseName) throws IOException {
        String modId = this.context.getManifest().getId();

        if (this.saveFormats.isEmpty()) {
            throw Exceptions.newIllegalStateException("The mod {0} registered no save format.", modId);
        }

        GameFileFormat<?> format = this.saveFormats.getFirst();
        byte[] contents = format.writeSave(game);

        if (contents == null) {
            throw Exceptions.newIllegalStateException("The save format {0} of the mod {1} saves no games.", format.getName(), modId);
        }

        return writeFile(this.context.getFiles().getSavesDirectory(), baseName, format, contents);
    }

    /**
     * Reads a saved game through the first of the run's save formats that recognizes its contents ({@link GameFileFormat#find},
     * {@link GameFileFormat#readSave}).
     *
     * @param file the file of the saved game, such as one in the mod's save folder
     * @return the read saved game
     * @throws IOException if the file cannot be read, no save format of the run loads it, or it is no readable saved game of that format
     */
    public @NotNull SavedGame readSave(@NotNull Path file) throws IOException {
        byte[] contents = Files.readAllBytes(file);
        GameFileFormat<?> format = GameFileFormat.find(this.saveFormats, contents);
        SavedGame saved = format != null ? format.readSave(contents) : null;

        if (saved == null) {
            throw Exceptions.newIOException("The mod {0} has no save format that loads {1}.", this.context.getManifest().getId(), file);
        }

        return saved;
    }

    private static @NotNull String writeFile(@NotNull Path folder, @NotNull String baseName,
                                             @NotNull GameFileFormat<?> format, byte @NotNull [] contents) throws IOException {
        String name = baseName + FILE_EXTENSION_SEPARATOR + format.getFileExtension();

        Files.createDirectories(folder);
        Files.write(folder.resolve(name), contents);

        return name;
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
            this.settingsStore.write(this.context.getSettings().toSavedValues());
        } catch (SettingValuesException exception) {
            throw Exceptions.newIOException(exception, "The shared settings file is not valid: {0}", exception.getMessage());
        }
    }

    private void writeOptions() throws IOException {
        this.savedOptionsChanges = this.options.getChangeCount();

        this.optionsFile.write(this.options.toSavedValues());
    }
}
