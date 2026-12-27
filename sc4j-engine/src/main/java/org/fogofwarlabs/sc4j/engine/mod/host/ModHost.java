package org.fogofwarlabs.sc4j.engine.mod.host;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.base.work.WorkService;
import org.fogofwarlabs.sc4j.base.work.WorkSettings;
import org.fogofwarlabs.sc4j.beaconlink.api.BeaconLink;
import org.fogofwarlabs.sc4j.engine.app.ClientFactory;
import org.fogofwarlabs.sc4j.engine.app.ClientShell;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.app.scene.StandardClientFactory;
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
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.install.ModFiles;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.ModToolEntry;
import org.fogofwarlabs.sc4j.manifest.settings.SettingDefinition;
import org.fogofwarlabs.sc4j.manifest.settings.SettingsSchema;
import org.fogofwarlabs.sc4j.manifest.settings.value.*;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationProblem;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.util.*;

/**
 * Runs one mod in the process: the boot sequence of a mod, its launch and its tools, independent of a command line, a launcher or a window.
 * {@link #open} boots the mod:
 * <ol>
 * <li>check the manifest's engine version;</li>
 * <li>resolve the mod's files ({@link ModHostOptions#getFiles()}, by default the install's) and the run's settings: the mod's pre-run
 * settings and the engine's ({@link ModManifest#getRunSettings()}) resolved for the run's player locale ({@link ModHostOptions#getLocale()},
 * {@link SettingsSchema#withLocale}), from the given values, else the mod's and the shared settings files, an empty directory setting that
 * declares {@code detect} filled from the installation records and saved;</li>
 * <li>create the mod's storage folder;</li>
 * <li>create the mod from its source with the class loaders it needs ({@link ModSource}), which becomes the thread's context class loader;</li>
 * <li>open the run's work scope under the given scope ({@link ModHostOptions#getWork()}), or under a work service of the host's own, which
 * closes after {@link Mod#close()};</li>
 * <li>{@link Mod#load} with the {@link ModContext} of the run; a tool of the manifest's {@code tools} the mod registered no code for is logged as a
 * warning;</li>
 * <li>close the registration, build the game definition, create the mod's games, read the mod's in-game options, resolved for the run's
 * player locale, from its options file and compute the mod identity;</li>
 * <li>create the mod's replay and save formats with the identity and the run's services: its Beacon.Link
 * ({@link ModHostOptions#getBeaconLinkFactory()}) and its release status ({@link ModHostOptions#getReleaseStatus()}), and hand everything
 * to the {@link ModRun}.</li>
 * </ol>
 * Then the caller asks for a launch ({@link #launch}: a headless task, or the run's client on the engine's {@link ClientShell}) or a tool
 * ({@link #runTool}), and {@link #close} shuts down in the reverse order of the boot. A failed boot releases what it opened before it throws.
 * The headless tasks of a run are the mod's own and, for a mod that registered its games, the engine's defaults
 * ({@link org.fogofwarlabs.sc4j.engine.mod.task}) that the mod does not replace.
 */
public final class ModHost implements AutoCloseable {
    private static final @NotNull Logger LOGGER = Logger.of(ModHost.class);
    private static final @NotNull String WORK_SCOPE_NAME = "mod";

    /**
     * Boots a mod.
     *
     * @param source  the mod
     * @param options what the mod runs with
     * @return the created {@link ModHost} instance with the mod's run
     * @throws ModException           if the mod needs another engine, a required mod is missing, or the mod cannot be loaded, refuses the run or is invalid
     * @throws IOException            if the settings files cannot be read or written, or the storage folder cannot be created
     * @throws SettingValuesException if the saved settings are missing or invalid; every problem is logged
     */
    public static @NotNull ModHost open(@NotNull ModSource source, @NotNull ModHostOptions options) throws ModException,
                                                                                                           IOException,
                                                                                                           SettingValuesException {
        Deque<IgnoreException.Callback> shutdownSteps = new ArrayDeque<>();

        try {
            return boot(source, options, shutdownSteps);
        } catch (ModException | IOException | SettingValuesException | RuntimeException | Error exception) {
            release(shutdownSteps);

            throw exception;
        }
    }

