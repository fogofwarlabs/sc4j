package org.fogofwarlabs.sc4j.engine.mod.host;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.app.ClientFactory;
import org.fogofwarlabs.sc4j.engine.file.GameFileContext;
import org.fogofwarlabs.sc4j.engine.file.GameFileFormatFactory;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.mod.*;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplayFormat;
import org.fogofwarlabs.sc4j.engine.resource.ResourceProvider;
import org.fogofwarlabs.sc4j.engine.save.EngineSaveFormat;
import org.fogofwarlabs.sc4j.install.ModFiles;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.settings.SettingsSchema;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingArgumentsUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.regex.Pattern;

/**
 * Collects what a mod registers during {@link Mod#load} until the mod host closes the registration.
 */
final class HostModRegistration implements ModRegistration {
    private static final @NotNull Pattern TASK_NAME_PATTERN = Pattern.compile("[a-z0-9]+(-[a-z0-9]+)*");

    private final @NotNull ModManifest manifest;

    private @Nullable ClientFactory client;
    private final @NotNull Map<@NotNull String, @NotNull HeadlessTask> tasks;
    private ModPlaybackGames.@Nullable Factory games;

    private @Nullable SettingsSchema options;
    private @Nullable SettingsSchema launchOptions;
    private @NotNull Map<@NotNull String, @NotNull String> launchAliases;

    private final @NotNull List<byte @NotNull []> identityData;
    private final GameDefinition.@NotNull Builder gameDefinition;
    private @Nullable ResourceProvider resourceProvider;

    private final @NotNull List<@NotNull GameFileFormatFactory> replayFormats;
    private final @NotNull List<@NotNull GameFileFormatFactory> saveFormats;

    private final @NotNull Map<@NotNull String, @NotNull ModTool> tools;

    private boolean closed;

    /**
     * Creates an open {@link HostModRegistration} instance without registrations.
     *
     * @param manifest the manifest of the mod, whose tools the mod may register
     */
    HostModRegistration(@NotNull ModManifest manifest) {
        this.manifest = manifest;

        this.client = null;
        this.tasks  = new LinkedHashMap<>();
        this.games  = null;

        this.options       = null;
        this.launchOptions = null;
        this.launchAliases = Map.of();

        this.identityData     = new ArrayList<>();
        this.gameDefinition   = new GameDefinition.Builder();
        this.resourceProvider = null;

        this.replayFormats = new ArrayList<>();
        this.saveFormats   = new ArrayList<>();

        this.tools = new LinkedHashMap<>();

        this.closed = false;
    }

    /**
     * @return the registered factory of the client, or {@code null} when the mod registered none
     */
    @Nullable ClientFactory getClient() {
        return this.client;
    }

