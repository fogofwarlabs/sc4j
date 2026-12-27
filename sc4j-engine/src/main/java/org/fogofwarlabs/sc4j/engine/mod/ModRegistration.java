package org.fogofwarlabs.sc4j.engine.mod;

import org.fogofwarlabs.sc4j.engine.app.ClientFactory;
import org.fogofwarlabs.sc4j.engine.app.ClientShell;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.file.GameFileContext;
import org.fogofwarlabs.sc4j.engine.file.GameFileFormatFactory;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplayFormat;
import org.fogofwarlabs.sc4j.engine.resource.ResourceProvider;
import org.fogofwarlabs.sc4j.engine.save.EngineSaveFormat;
import org.fogofwarlabs.sc4j.install.ModFiles;
import org.fogofwarlabs.sc4j.manifest.settings.SettingsSchema;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingArgumentsUtils;
import org.jetbrains.annotations.NotNull;

import java.util.Map;

/**
 * Receives what a mod adds to the engine during {@link Mod#load}. The mod host closes the registration when {@link Mod#load} returns; later
 * calls fail.
 * <p>
 * The mod registers the definition of its games ({@link #getGameDefinition()}: random generator, entity kinds and capacities, systems, tick
 * phases and columns), its content ({@link #getContent()}: types, definitions, table columns and modifiers), the {@link ResourceProvider} of its
 * resources, the formats of its replays and saved games, how the engine creates its games ({@link #registerGames}), its client
 * ({@link #registerClient}), its own headless tasks ({@link #registerHeadlessTask}), its in-game options ({@link #registerOptions}), the launch
 * options of its client ({@link #registerLaunchOptions}), the code of the tools its manifest declares, and may add data to its identity.
 * <p>
 * The engine owns the process. A run with a window opens the client's first scene on the engine's
 * {@link ClientShell}; a headless run ({@code --task}) runs a named task: one of the mod's own, or one of the
 * engine's defaults ({@link org.fogofwarlabs.sc4j.engine.mod.task}) for a mod that registered its games.
 */
public interface ModRegistration {
    /**
     * Registers the factory of the mod's client: the mod host opens the window and the devices on the engine's client shell, creates the first
     * scene and runs the main loop. A mod registers at most one; without one it runs headless tasks only.
     *
     * @param factory the factory of the client's first scene
     * @throws IllegalStateException if the registration is closed or a client is already registered
     */
    void registerClient(@NotNull ClientFactory factory);

    /**
     * Registers a headless task of the mod. A task of the name of an engine default task replaces it for this mod.
     *
     * @param task the task
     * @throws IllegalArgumentException if the task's name is not lower case letters and digits separated by single hyphens
     * @throws IllegalStateException    if the registration is closed or a task of the name is already registered
     */
    void registerHeadlessTask(@NotNull HeadlessTask task);

    /**
     * Registers how the engine creates the mod's games, which the engine's default headless tasks and client need. A mod registers at most one of
     * its games and its playback games ({@link #registerPlaybackGames}).
     *
     * @param factory the factory of the mod's games, called once the game definition is built
     * @throws IllegalStateException if the registration is closed or the games or playback games are already registered
     */
    void registerGames(@NotNull ModGames.Factory factory);

    /**
     * Registers how the engine creates the games of the mod's replays, for a mod whose maps, lobby and network games are its own: the engine then
     * plays the mod's replays back ({@code play-replay}) and runs no other default task or client for it. A mod registers at most one of its games
     * ({@link #registerGames}) and its playback games.
     *
     * @param factory the factory of the mod's playback games, called once the game definition is built
     * @throws IllegalStateException if the registration is closed or the games or playback games are already registered
     */
    void registerPlaybackGames(@NotNull ModPlaybackGames.Factory factory);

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
    void registerOptions(@NotNull SettingsSchema options);

    /**
     * Registers the launch options of the mod's client without aliases: typed settings that a run of the client is started with, given as the
     * mod arguments after {@code --} on the runtime's command line ({@code --<key> <value>}, a {@code boolean} option as a flag;
     * {@link SettingArgumentsUtils}), for example a screenshot file or a frame count. The mod
     * host checks the arguments of a client run against them and the run's launch request carries their values
     * ({@link LaunchRequest#getOptions()}); arguments that are no option refuse the launch. A mod registers at most one schema; without one
     * the client reads its arguments itself ({@link ModContext#getArguments()}).
     *
     * @param options the schema of the launch options
     * @throws IllegalStateException if the registration is closed or launch options are already registered
     */
    default void registerLaunchOptions(@NotNull SettingsSchema options) {
        this.registerLaunchOptions(options, Map.of());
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
    void registerLaunchOptions(@NotNull SettingsSchema options, @NotNull Map<@NotNull String, @NotNull String> aliases);

    /**
     * Registers the code of a command line tool that the manifest declares ({@code tools}); the mod host runs it on request instead of a
     * client or headless task.
     *
     * @param toolId the tool id, an entry of the manifest's {@code tools}
     * @param tool   the tool
     * @throws IllegalArgumentException if the manifest declares no tool with the id
     * @throws IllegalStateException    if the registration is closed or a tool with the id is already registered
     */
    void registerTool(@NotNull String toolId, @NotNull ModTool tool);

    /**
     * Adds data to the mod's identity, for example the build number of external data the mod checked. Two runs connect, replay and compare only when
     * their identities are equal; what to add is the mod's choice.
     *
     * @param data the data, copied
     * @throws IllegalStateException if the registration is closed
     */
    void addIdentityData(byte @NotNull [] data);

    /**
     * Registers the provider of the mod's resources; the mod host hands it to the mod's run ({@link ModRun#getResourceProvider()}). A mod
     * registers at most one.
     *
     * @param provider the provider
     * @throws IllegalStateException if the registration is closed or a provider is already registered
     */
    void registerResourceProvider(@NotNull ResourceProvider provider);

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
    void registerReplayFormat(@NotNull GameFileFormatFactory factory);

    /**
     * Registers a format of the mod's saved games: the engine save format ({@link EngineSaveFormat}) for a mod without its own, or the mod's
     * own (one per kind of saved game). The mod host creates the format with the run's mod identity, game definition and resources
     * ({@link GameFileContext}) once the registration is closed and hands it to the mod's run
     * ({@link ModRun#getSaveFormats()}, in registration order).
     *
     * @param factory the factory of the format
     * @throws IllegalStateException if the registration is closed
     */
    void registerSaveFormat(@NotNull GameFileFormatFactory factory);

    /**
     * Returns the definition of the mod's games, open while the registration is open: the mod sets its random generator, entity kinds, capacities,
     * slot policies, columns, systems and tick phases on it. The mod host builds the definition when the registration is closed and hands it to the
     * mod's run ({@link ModRun#getGameDefinition()}).
     *
     * @return the open definition builder of the mod's games
     * @throws IllegalStateException if the registration is closed
     */
    GameDefinition.@NotNull Builder getGameDefinition();

    /**
     * Returns the content of the mod's games, part of the game definition: the mod registers its content kinds and properties, its types
     * with their definitions and the stat modifiers, in a fixed order.
     *
     * @return the open content registry of the mod's games
     * @throws IllegalStateException if the registration is closed
     */
    default @NotNull ContentRegistry getContent() {
        return this.getGameDefinition().getContent();
    }
}