    private static @NotNull ModHost boot(@NotNull ModSource source, @NotNull ModHostOptions options,
                                         @NotNull Deque<IgnoreException.@NotNull Callback> shutdownSteps) throws ModException,
                                                                                                                 IOException,
                                                                                                                 SettingValuesException {
        ModManifest manifest = source.getManifest();
        ValidationResult engine = manifest.checkEngine(EngineVersion.CURRENT);

        if (!engine.isValid()) {
            logProblems("MANIFEST", engine);

            throw ModException.create("The mod {0} needs an unsupported engine version.", manifest.getId());
        }

        ModFiles files = resolveFiles(options, manifest);

        LOGGER.info("MOD: {0} {1} (engine {2}, entry {3})", manifest.getId(), manifest.getVersion(), manifest.getEngine(), manifest.getEntry());

        SettingValueStore settingsStore = createSettingsStore(options, files, manifest);
        SettingValues settings = options.getSettings() != null ? options.getSettings() : readSettings(options, settingsStore);

        Files.createDirectories(files.getStorageDirectory());
        LOGGER.info("STORAGE: {0}", files.getStorageDirectory());

        LoadedMod loaded = source.load(options);
        Mod mod = loaded.getMod();
        Thread thread = Thread.currentThread();
        ClassLoader previous = thread.getContextClassLoader();

        shutdownSteps.push(loaded::close);
        thread.setContextClassLoader(loaded.getClassLoader());
        shutdownSteps.push(() -> thread.setContextClassLoader(previous));

        WorkScope work = openWork(options, shutdownSteps);
        ModContext context = new ModContext(manifest, settings, files, options.getLocale(), options.getArguments(),
                                            Logger.of(mod.getClass()), options.getTranslator(), options.getRuntimeStarter(), work);
        HostModRegistration registration = loadMod(mod, context, manifest);

        shutdownSteps.push(mod::close);

        GameDefinition gameDefinition = buildGameDefinition(registration);
        ModPlaybackGames games = createGames(registration, gameDefinition);
        SettingValuesFile optionsFile = new SettingValuesFile(files.getOptionsFile());
        SettingValues optionValues = readOptions(registration.getOptions().withLocale(options.getLocale()), manifest, optionsFile);
        List<byte[]> identityData = new ArrayList<>(loaded.getRequirementData());

        identityData.addAll(registration.getIdentityData());

        ModIdentity identity = ModIdentity.create(EngineVersion.CURRENT, manifest, source.computeContentDigest(), identityData);

        LOGGER.info("IDENTITY: {0}", identity.describe());

        GameFileContext fileContext = new GameFileContext(identity, gameDefinition, registration.getResourceProvider());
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

        ModHostOptions.BeaconLinkFactory beaconLinkFactory = options.getBeaconLinkFactory();
        BeaconLink beaconLink = beaconLinkFactory == null ? null : beaconLinkFactory.create(identity);
        ModServices services = new ModServices.Builder().setBeaconLink(beaconLink).setReleaseStatus(options.getReleaseStatus()).build();
        ModRun run = new ModRun(context, identity, gameDefinition, games, registration.getResourceProvider(), replayFormats, saveFormats,
                                optionValues, settingsStore, optionsFile, services);

        shutdownSteps.push(run::saveChangedSettings);

        return new ModHost(shutdownSteps, run, registration, options.getClientPlatform());
    }

    /**
     * Opens the run's work scope, closed after the mod.
     *
     * @param options       what the mod runs with
     * @param shutdownSteps the shutdown steps, which receive the close of the scope and of a work service of the host's own
     * @return the run's work scope
     */
    private static @NotNull WorkScope openWork(@NotNull ModHostOptions options, @NotNull Deque<IgnoreException.@NotNull Callback> shutdownSteps) {
        WorkScope parent = options.getWork();

        if (parent == null) {
            WorkService service = WorkService.create(WorkSettings.createDefault());

            shutdownSteps.push(service::close);
            parent = service.getRoot();
        }

        WorkScope work = parent.openChild(WORK_SCOPE_NAME);

        shutdownSteps.push(work::close);

        return work;
    }

    private static @NotNull ModFiles resolveFiles(@NotNull ModHostOptions options, @NotNull ModManifest manifest) throws ModException {
        ModFiles files = options.getFiles();

        if (files == null) {
            return options.getInstall().getModFiles(manifest.getId());
        }

        if (!files.getModId().equals(manifest.getId())) {
            throw ModException.create("The files of the mod {0} are given for the mod {1}.", manifest.getId(), files.getModId());
        }

        return files;
    }

    private static @NotNull SettingValueStore createSettingsStore(@NotNull ModHostOptions options, @NotNull ModFiles files,
                                                                  @NotNull ModManifest manifest) {
        InstallLayout install = options.getInstall();

        return new SettingValueStore(manifest.getRunSettings().withLocale(options.getLocale()), new SettingValuesFile(files.getSettingsFile()),
                                     new SettingValuesFile(install.getSharedSettingsFile()));
    }