    /**
     * @return the registered headless tasks by name, in registration order
     */
    @NotNull Map<@NotNull String, @NotNull HeadlessTask> getTasks() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(this.tasks));
    }

    /**
     * @return the registered factory of the games ({@link ModGames.Factory}) or of the playback games, or {@code null} when the mod registered none
     */
    ModPlaybackGames.@Nullable Factory getGames() {
        return this.games;
    }

    /**
     * @return the registered schema of the in-game options, empty when the mod registered none
     */
    @NotNull SettingsSchema getOptions() {
        SettingsSchema current = this.options;

        return current != null ? current : SettingsSchema.EMPTY;
    }

    /**
     * @return the registered schema of the client's launch options, empty when the mod registered none
     */
    @NotNull SettingsSchema getLaunchOptions() {
        SettingsSchema current = this.launchOptions;

        return current != null ? current : SettingsSchema.EMPTY;
    }

    /**
     * @return the setting keys of the registered launch options by alias, empty when the mod registered none
     */
    @NotNull Map<@NotNull String, @NotNull String> getLaunchAliases() {
        return this.launchAliases;
    }

    /**
     * @return the identity data in the order the mod added them
     */
    @NotNull List<byte @NotNull []> getIdentityData() {
        return List.copyOf(this.identityData);
    }

    /**
     * @return the registered resource provider, or {@code null} when the mod registered none
     */
    @Nullable ResourceProvider getResourceProvider() {
        return this.resourceProvider;
    }

    /**
     * @return the factories of the mod's replay formats in registration order
     */
    @NotNull List<@NotNull GameFileFormatFactory> getReplayFormats() {
        return List.copyOf(this.replayFormats);
    }

    /**
     * @return the factories of the mod's save formats in registration order
     */
    @NotNull List<@NotNull GameFileFormatFactory> getSaveFormats() {
        return List.copyOf(this.saveFormats);
    }

    /**
     * @return the registered tools by tool id
     */
    @NotNull Map<@NotNull String, @NotNull ModTool> getTools() {
        return Map.copyOf(this.tools);
    }


    /**
     * Registers the factory of the mod's client: the mod host opens the window and the devices on the engine's client shell, creates the first
     * scene and runs the main loop. A mod registers at most one; without one it runs headless tasks only.
     *
     * @param factory the factory of the client's first scene
     * @throws IllegalStateException if the registration is closed or a client is already registered
     */
    @Override
    public void registerClient(@NotNull ClientFactory factory) {
        this.requireOpen();

        if (this.client != null) {
            throw Exceptions.newIllegalStateException("The mod already registered its client.");
        }

        this.client = factory;
    }

    /**
     * Registers a headless task of the mod. A task of the name of an engine default task replaces it for this mod.
     *
     * @param task the task
     * @throws IllegalArgumentException if the task's name is not lower case letters and digits separated by single hyphens
     * @throws IllegalStateException    if the registration is closed or a task of the name is already registered
     */
    @Override
    public void registerHeadlessTask(@NotNull HeadlessTask task) {
        this.requireOpen();

        String name = task.getName();

        if (!TASK_NAME_PATTERN.matcher(name).matches()) {
            throw Exceptions.newIllegalArgumentException("Invalid task name {0}: expected lower case letters and digits separated by single hyphens.",
                                                         name);
        }

        if (this.tasks.putIfAbsent(name, task) != null) {
            throw Exceptions.newIllegalStateException("The mod already registered its task {0}.", name);
        }
    }

    /**
     * Registers how the engine creates the mod's games, which the engine's default headless tasks and client need. A mod registers at most one of
     * its games and its playback games ({@link #registerPlaybackGames}).
     *
     * @param factory the factory of the mod's games, called once the game definition is built
     * @throws IllegalStateException if the registration is closed or the games or playback games are already registered
     */
    @Override
    public void registerGames(ModGames.@NotNull Factory factory) {
        this.registerGameFactory(factory);
    }

    /**
     * Registers how the engine creates the games of the mod's replays, for a mod whose maps, lobby and network games are its own: the engine then
     * plays the mod's replays back ({@code play-replay}) and runs no other default task or client for it. A mod registers at most one of its games
     * ({@link #registerGames}) and its playback games.
     *
     * @param factory the factory of the mod's playback games, called once the game definition is built
     * @throws IllegalStateException if the registration is closed or the games or playback games are already registered
     */
    @Override
    public void registerPlaybackGames(ModPlaybackGames.@NotNull Factory factory) {
        this.registerGameFactory(factory);
    }

    private void registerGameFactory(ModPlaybackGames.@NotNull Factory factory) {
        this.requireOpen();

        if (this.games != null) {
            throw Exceptions.newIllegalStateException("The mod already registered its games.");
        }

        this.games = factory;
    }

    /**
     * Registers the mod's in-game options: settings of the same model as the pre-run settings, which the mod's options screen changes and the
     * mod host keeps in the mod's options file ({@link ModFiles#getOptionsFile()}). The run holds their values
     * ({@link ModRun#getOptions()}). A mod registers at most one schema; its keys differ from the pre-run and engine settings.
     * <p>
     * A run whose options file is missing or holds values that fail the options' checks takes the defaults; a required option without a
     * default that passes its checks then fails the start of the run.
     *
     * @param options the schema of the options, every required option with a default
     * @throws IllegalStateException if the registration is closed or options are already registered
     */
    @Override
    public void registerOptions(@NotNull SettingsSchema options) {
        this.requireOpen();

        if (this.options != null) {
            throw Exceptions.newIllegalStateException("The mod already registered its options.");
        }

        this.options = options;
    }

    /**
     * Registers the launch options of the mod's client with aliases: typed settings that a run of the client is started with, given as the mod
     * arguments after {@code --} on the runtime's command line ({@code --<key> <value>}, a {@code boolean} option as a flag;
     * {@link SettingArgumentsUtils}), for example a screenshot file or a frame count, where an alias,
     * a short or alternative name such as {@code -h}, stands for its option. The mod host checks the arguments of a client run against them and
     * the run's launch request carries their values ({@link LaunchRequest#getOptions()}); arguments that are no option or alias refuse the launch.
     * A mod registers at most one schema; without one the client reads its arguments itself ({@link ModContext#getArguments()}).
     *
     * @param options the schema of the launch options
     * @param aliases the setting keys of the options by alias, such as {@code help} by {@code -h}
     * @throws IllegalArgumentException if an alias does not start with {@code -}, is an option itself or stands for no option with a command line form
     * @throws IllegalStateException    if the registration is closed or launch options are already registered
     */
    @Override
    public void registerLaunchOptions(@NotNull SettingsSchema options, @NotNull Map<@NotNull String, @NotNull String> aliases) {
        this.requireOpen();

        if (this.launchOptions != null) {
            throw Exceptions.newIllegalStateException("The mod already registered its launch options.");
        }

        SettingArgumentsUtils.checkAliases(options, aliases);

        this.launchOptions = options;
        this.launchAliases = Map.copyOf(aliases);
    }

    /**
     * Registers the code of a command line tool that the manifest declares ({@code tools}); the mod host runs it on request instead of a
     * client or headless task.
     *
     * @param toolId the tool id, an entry of the manifest's {@code tools}
     * @param tool   the tool
     * @throws IllegalArgumentException if the manifest declares no tool with the id
     * @throws IllegalStateException    if the registration is closed or a tool with the id is already registered
     */
    @Override
    public void registerTool(@NotNull String toolId, @NotNull ModTool tool) {
        this.requireOpen();

        if (this.manifest.findTool(toolId) == null) {
            throw Exceptions.newIllegalArgumentException("The manifest of {0} declares no tool {1}.", this.manifest.getId(), toolId);
        }

        if (this.tools.containsKey(toolId)) {
            throw Exceptions.newIllegalStateException("The mod already registered its tool {0}.", toolId);
        }

        this.tools.put(toolId, tool);
    }

    /**
     * Adds data to the mod's identity, for example the build number of external data the mod checked. Two runs connect, replay and compare only when
     * their identities are equal; what to add is the mod's choice.
     *
     * @param data the data, copied
     * @throws IllegalStateException if the registration is closed
     */
    @Override
    public void addIdentityData(byte @NotNull [] data) {
        this.requireOpen();

        this.identityData.add(data.clone());
    }

    /**
     * Registers the provider of the mod's resources; the mod host hands it to the mod's run ({@link ModRun#getResourceProvider()}). A mod
     * registers at most one.
     *
     * @param provider the provider
     * @throws IllegalStateException if the registration is closed or a provider is already registered
     */
    @Override
    public void registerResourceProvider(@NotNull ResourceProvider provider) {
        this.requireOpen();

        if (this.resourceProvider != null) {
            throw Exceptions.newIllegalStateException("The mod already registered a resource provider.");
        }

        this.resourceProvider = provider;
    }

    /**
     * Registers a format of the mod's replays: the engine replay format ({@link EngineReplayFormat}) for a mod without its own, or the mod's
     * own. The mod host creates the format with the run's mod identity, game definition and resources
     * ({@link GameFileContext}) once the registration is closed and hands it to the mod's run
     * ({@link ModRun#getReplayFormats()}, in registration order); a requested replay is found among them ({@link ReplayRequest#find}). A mod
     * without replay format plays no replay from the command line.
     *
     * @param factory the factory of the format
     * @throws IllegalStateException if the registration is closed
     */
    @Override
    public void registerReplayFormat(@NotNull GameFileFormatFactory factory) {
        this.requireOpen();

        this.replayFormats.add(factory);
    }

    /**
     * Registers a format of the mod's saved games: the engine save format ({@link EngineSaveFormat}) for a mod without its own, or the mod's
     * own (one per kind of saved game). The mod host creates the format with the run's mod identity, game definition and resources
     * ({@link GameFileContext}) once the registration is closed and hands it to the mod's run
     * ({@link ModRun#getSaveFormats()}, in registration order).
     *
     * @param factory the factory of the format
     * @throws IllegalStateException if the registration is closed
     */
    @Override
    public void registerSaveFormat(@NotNull GameFileFormatFactory factory) {
        this.requireOpen();

        this.saveFormats.add(factory);
    }

    /**
     * Returns the definition of the mod's games, open while the registration is open: the mod sets its random generator, entity kinds, capacities,
     * slot policies, columns, systems and tick phases on it. The mod host builds the definition when the registration is closed and hands it to the
     * mod's run ({@link ModRun#getGameDefinition()}).
     *
     * @return the open definition builder of the mod's games
     * @throws IllegalStateException if the registration is closed
     */
    @Override
    public GameDefinition.@NotNull Builder getGameDefinition() {
        this.requireOpen();

        return this.gameDefinition;
    }

    /**
     * Builds the definition of the mod's games from what the mod registered; the first call closes the game definition.
     *
     * @return the definition
     * @throws IllegalStateException if a tick phase names a system the mod did not register
     */
    @NotNull GameDefinition buildGameDefinition() {
        return this.gameDefinition.build();
    }

    private void requireOpen() {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The mod registration is closed.");
        }
    }


    /**
     * Closes the registration: later registrations fail.
     */
    void close() {
        this.closed = true;
    }
}
