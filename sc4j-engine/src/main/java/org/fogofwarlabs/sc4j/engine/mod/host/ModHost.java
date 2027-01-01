package org.fogofwarlabs.sc4j.engine.mod.host;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.app.ClientFactory;
import org.fogofwarlabs.sc4j.engine.app.ClientShell;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.app.scene.StandardClientFactory;
import org.fogofwarlabs.sc4j.engine.client.host.ClientUserPrompt;
import org.fogofwarlabs.sc4j.engine.client.platform.ClientPlatform;
import org.fogofwarlabs.sc4j.engine.file.GameFileContext;
import org.fogofwarlabs.sc4j.engine.file.GameFileFormat;
import org.fogofwarlabs.sc4j.engine.file.GameFileFormatFactory;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.mod.*;
import org.fogofwarlabs.sc4j.engine.mod.identity.ModIdentity;
import org.fogofwarlabs.sc4j.engine.mod.task.NetworkGameTask;
import org.fogofwarlabs.sc4j.engine.mod.task.NetworkTestTask;
import org.fogofwarlabs.sc4j.engine.mod.task.PlayReplayTask;
import org.fogofwarlabs.sc4j.engine.mod.task.SimulateTask;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.ModToolEntry;
import org.fogofwarlabs.sc4j.manifest.settings.SettingDefinition;
import org.fogofwarlabs.sc4j.manifest.settings.SettingsSchema;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingArgumentsUtils;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesFile;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.*;

/**
 * Runs one mod in the process, independent of a command line, a launcher or a window. {@link #open} boots the mod:
 * <ol>
 * <li>check the manifest's engine version, resolve the mod's files ({@link ModHostOptions#findModLayout()}) and read the run's settings
 * ({@link ModManifest#getRunSettings()}) for the run's player locale;</li>
 * <li>create the storage folder, open the mod's class loaders and create the mod ({@link ModSource}); its class loader becomes the thread's context
 * class loader;</li>
 * <li>open the run's work scope and permissions, and ask the user in one window for the places outside that links directly in the storage folder lead
 * to;</li>
 * <li>{@link Mod#load} with the {@link ModContext} of the run;</li>
 * <li>build the game definition, create the mod's games, read the mod's in-game options, compute the mod identity, create the replay and save formats
 * with it and hand everything to the {@link ModRun}.</li>
 * </ol>
 * Then the caller asks for a launch ({@link #launch}: a task, or the run's client on the engine's {@link ClientShell}), and {@link #close} shuts
 * down in the reverse order of the boot. A failed boot releases what it opened before it throws. The tasks of a run are the mod's own and, for a mod
 * that registered its games, the engine's defaults ({@link org.fogofwarlabs.sc4j.engine.mod.task}) that the mod does not replace.
 * <p>
 * {@link #runTool} runs a tool of the manifest without the mod: the same steps up to the context, with the tool created in place of the mod, then the
 * tool and the shutdown.
 */
public final class ModHost implements AutoCloseable {
    private static final @NotNull Logger LOGGER = Logger.of(ModHost.class);

    /**
     * Boots a mod.
     *
     * @param source  the mod
     * @param options what the mod runs with
     * @return the created {@link ModHost} instance with the mod's run
     * @throws ModException           if the mod needs another engine, a required mod is missing, or the mod cannot be loaded, refuses the run or is invalid
     * @throws IOException            if the settings files cannot be read or written, or the storage folder cannot be created
     * @throws SettingValuesException if a required setting has no value, or a saved or typed one is invalid; every problem is logged
     */
    public static @NotNull ModHost open(@NotNull ModSource source, @NotNull ModHostOptions options) throws ModException,
                                                                                                           IOException,
                                                                                                           SettingValuesException {
        ModBoot boot = ModBoot.open(source, options);

        try {
            return boot(source, options, boot);
        } catch (ModException | IOException | SettingValuesException | RuntimeException | Error exception) {
            boot.close();

            throw exception;
        }
    }