    private static @NotNull SettingValues readSettings(@NotNull ModHostOptions options, @NotNull SettingValueStore store) throws IOException,
                                                                                                                                 SettingValuesException {
        LOGGER.info("SETTINGS: {0}, shared {1}", store.getModFile().getPath(), store.getSharedFile().getPath());

        try {
            return SettingValues.resolve(store.getSchema(), store.resolve(options.getInstallationRecords()));
        } catch (SettingValuesException exception) {
            logProblems("SETTING", exception.getResult());

            throw exception;
        }
    }

    private static @NotNull HostModRegistration loadMod(@NotNull Mod mod, @NotNull ModContext context, @NotNull ModManifest manifest) throws ModException {
        HostModRegistration registration = new HostModRegistration(manifest);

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

        Map<String, ModTool> tools = registration.getTools();

        for (ModToolEntry tool : manifest.getTools()) {
            if (!tools.containsKey(tool.getId())) {
                LOGGER.warning("TOOL WITHOUT CODE: the mod {0} registered no code for its tool {1}.", manifest.getId(), tool.getId());
            }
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
        ModPlaybackGames.Factory factory = registration.getGames();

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
            logProblems("OPTION", exception.getResult());

            savedValues = Map.of();
        }

        ValidationResult.Builder problems = new ValidationResult.Builder();

        try {
            return SettingValues.resolve(schema, savedValues, problems);
        } catch (SettingValuesException exception) {
            problems.addAll(exception.getResult());

            throw ModException.create("The options of the mod {0} need a default for each option.", manifest.getId());
        } finally {
            logProblems("OPTION", problems.build());
        }
    }

    /**
     * Finds the client of a run: the mod's own, else the engine's default client for a mod with games.
     *
     * @param registration the closed registration of the mod
     * @param run          the mod's run
     * @return the client, or {@code null} if the mod registered neither a client nor its games
     */
    private static @Nullable ClientFactory resolveClient(@NotNull HostModRegistration registration, @NotNull ModRun run) {
        ClientFactory registered = registration.getClient();

        if (registered != null || run.findGames() == null) {
            return registered;
        }

        return new StandardClientFactory();
    }

    /**
     * Collects the headless tasks of a run: the mod's own in registration order, then the engine's defaults whose names the mod does not use:
     * every default for a mod with games, the replay playback for a mod with playback games only.
     *
     * @param registration the closed registration of the mod
     * @param run          the mod's run
     * @return the tasks by name
     */
    private static @NotNull Map<@NotNull String, @NotNull HeadlessTask> collectTasks(@NotNull HostModRegistration registration, @NotNull ModRun run) {
        Map<String, HeadlessTask> tasks = new LinkedHashMap<>(registration.getTasks());
        List<HeadlessTask> defaults = List.of();

        if (run.findGames() != null) {
            defaults = List.of(new SimulateTask(), new PlayReplayTask(), new NetworkTestTask(), new NetworkGameTask());
        } else if (run.findPlaybackGames() != null) {
            defaults = List.of(new PlayReplayTask());
        }

        for (HeadlessTask task : defaults) {
            tasks.putIfAbsent(task.getName(), task);
        }

        return Collections.unmodifiableMap(tasks);
    }

    private static void logProblems(@NotNull String subject, @NotNull ValidationResult result) {
        for (ValidationProblem problem : result.getProblems()) {
            LOGGER.error("{0}: {1}", subject, problem.describe());
        }
    }

    private static void release(@NotNull Deque<IgnoreException.@NotNull Callback> shutdownSteps) {
        while (!shutdownSteps.isEmpty()) {
            IgnoreException.execute(
                    shutdownSteps.pop()
            );
        }
    }


    private final @NotNull Deque<IgnoreException.@NotNull Callback> shutdownSteps;
    private final @NotNull ModRun run;

    private final @Nullable ClientFactory client;
    private final @NotNull Map<@NotNull String, @NotNull HeadlessTask> tasks;
    private final @NotNull Map<@NotNull String, @NotNull ModTool> tools;

    private final @NotNull SettingsSchema launchOptions;
    private final @NotNull Map<@NotNull String, @NotNull String> launchAliases;

    private final @Nullable ClientPlatform clientPlatform;