    /**
     * Runs a tool of a mod to its end and closes what the run opened. The mod is neither created nor loaded. A setting without a usable value has
     * none, also when it is required; the problems of unusable values are logged. Changed settings are not saved.
     *
     * @param source  the mod
     * @param options what the tool runs with; the tool reads its arguments from the context ({@link ModContext#getArguments()})
     * @param toolId  the id of an entry of the manifest's {@code tools}
     * @return the tool's exit status, {@code 0} for success
     * @throws ModException           if the mod needs another engine or has no such tool, a required mod is missing, or the tool cannot be created,
     *                                refuses its arguments or fails
     * @throws IOException            if the settings files cannot be read or written, or the storage folder cannot be created
     * @throws SettingValuesException if a settings file is not in the settings value format or a typed setting is invalid; every problem is logged
     */
    public static int runTool(@NotNull ModSource source, @NotNull ModHostOptions options, @NotNull String toolId) throws ModException,
                                                                                                                         IOException,
                                                                                                                         SettingValuesException {
        try (ModBoot boot = ModBoot.open(source, options)) {
            ModManifest manifest = source.getManifest();
            ModToolEntry entry = manifest.findTool(toolId);

            if (entry == null) {
                throw ModException.create("The mod {0} has no tool {1}.", manifest.getId(), toolId);
            }

            SettingValues settings = boot.readUsableSettings();
            LoadedMod loaded = boot.load();
            ModTool tool = source.createTool(loaded.getClassLoader(), entry);
            ModContext context = boot.openContext(settings, loaded, tool.getClass());

            LOGGER.info("TOOL: {0} {1}", toolId, context.getArguments());

            return tool.run(context);
        }
    }

    private static @NotNull ModHost boot(@NotNull ModSource source, @NotNull ModHostOptions options, @NotNull ModBoot boot) throws ModException,
                                                                                                                                   IOException,
                                                                                                                                   SettingValuesException {
        ModManifest manifest = source.getManifest();
        SettingValues settings = boot.readSettings();
        LoadedMod loaded = boot.load();
        Mod mod = source.createMod(loaded.getClassLoader());
        ModContext context = boot.openContext(settings, loaded, mod.getClass());
        HostModRegistration registration = loadMod(mod, context);

        boot.addShutdownStep(mod::close);

        GameDefinition gameDefinition = buildGameDefinition(registration);
        ModPlaybackGames games = createGames(registration, gameDefinition);
        SettingValuesFile optionsFile = new SettingValuesFile(boot.getLayout().getOptionsFile());
        SettingValues optionValues = readOptions(registration.getOptions().withLocale(options.getLocale()), manifest, optionsFile);
        List<byte[]> identityData = new ArrayList<>(loaded.getRequirementData());

        identityData.addAll(registration.getIdentityData());

        ModIdentity identity = ModIdentity.create(EngineVersion.CURRENT, manifest, source.computeContentDigest(), identityData);

        LOGGER.info("IDENTITY: {0}", identity.describe());

        GameFileContext fileContext = new GameFileContext(identity, gameDefinition, registration.findResourceProvider());
        List<GameFileFormat<?>> replayFormats = new ArrayList<>();
        List<GameFileFormat<?>> saveFormats = new ArrayList<>();

        try {
            for (GameFileFormatFactory factory : registration.getReplayFormats()) {
                replayFormats.add(factory.createFormat(fileContext));
            }

            for (GameFileFormatFactory factory : registration.getSaveFormats()) {
                saveFormats.add(factory.createFormat(fileContext));
            }
        } catch (RuntimeException | LinkageError exception) {
            throw ModException.create(exception, "The mod failed to create its formats: {0}", exception.toString());
        }

        ModRun run = new ModRun(context, identity, gameDefinition, games, registration.findResourceProvider(), replayFormats, saveFormats,
                                optionValues, boot.getSettingsStore(), boot.getTypedSettings().getSavedSettings(), optionsFile,
                                createServices(options, identity));

        boot.addShutdownStep(run::saveChangedSettings);

        return new ModHost(boot, run, registration, options.findClientPlatform(), options.getUserPrompt());
    }

    private static @NotNull HostModRegistration loadMod(@NotNull Mod mod, @NotNull ModContext context) throws ModException {
        HostModRegistration registration = new HostModRegistration();

        try {
            mod.load(context, registration);
        } catch (ModException exception) {
            Throwable cause = exception.getCause();

            throw cause == null ? ModException.create("The mod refused the run: {0}", exception.getMessage())
                                : ModException.create(cause, "The mod refused the run: {0}", exception.getMessage());
        } catch (RuntimeException | LinkageError exception) {
            throw ModException.create(exception, "The mod failed to load: {0}", exception.toString());
        } finally {
            registration.close();
        }

        return registration;
    }

    private static @NotNull GameDefinition buildGameDefinition(@NotNull HostModRegistration registration) throws ModException {
        try {
            return registration.buildGameDefinition();
        } catch (IllegalStateException exception) {
            throw ModException.create(exception, "The mod registered an invalid simulation: {0}", exception.getMessage());
        }
    }

    private static @Nullable ModPlaybackGames createGames(@NotNull HostModRegistration registration, @NotNull GameDefinition definition) throws ModException {
        ModPlaybackGames.Factory factory = registration.findGames();

        if (factory == null) {
            return null;
        }

        try {
            return factory.create(definition);
        } catch (RuntimeException | LinkageError exception) {
            throw ModException.create(exception, "The mod failed to create its games: {0}", exception.toString());
        }
    }

    /**
     * Reads the mod's in-game options from its options file. A missing file and a file that is not a settings value file give the defaults; a
     * value that does not pass its option's checks gives that option's default. The problems are logged.
     *
     * @param schema   the schema of the options, resolved for the run's locale
     * @param manifest the manifest of the mod
     * @param file     the options file
     * @return the values of the options
     * @throws ModException if an option has the key of a setting, or the file's values and the defaults both fail the options' checks
     * @throws IOException  if the file cannot be read
     */
    private static @NotNull SettingValues readOptions(@NotNull SettingsSchema schema, @NotNull ModManifest manifest,
                                                      @NotNull SettingValuesFile file) throws ModException, IOException {
        for (SettingDefinition<?> definition : schema.getDefinitions()) {
            if (manifest.getRunSettings().findDefinition(definition.getName()) != null) {
                throw ModException.create("The option {0} of the mod has the key of one of its settings.", definition.getName());
            }
        }

        Map<String, Object> savedValues;

        try {
            savedValues = file.read();
        } catch (SettingValuesException exception) {
            ModBoot.logProblems("OPTION", exception.getResult());

            savedValues = Map.of();
        }

        ValidationResult.Builder problems = new ValidationResult.Builder();
        SettingValues values = SettingValues.resolve(schema, savedValues, problems);
        ValidationResult unresolved = schema.validate(values.toSavedValues());

        ModBoot.logProblems("OPTION", problems.addAll(unresolved).build());

        if (!unresolved.isValid()) {
            throw ModException.create("The options of the mod {0} need a default for each option.", manifest.getId());
        }

        return values;
    }

    private static @NotNull ModServices createServices(@NotNull ModHostOptions options, @NotNull ModIdentity identity) {
        ModHostOptions.BeaconLinkFactory beaconLinkFactory = options.findBeaconLinkFactory();

        return new ModServices.Builder().setBeaconLink(beaconLinkFactory == null ? null : beaconLinkFactory.create(identity))
                                        .setReleaseStatus(options.findReleaseStatus())
                                        .build();
    }

    /**
     * Finds the client of a run: the mod's own, else the engine's default client for a mod with games.
     *
     * @param registration the closed registration of the mod
     * @param run          the mod's run
     * @return the client, or {@code null} if the mod registered neither a client nor its games
     */
    private static @Nullable ClientFactory resolveClient(@NotNull HostModRegistration registration, @NotNull ModRun run) {
        ClientFactory registered = registration.findClient();

        if (registered != null || run.findGames() == null) {
            return registered;
        }

        return new StandardClientFactory();
    }

    /**
     * Collects the tasks of a run: the mod's own in registration order, then the engine's defaults whose names the mod does not use:
     * every default for a mod with games, the replay playback for a mod with playback games only.
     *
     * @param registration the closed registration of the mod
     * @param run          the mod's run
     * @return the tasks by name
     */
    private static @NotNull Map<@NotNull String, @NotNull ModTask> collectTasks(@NotNull HostModRegistration registration, @NotNull ModRun run) {
        Map<String, ModTask> tasks = new LinkedHashMap<>(registration.getTasks());
        List<ModTask> defaults = List.of();

        if (run.findGames() != null) {
            defaults = List.of(new SimulateTask(), new PlayReplayTask(), new NetworkTestTask(), new NetworkGameTask());
        } else if (run.findPlaybackGames() != null) {
            defaults = List.of(new PlayReplayTask());
        }

        for (ModTask task : defaults) {
            tasks.putIfAbsent(task.getName(), task);
        }

        return Collections.unmodifiableMap(tasks);
    }


    private final @NotNull ModBoot boot;
    private final @NotNull ModRun run;

    private final @Nullable ClientFactory client;
    private final @NotNull Map<@NotNull String, @NotNull ModTask> tasks;

    private final @NotNull SettingsSchema launchOptions;
    private final @NotNull Map<@NotNull String, @NotNull String> launchAliases;

    private final @Nullable ClientPlatform clientPlatform;
    private final @NotNull ClientUserPrompt userPrompt;