    /**
     * Creates a {@link ModHost} instance of a booted mod.
     *
     * @param shutdownSteps  the steps that release what the boot opened, the last one first
     * @param run            the mod's run
     * @param registration   the closed registration of the mod
     * @param clientPlatform the client platform of a windowed launch, or {@code null} if the run has none
     */
    private ModHost(@NotNull Deque<IgnoreException.@NotNull Callback> shutdownSteps, @NotNull ModRun run,
                    @NotNull HostModRegistration registration, @Nullable ClientPlatform clientPlatform) {
        this.shutdownSteps = shutdownSteps;
        this.run           = run;

        this.client = resolveClient(registration, run);
        this.tasks  = collectTasks(registration, run);
        this.tools  = registration.getTools();

        this.launchOptions = registration.getLaunchOptions().withLocale(run.getContext().getLocale());
        this.launchAliases = registration.getLaunchAliases();

        this.clientPlatform = clientPlatform;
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
     * @return the names of the run's headless tasks: the mod's own in registration order, then the engine's defaults it does not replace
     */
    public @NotNull List<@NotNull String> getTaskNames() {
        return List.copyOf(this.tasks.keySet());
    }

    /**
     * Finds a headless task of the run.
     *
     * @param name the name of the task
     * @return the task, or {@code null} if the run has no task of the name
     */
    public @Nullable HeadlessTask findTask(@NotNull String name) {
        return this.tasks.get(name);
    }


    /**
     * Reads the values of the client's launch options from the mod arguments of a client run: for a mod that registered launch options
     * ({@link ModRegistration#registerLaunchOptions}), resolved for the run's player locale ({@link SettingsSchema#withLocale}), the arguments are
     * parsed against them and their aliases, checked and typed; a mod without launch options gets the values of the empty schema and reads its
     * arguments itself. The caller puts the values into the launch request ({@link LaunchRequest.Builder#setOptions}).
     *
     * @param arguments the mod arguments of the run, for example those after {@code --} on the runtime's command line
     * @return the values of the launch options
     * @throws ModException if an argument is no launch option or alias of the mod, or a value fails its option's checks; every problem is logged
     */
    public @NotNull SettingValues readLaunchOptions(@NotNull List<@NotNull String> arguments) throws ModException {
        SettingsSchema schema = this.launchOptions;

        if (schema.getDefinitions().isEmpty()) {
            return SettingValues.createEmpty();
        }

        try {
            return SettingValues.resolve(schema, SettingArgumentsUtils.parse(schema, this.launchAliases, arguments));
        } catch (SettingValuesException exception) {
            logProblems("LAUNCH OPTION", exception.getResult());

            throw ModException.create("The launch options of the mod {0} are invalid: {1}", this.getManifest().getId(), exception.getMessage());
        }
    }

    /**
     * Launches the mod and returns when its run ends: the headless task the request names, else the run's client ({@link #findClient}) on a
     * window of the engine's {@link ClientShell} on the options' client platform.
     *
     * @param request what to start
     * @throws ModException if the run has no task of the name, or no client or client platform for a request without a task, or the task or client fails
     * @throws IOException  if the client cannot read a resource it opens or draws
     */
    public void launch(@NotNull LaunchRequest request) throws ModException, IOException {
        String taskName = request.getTask();
        ClientFactory factory = this.client;
        String modId = this.getManifest().getId();

        if (taskName != null) {
            HeadlessTask task = this.tasks.get(taskName);

            if (task == null) {
                throw ModException.create("The mod {0} has no task {1}; its tasks are {2}.", modId, taskName, this.getTaskNames());
            }

            LOGGER.info("TASK: {0}", taskName);
            task.run(this.run, request);

            return;
        }

        ClientPlatform platform = this.clientPlatform;

        if (factory == null) {
            throw ModException.create("The mod {0} has no client; its headless tasks are {1}.", modId, this.getTaskNames());
        }

        if (platform == null) {
            throw ModException.create("The mod {0} has no client platform to open its client on.", modId);
        }

        ClientShell.run(platform, this.run, request, factory);
    }

    /**
     * Runs a tool of the mod: the code the mod registered for an entry of its manifest's {@code tools}.
     *
     * @param toolId    the tool id
     * @param arguments the tool's arguments
     * @return the tool's exit status
     * @throws ModException if the manifest declares no such tool, the mod registered no code for it, or the tool refuses its arguments or fails
     */
    public int runTool(@NotNull String toolId, @NotNull List<@NotNull String> arguments) throws ModException {
        ModToolEntry entry = this.getManifest().findTool(toolId);
        ModTool tool = this.tools.get(toolId);

        if (entry == null) {
            throw ModException.create("The mod {0} has no tool {1}.", this.getManifest().getId(), toolId);
        }

        if (tool == null) {
            throw ModException.create("The mod {0} registered no code for its tool {1}.", this.getManifest().getId(), toolId);
        }

        LOGGER.info("TOOL: {0} {1}", toolId, arguments);

        return tool.run(this.run, List.copyOf(arguments));
    }

    /**
     * Shuts the mod down in the reverse order of the boot: saves the run's settings and options that changed ({@link ModRun#saveChangedSettings};
     * a failure is logged), closes the mod, closes the run's work scope and the host's own work service if it created one, restores the thread's
     * context class loader and releases the mod's class loaders. The translator, the Beacon.Link and the log stay the caller's.
     */
    @Override
    public void close() {
        release(this.shutdownSteps);
    }
}