    /**
     * Creates a {@link ModHost} instance of a booted mod.
     *
     * @param boot           the boot of the run, which releases what it opened
     * @param run            the mod's run
     * @param registration   the closed registration of the mod
     * @param clientPlatform the client platform of a windowed launch, or {@code null} if the run has none
     * @param userPrompt     the prompt of the run, over which the client's window steps aside
     */
    private ModHost(@NotNull ModBoot boot, @NotNull ModRun run, @NotNull HostModRegistration registration, @Nullable ClientPlatform clientPlatform,
                    @NotNull ClientUserPrompt userPrompt) {
        this.boot = boot;
        this.run  = run;

        this.client = resolveClient(registration, run);
        this.tasks  = collectTasks(registration, run);

        this.launchOptions = registration.getLaunchOptions().withLocale(run.getContext().getLocale());
        this.launchAliases = registration.getLaunchAliases();

        this.clientPlatform = clientPlatform;
        this.userPrompt     = userPrompt;
    }

    /**
     * @return the mod's run
     */
    public @NotNull ModRun getRun() {
        return this.run;
    }

    /**
     * @return the validated manifest of the mod
     */
    public @NotNull ModManifest getManifest() {
        return this.run.getContext().getManifest();
    }

    /**
     * Finds the factory of the run's client, for a client the caller runs itself, such as an offscreen client of a test
     * ({@link SceneClient#start}): the client the mod registered, else, for a mod that registered its games,
     * the engine's default client ({@link StandardClientFactory}).
     *
     * @return the factory, or {@code null} if the mod registered neither a client nor its games
     */
    public @Nullable ClientFactory findClient() {
        return this.client;
    }

    /**
     * @return the names of the run's tasks: the mod's own in registration order, then the engine's defaults it does not replace
     */
    public @NotNull List<@NotNull String> getTaskNames() {
        return List.copyOf(this.tasks.keySet());
    }

    /**
     * Finds a task of the run.
     *
     * @param name the name of the task
     * @return the task, or {@code null} if the run has no task of the name
     */
    public @Nullable ModTask findTask(@NotNull String name) {
        return this.tasks.get(name);
    }


    /**
     * Reads the values of the client's launch options from the mod's own arguments ({@link ModContext#getArguments()}): for a mod that registered
     * launch options ({@link ModRegistration#registerLaunchOptions}), resolved for the run's player locale ({@link SettingsSchema#withLocale}), the
     * arguments are parsed against them and their aliases, checked and typed; a mod without launch options gets the values of the empty schema and
     * reads its arguments itself. The caller puts the values into the launch request ({@link LaunchRequest.Builder#setOptions}).
     *
     * @return the values of the launch options
     * @throws ModException if an argument is no launch option or alias of the mod, or a value fails its option's checks; every problem is logged
     */
    public @NotNull SettingValues readLaunchOptions() throws ModException {
        SettingsSchema schema = this.launchOptions;

        if (schema.getDefinitions().isEmpty()) {
            return SettingValues.createEmpty();
        }

        try {
            List<String> arguments = this.run.getContext().getArguments().getTexts();

            return SettingValues.resolve(schema, SettingArgumentsUtils.parse(schema, this.launchAliases, arguments));
        } catch (SettingValuesException exception) {
            ModBoot.logProblems("LAUNCH OPTION", exception.getResult());

            throw ModException.create("The launch options of the mod {0} are invalid: {1}", this.getManifest().getId(), exception.getMessage());
        }
    }

    /**
     * Launches the mod and returns when its run ends: the task the request names, else the run's client ({@link #findClient}) on a
     * window of the engine's {@link ClientShell} on the options' client platform.
     *
     * @param request what to start
     * @throws ModException if the run has no task of the name, or no client or client platform for a request without a task, or the task or client fails
     * @throws IOException  if the client cannot read a resource it opens or draws
     */
    public void launch(@NotNull LaunchRequest request) throws ModException, IOException {
        String taskName = request.findTask();
        ClientFactory factory = this.client;
        String modId = this.getManifest().getId();

        if (taskName != null) {
            ModTask task = this.tasks.get(taskName);

            if (task == null) {
                throw ModException.create("The mod {0} has no task {1}; its tasks are {2}.", modId, taskName, this.getTaskNames());
            }

            LOGGER.info("TASK: {0}", taskName);
            task.run(this.run, request);

            return;
        }

        ClientPlatform platform = this.clientPlatform;

        if (factory == null) {
            throw ModException.create("The mod {0} has no client; its tasks are {1}.", modId, this.getTaskNames());
        }

        if (platform == null) {
            throw ModException.create("The mod {0} has no client platform to open its client on.", modId);
        }

        ClientShell.run(platform, this.run, request, factory, this.userPrompt);
    }

    /**
     * Shuts the mod down in the reverse order of the boot: saves the run's settings and options that changed ({@link ModRun#saveChangedSettings};
     * a failure is logged), closes the mod, closes the run's work scope and the host's own work service if it created one, restores the thread's
     * context class loader and releases the mod's class loaders. The translator, the Beacon.Link and the log stay the caller's.
     */
    @Override
    public void close() {
        this.boot.close();
    }
}
