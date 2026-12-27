package org.fogofwarlabs.sc4j.runtime.session;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.log.Logging;
import org.fogofwarlabs.sc4j.base.log.RollingLogFile;
import org.fogofwarlabs.sc4j.base.version.Sc4jVersion;
import org.fogofwarlabs.sc4j.base.work.WorkLane;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.base.work.WorkService;
import org.fogofwarlabs.sc4j.base.work.WorkSettings;
import org.fogofwarlabs.sc4j.beaconlink.api.BeaconLink;
import org.fogofwarlabs.sc4j.beaconlink.api.ParticipantIdentity;
import org.fogofwarlabs.sc4j.beaconlink.client.ClientBeaconLink;
import org.fogofwarlabs.sc4j.beaconlink.client.ClientSetup;
import org.fogofwarlabs.sc4j.beaconlink.peer.account.Account;
import org.fogofwarlabs.sc4j.beaconlink.peer.account.AccountLock;
import org.fogofwarlabs.sc4j.beaconlink.peer.account.AccountStore;
import org.fogofwarlabs.sc4j.beaconlink.peer.bootstrap.KnownNodes;
import org.fogofwarlabs.sc4j.beaconlink.protocol.file.ConfiguredNode;
import org.fogofwarlabs.sc4j.catalog.ReleaseReader;
import org.fogofwarlabs.sc4j.catalog.ReleaseStatus;
import org.fogofwarlabs.sc4j.engine.client.ffmpeg.FfmpegVideoDecoder;
import org.fogofwarlabs.sc4j.engine.client.input.InputScript;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.LwjglPlatform;
import org.fogofwarlabs.sc4j.engine.file.GameFileFormat;
import org.fogofwarlabs.sc4j.engine.mod.JoinTarget;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ReplayRequest;
import org.fogofwarlabs.sc4j.engine.mod.host.JarModSource;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHostOptions;
import org.fogofwarlabs.sc4j.engine.mod.identity.ModIdentity;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.install.ModFiles;
import org.fogofwarlabs.sc4j.install.TranslationFiles;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
import org.fogofwarlabs.sc4j.runtime.link.*;
import org.fogofwarlabs.sc4j.translate.Translator;
import org.fogofwarlabs.sc4j.translate.link.LinkTranslator;
import org.fogofwarlabs.sc4j.translate.service.TranslationPresetUtils;
import org.fogofwarlabs.sc4j.translate.service.TranslationService;
import org.fogofwarlabs.sc4j.translate.service.model.TranslationDevice;
import org.fogofwarlabs.sc4j.translate.service.model.TranslationModelOptions;
import org.fogofwarlabs.sc4j.translate.service.model.TranslationPreset;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Supplier;

/**
 * Runs one mod from its jar ({@link JarModSource}): turns the command line into the options of the engine's {@link ModHost}, wires the run's
 * Beacon.Link, launcher link and translator, boots the mod, runs one of its tools ({@code --tool}) or launches it, and shuts down in the
 * reverse order of what was opened.
 * <p>
 * The launcher link ({@code --launcher-link}, with the token of {@value LauncherLinkAddress#TOKEN_ENVIRONMENT_VARIABLE}) is optional; a link
 * that cannot be connected is logged and the run goes on without it. The translator works over the launcher link when the run has one, else
 * with a local service of the preset the command line names ({@code --translation-preset}), else answers every request as unavailable. The
 * Beacon.Link is offered when the command line names a seed source; it opens nothing until the mod opens a Beacon.Link session, and without
 * an account ({@code --account}) it plays as a guest account. The release status reads the latest SC4J release through the launcher link when the
 * run has one ({@link LauncherReleaseReader}), else from the SC4J releases. The mod starts new runs of the runtime with itself through
 * {@link ModRuntimeStarter}.
 * <p>
 * A failure ends the run with its {@link RuntimeExitCode}: command line and settings errors with {@link RuntimeExitCode#CONFIGURATION_ERROR},
 * a mod that cannot be loaded or validated, or that refuses the run, with {@link RuntimeExitCode#MOD_FAILURE}, and a failure while the mod
 * runs with {@link RuntimeExitCode#RUN_FAILURE}. A tool that runs to its end gives the process its own exit status ({@link #getToolStatus()}).
 */
public final class RuntimeSession {
    private static final @NotNull Logger LOGGER = Logger.of(RuntimeSession.class);
    private static final @NotNull String BEACON_LINK_SCOPE_NAME = "beaconlink";

    /**
     * Parses the command line and runs the mod or the tool it names; {@code --help} prints the usage.
     *
     * @param arguments the process arguments
     * @return the exit code of the run
     */
    public static @NotNull RuntimeExitCode run(@NotNull String @NotNull [] arguments) {
        RuntimeArguments commandLine = parseCommandLine(arguments);

        if (commandLine == null) {
            return RuntimeExitCode.CONFIGURATION_ERROR;
        }

        return commandLine.isHelp() ? RuntimeExitCode.SUCCESS : new RuntimeSession(commandLine, RuntimeSession.class.getClassLoader()).run();
    }

    /**
     * Parses the command line and runs the mod or the tool it names; {@code --help} prints the usage.
     *
     * @param arguments the process arguments
     * @return the exit status of the process: the tool's own status when a tool ran to its end, else the status of the run's exit code
     */
    public static int runProcess(@NotNull String @NotNull [] arguments) {
        RuntimeArguments commandLine = parseCommandLine(arguments);

        if (commandLine == null) {
            return RuntimeExitCode.CONFIGURATION_ERROR.getStatus();
        }

        if (commandLine.isHelp()) {
            return RuntimeExitCode.SUCCESS.getStatus();
        }

        RuntimeSession session = new RuntimeSession(commandLine, RuntimeSession.class.getClassLoader());
        RuntimeExitCode exitCode = session.run();

        return exitCode == RuntimeExitCode.SUCCESS ? session.getToolStatus() : exitCode.getStatus();
    }

    /**
     * Parses the command line; prints the usage for {@code --help} and after an error.
     *
     * @param arguments the process arguments
     * @return the command line, or {@code null} after an error
     */
    private static @Nullable RuntimeArguments parseCommandLine(@NotNull String @NotNull [] arguments) {
        RuntimeArguments commandLine;

        try {
            commandLine = RuntimeArguments.parse(arguments);
        } catch (IllegalArgumentException exception) {
            LOGGER.error("COMMAND LINE: {0}", exception.getMessage());
            System.err.print(RuntimeArguments.USAGE);

            return null;
        }

        if (commandLine.isHelp()) {
            System.out.print(RuntimeArguments.USAGE);
        }

        return commandLine;
    }

    private static void configureNativeLibraries(@NotNull InstallLayout install) throws SessionFailure {
        Path folder;

        try {
            folder = NativeLibraryUtils.configure(System.getProperties(), install.getRuntimeDirectory());
        } catch (IOException exception) {
            throw SessionFailure.create(RuntimeExitCode.CONFIGURATION_ERROR, exception,
                                        "The native libraries cannot be set up: {0}", exception.getMessage());
        }

        LOGGER.info("NATIVE LIBRARIES: {0}", folder != null ? folder : "from the class path");
    }

    private static @NotNull JarModSource readSource(@NotNull Path modJar) throws SessionFailure {
        try {
            return JarModSource.read(modJar);
        } catch (ModException exception) {
            throw SessionFailure.create(RuntimeExitCode.MOD_FAILURE, exception.getCause(), "{0}", exception.getMessage());
        }
    }

    private static @NotNull ModHost openHost(@NotNull JarModSource source, @NotNull ModHostOptions options) throws SessionFailure {
        try {
            return ModHost.open(source, options);
        } catch (ModException exception) {
            throw SessionFailure.create(RuntimeExitCode.MOD_FAILURE, exception.getCause(), "{0}", exception.getMessage());
        } catch (IOException exception) {
            throw SessionFailure.create(RuntimeExitCode.CONFIGURATION_ERROR, exception,
                                        "The settings files or the storage folder cannot be used: {0}", exception.getMessage());
        } catch (SettingValuesException exception) {
            throw SessionFailure.create(RuntimeExitCode.CONFIGURATION_ERROR, null,
                                        "The saved settings of {0} are missing or invalid.", source.getManifest().getId());
        }
    }

    private static void launch(@NotNull ModHost host, @NotNull LaunchRequest request) throws SessionFailure {
        try {
            host.launch(request);
        } catch (ModException exception) {
            throw SessionFailure.create(RuntimeExitCode.MOD_FAILURE, exception.getCause(), "The mod refused the launch: {0}", exception.getMessage());
        } catch (IOException | RuntimeException | Error exception) {
            throw SessionFailure.create(RuntimeExitCode.RUN_FAILURE, exception, "The mod failed while running: {0}", exception.toString());
        }
    }

    private static void checkInputScript(@NotNull Path inputScript) throws SessionFailure {
        try {
            InputScript.load(inputScript);
        } catch (IOException exception) {
            throw SessionFailure.create(RuntimeExitCode.CONFIGURATION_ERROR, exception,
                                        "The input script cannot be read: {0} ({1})", inputScript, exception.getMessage());
        } catch (IllegalArgumentException exception) {
            throw SessionFailure.create(RuntimeExitCode.CONFIGURATION_ERROR, null,
                                        "The input script {0} has a malformed step: {1}", inputScript, exception.getMessage());
        }
    }

    private static @NotNull ReplayRequest findReplay(@NotNull Path replay, @NotNull ModHost host) throws SessionFailure {
        List<GameFileFormat<?>> replayFormats = host.getRun().getReplayFormats();
        ReplayRequest request;

        try {
            request = ReplayRequest.find(replay, replayFormats);
        } catch (IOException exception) {
            throw SessionFailure.create(RuntimeExitCode.CONFIGURATION_ERROR, exception,
                                        "The replay cannot be read: {0} ({1})", replay, exception.getMessage());
        }

        if (request == null) {
            List<String> names = new ArrayList<>(replayFormats.size());

            for (GameFileFormat<?> format : replayFormats) {
                names.add(format.getName());
            }

            throw SessionFailure.create(RuntimeExitCode.CONFIGURATION_ERROR, null,
                                        "The file {0} is no replay of the mod {1}, whose replay formats are {2}.",
                                        replay, host.getManifest().getId(), names);
        }

        LOGGER.info("REPLAY: {0} ({1})", replay, request.getFormat().getName());

        return request;
    }


    private final @NotNull RuntimeArguments commandLine;
    private final @NotNull ClassLoader modParent;

    private final @NotNull Deque<IgnoreException.@NotNull Callback> shutdownSteps;

    private @Nullable RollingLogFile logFile;
    private @Nullable LauncherLinkClient launcherLink;

    private int toolStatus;

    /**
     * Creates a {@link RuntimeSession} instance.
     *
     * @param commandLine the parsed command line, with a mod jar
     * @param modParent   the parent class loader of the mod, which provides the engine and the runtime's libraries
     */
    public RuntimeSession(@NotNull RuntimeArguments commandLine, @NotNull ClassLoader modParent) {
        this.commandLine = commandLine;
        this.modParent   = modParent;

        this.shutdownSteps = new ArrayDeque<>();

        this.logFile      = null;
        this.launcherLink = null;

        this.toolStatus = RuntimeExitCode.SUCCESS.getStatus();
    }

    /**
     * @return the link to the launcher that started the run, or {@code null} while no link is connected
     */
    public @Nullable LauncherLinkClient getLauncherLink() {
        return this.launcherLink;
    }

    /**
     * @return the exit status of the tool that ran to its end ({@code --tool}), or {@code 0} when no tool ran
     */
    public int getToolStatus() {
        return this.toolStatus;
    }

    /**
     * Runs the mod or the tool the command line names and shuts down what the run opened, in reverse order.
     *
     * @return the exit code of the run
     */
    public @NotNull RuntimeExitCode run() {
        RuntimeExitCode exitCode;

        try {
            this.runSequence();

            exitCode = RuntimeExitCode.SUCCESS;
        } catch (SessionFailure failure) {
            Throwable cause = failure.getCause();

            if (cause != null && failure.getExitCode() != RuntimeExitCode.CONFIGURATION_ERROR) {
                LOGGER.exception(LogLevel.ERROR, cause, "RUNTIME FAILURE: {0}", failure.getMessage());
            } else {
                LOGGER.error("RUNTIME FAILURE: {0}", failure.getMessage());
            }

            exitCode = failure.getExitCode();
        } catch (RuntimeException | Error throwable) {
            LOGGER.exception(LogLevel.ERROR, throwable, "RUNTIME FAILURE: unexpected error");

            exitCode = RuntimeExitCode.RUN_FAILURE;
        }

        LOGGER.info("RUNTIME END: exit code {0} ({1})", exitCode.getStatus(), exitCode);

        while (!this.shutdownSteps.isEmpty()) {
            IgnoreException.execute(
                    this.shutdownSteps.pop()
            );
        }

        return exitCode;
    }

    private void runSequence() throws SessionFailure {
        Path modJar = this.commandLine.getMod();

        if (modJar == null) {
            throw SessionFailure.create(RuntimeExitCode.CONFIGURATION_ERROR, null, "No mod jar is given (--mod).");
        }

        this.openLog(this.commandLine.getLog(), true);
        LOGGER.info("RUNTIME START: engine {0}, mod {1}", EngineVersion.CURRENT, modJar);

        InstallLayout install = this.resolveInstall();
        ClientSetup beaconLinkSetup = this.readBeaconLinkSetup(this.useAccount());

        configureNativeLibraries(install);

        if (!Files.isRegularFile(modJar)) {
            throw SessionFailure.create(RuntimeExitCode.CONFIGURATION_ERROR, null, "The mod jar does not exist: {0}", modJar);
        }

        JarModSource source = readSource(modJar);
        ModFiles files = this.resolveFiles(install, source.getManifest());

        if (this.logFile == null) {
            this.openLog(files.getLogDirectory(), false);
        }

        WorkScope work = this.openWork();

        this.connectLauncherLink(work);

        String toolId = this.commandLine.getTool();
        Locale language = this.commandLine.getLanguage();
        ModHostOptions options = ModHostOptions.builder(install)
                                               .setFiles(files)
                                               .setLocale(language != null ? language : Locale.getDefault())
                                               .setArguments(toolId == null ? this.commandLine.getModArguments() : List.of())
                                               .setTranslator(this.openTranslator(install, work))
                                               .setRuntimeStarter(new ModRuntimeStarter(ModRuntimeStarter.findCurrentProgram(install), install, modJar,
                                                                                        files, language))
                                               .setWork(work)
                                               .setParentClassLoader(this.modParent)
                                               .setBeaconLinkFactory(beaconLinkSetup == null
                                                                     ? null
                                                                     : identity -> this.createBeaconLink(beaconLinkSetup, identity, work))
                                               .setReleaseStatus(toolId == null ? this.createReleaseStatus(work) : null)
                                               .setClientPlatform(new LwjglPlatform(new FfmpegVideoDecoder()))
                                               .build();
        ModHost host = openHost(source, options);

        this.shutdownSteps.push(host::close);

        if (toolId != null) {
            this.runTool(host, toolId);
        } else {
            launch(host, this.createLaunchRequest(host));
        }
    }

    private void runTool(@NotNull ModHost host, @NotNull String toolId) throws SessionFailure {
        try {
            this.toolStatus = host.runTool(toolId, this.commandLine.getModArguments());
        } catch (ModException exception) {
            throw SessionFailure.create(RuntimeExitCode.MOD_FAILURE, exception.getCause(),
                                        "The tool {0} failed: {1}", toolId, exception.getMessage());
        } catch (RuntimeException | Error exception) {
            throw SessionFailure.create(RuntimeExitCode.RUN_FAILURE, exception, "The tool {0} failed: {1}", toolId, exception.toString());
        }

        LOGGER.info("TOOL END: {0} status {1}", toolId, this.toolStatus);
    }

    /**
     * Creates the launch request of the command line: the headless task or the client, the replay in the mod's format it is in, the game to
     * join, and for a client run the launch option values from the mod arguments and the checked input script.
     */
    private @NotNull LaunchRequest createLaunchRequest(@NotNull ModHost host) throws SessionFailure {
        Path replay = this.commandLine.getReplay();
        String joinText = this.commandLine.getJoin();
        ReplayRequest replayRequest = replay == null ? null : findReplay(replay, host);
        String task = this.commandLine.getTask();
        Path inputScript = this.commandLine.getInputScript();
        JoinTarget join;
        SettingValues options;

        try {
            join = joinText == null ? null : JoinTarget.parse(joinText);
        } catch (IllegalArgumentException exception) {
            throw SessionFailure.create(RuntimeExitCode.CONFIGURATION_ERROR, null, "{0}", exception.getMessage());
        }

        try {
            options = task == null ? host.readLaunchOptions(this.commandLine.getModArguments()) : SettingValues.createEmpty();
        } catch (ModException exception) {
            throw SessionFailure.create(RuntimeExitCode.CONFIGURATION_ERROR, null, "{0}", exception.getMessage());
        }

        if (inputScript != null) {
            checkInputScript(inputScript);
        }

        return new LaunchRequest.Builder().setTask(task)
                                          .setReplay(replayRequest)
                                          .setJoin(join)
                                          .setOptions(options)
                                          .setInputScript(inputScript)
                                          .build();
    }

    /**
     * Resolves the mod's files in the install, with the settings file, storage and log folders the command line names.
     */
    private @NotNull ModFiles resolveFiles(@NotNull InstallLayout install, @NotNull ModManifest manifest) {
        ModFiles files = install.getModFiles(manifest.getId());
        Path settings = this.commandLine.getSettings();
        Path storage = this.commandLine.getStorage();
        Path log = this.commandLine.getLog();

        if (settings != null) {
            files = files.withSettingsFile(settings);
        }

        if (storage != null) {
            files = files.withStorageDirectory(storage);
        }

        if (log != null) {
            files = files.withLogDirectory(log);
        }

        return files;
    }

    /**
     * Creates the work service of the process once the log files are open; a shutdown step closes it after everything opened later and before
     * the log files.
     *
     * @return the root scope of the process's work service
     */
    private @NotNull WorkScope openWork() {
        WorkService service = WorkService.create(WorkSettings.createDefault());

        this.shutdownSteps.push(service::close);

        return service.getRoot();
    }

    /**
     * Creates the run's Beacon.Link for the mod identity in a child scope of the process's work; a shutdown step closes it after the mod
     * host, then the scope.
     *
     * @param setup    the Beacon.Link client setup of the run
     * @param identity the mod identity of the run
     * @param work     the work scope whose child scope runs the Beacon.Link
     * @return the created Beacon.Link
     */
    private @NotNull BeaconLink createBeaconLink(@NotNull ClientSetup setup, @NotNull ModIdentity identity, @NotNull WorkScope work) {
        WorkScope beaconLinkWork = work.openChild(BEACON_LINK_SCOPE_NAME);

        this.shutdownSteps.push(beaconLinkWork::close);

        ClientBeaconLink beaconLink = ClientBeaconLink.create(setup, ParticipantIdentity.of(identity), this.commandLine.isPortMapping(),
                                                              beaconLinkWork);

        this.shutdownSteps.push(beaconLink::close);

        return beaconLink;
    }

    private void openLog(@Nullable Path directory, boolean explicit) throws SessionFailure {
        if (directory == null) {
            return;
        }

        try {
            RollingLogFile opened = RollingLogFile.open(directory);

            this.logFile = opened;

            this.shutdownSteps.push(opened::close);
            Logging.addSink(opened);
            this.shutdownSteps.push(() -> Logging.removeSink(opened));
        } catch (IOException exception) {
            if (explicit) {
                throw SessionFailure.create(RuntimeExitCode.CONFIGURATION_ERROR, exception,
                                            "The log folder cannot be opened: {0} ({1})", directory, exception.getMessage());
            }

            LOGGER.warning("LOG FILE DISABLED: {0} ({1})", directory, exception.getMessage());
        }
    }

    /**
     * Connects to the launcher's link that the command line names, with the token of the environment; a link that cannot be connected is
     * logged and the run goes on without it.
     *
     * @param work the work scope whose blocking lane reads the launcher link's frames
     */
    private void connectLauncherLink(@NotNull WorkScope work) {
        Path socket = this.commandLine.getLauncherLink();

        if (socket == null) {
            return;
        }

        String tokenText = System.getenv(LauncherLinkAddress.TOKEN_ENVIRONMENT_VARIABLE);

        if (tokenText == null) {
            LOGGER.warning("LAUNCHER LINK: none, the environment variable {0} is missing", LauncherLinkAddress.TOKEN_ENVIRONMENT_VARIABLE);

            return;
        }

        LauncherLinkClient client;

        try {
            client = LauncherLinkClient.connect(LauncherLinkAddress.of(socket, tokenText), Sc4jVersion.CURRENT.toString(), work);
        } catch (IllegalArgumentException | LauncherLinkException exception) {
            LOGGER.warning("LAUNCHER LINK: none, {0}", exception.getMessage());

            return;
        }

        this.launcherLink = client;

        this.shutdownSteps.push(client::close);
        LOGGER.info("LAUNCHER LINK: {0}", socket);
    }

    /**
     * Creates the run's release status. It reads the latest SC4J release through the launcher link when the run has one, with the SC4J
     * releases as the fallback, else from the SC4J releases.
     *
     * @param work the scope whose blocking lane runs the check and its HTTP client
     * @return the release status of the run
     */
    private @NotNull ReleaseStatus createReleaseStatus(@NotNull WorkScope work) {
        LauncherLinkClient link = this.launcherLink;
        WorkLane lane = work.getBlocking();

        if (link == null) {
            return ReleaseStatus.ofRunningVersion(lane);
        }

        return ReleaseStatus.ofReader(Sc4jVersion.CURRENT, new LauncherReleaseReader(link, ReleaseReader.ofSc4jReleases(lane)), lane);
    }

    /**
     * Opens the mod's translator: a {@link LinkTranslator} over the launcher link when the run has one, with a local service of the
     * preset the command line names after the link closes; without a link a local {@link TranslationService} of that preset; else the
     * unavailable translator. A shutdown step closes the translator.
     *
     * @param install the install, whose translation files hold the presets
     * @param work    the work scope of a local service's worker thread
     * @return the translator of the run
     * @throws SessionFailure if the command line names an unknown device
     */
    private @NotNull Translator openTranslator(@NotNull InstallLayout install, @NotNull WorkScope work) throws SessionFailure {
        String presetId = this.commandLine.getTranslationPreset();
        TranslationPreset preset = presetId == null ? null : TranslationPresetUtils.findPreset(presetId);
        TranslationFiles translationFiles = install.getTranslationFiles();
        TranslationModelOptions options = new TranslationModelOptions(this.readTranslationDevice());
        Supplier<TranslationService> localFactory = preset == null ? null : () -> new TranslationService(preset, options, translationFiles, work);
        LauncherLinkClient link = this.launcherLink;

        if (presetId != null && preset == null) {
            LOGGER.warning("TRANSLATION: unknown preset {0}", presetId);
        }

        if (link != null) {
            LinkTranslator translator = new LinkTranslator(link, localFactory);

            this.shutdownSteps.push(translator::close);
            LOGGER.info("TRANSLATION: launcher link, local preset {0}", preset == null ? "none" : preset.getId());

            return translator;
        }

        if (localFactory != null) {
            TranslationService service = localFactory.get();

            this.shutdownSteps.push(service::close);
            LOGGER.info("TRANSLATION: local preset {0}", service.getPreset().getId());

            return service;
        }

        LOGGER.info("TRANSLATION: none");

        return Translator.unavailable();
    }

    /**
     * Reads the device of the translation model the command line names ({@code --translation-device}).
     *
     * @return the device, {@link TranslationDevice#AUTOMATIC} when none is named
     * @throws SessionFailure if the command line names an unknown device
     */
    private @NotNull TranslationDevice readTranslationDevice() throws SessionFailure {
        String name = this.commandLine.getTranslationDevice();

        if (name == null) {
            return TranslationDevice.AUTOMATIC;
        }

        for (TranslationDevice device : TranslationDevice.values()) {
            if (device.name().toLowerCase(Locale.ROOT).equals(name)) {
                return device;
            }
        }

        throw SessionFailure.create(RuntimeExitCode.CONFIGURATION_ERROR, null, "The translation device {0} is unknown.", name);
    }

    /**
     * Reads the account folder the command line names ({@code --account}) and holds a use of the account for the run. An account in use
     * cannot be deleted; other runs may use it at the same time.
     *
     * @return the account in use, or {@code null} for a run without an account (a guest account)
     * @throws SessionFailure if the account folder cannot be read or the account cannot be used
     */
    private @Nullable Account useAccount() throws SessionFailure {
        Path folder = this.commandLine.getAccount();

        if (folder == null) {
            return null;
        }

        Account account;
        AccountLock use;

        try {
            account = AccountStore.read(folder);
            use     = AccountLock.acquire(account);
        } catch (IOException exception) {
            throw SessionFailure.create(RuntimeExitCode.CONFIGURATION_ERROR, exception,
                                        "The account folder {0} cannot be used: {1}", folder, exception.getMessage());
        }

        this.shutdownSteps.push(use::close);
        LOGGER.info("ACCOUNT: {0} ({1})", account, folder);

        return account;
    }

    /**
     * Reads the configured nodes the command line names, the node list ({@code --seeds}) first, then the nodes named one by one ({@code --seed}).
     *
     * @param account the account in use, or {@code null} for a guest account
     * @return the setup of the run's Beacon.Link, or {@code null} if the command line names no node source
     * @throws SessionFailure if the node list does not exist or cannot be read, or a node address is invalid
     */
    private @Nullable ClientSetup readBeaconLinkSetup(@Nullable Account account) throws SessionFailure {
        if (!this.commandLine.hasSeedSource()) {
            return null;
        }

        Path nodeListFile = this.commandLine.getSeedsFile();
        List<ConfiguredNode> configuredNodes = new ArrayList<>();

        if (nodeListFile != null) {
            if (!Files.isRegularFile(nodeListFile)) {
                throw SessionFailure.create(RuntimeExitCode.CONFIGURATION_ERROR, null, "The node list does not exist: {0}", nodeListFile);
            }

            try {
                configuredNodes.addAll(KnownNodes.readConfiguredNodes(nodeListFile, null));
            } catch (IOException exception) {
                throw SessionFailure.create(RuntimeExitCode.CONFIGURATION_ERROR, exception,
                                            "The node list cannot be used: {0}", exception.getMessage());
            }
        }

        for (String node : this.commandLine.getSeeds()) {
            try {
                configuredNodes.add(ConfiguredNode.parse(node, null));
            } catch (IllegalArgumentException exception) {
                throw SessionFailure.create(RuntimeExitCode.CONFIGURATION_ERROR, null, "The node {0} is invalid: {1}", node, exception.getMessage());
            }
        }

        LOGGER.info("BEACON.LINK: {0} configured nodes, peers file {1}", configuredNodes.size(), this.commandLine.getPeersFile());

        return ClientSetup.of(account, configuredNodes, this.commandLine.getPeersFile());
    }

    private @NotNull InstallLayout resolveInstall() throws SessionFailure {
        Path configured = this.commandLine.getInstall();
        InstallLayout install = configured != null ? InstallLayout.of(configured)
                                                   : InstallLayout.detect(RuntimeSession.class, InstallLayout.RUNTIME_FOLDER);

        if (install == null) {
            throw SessionFailure.create(RuntimeExitCode.CONFIGURATION_ERROR, null,
                                        "The install folder cannot be found from the runtime location; pass --install.");
        }

        if (!Files.isDirectory(install.getRoot())) {
            throw SessionFailure.create(RuntimeExitCode.CONFIGURATION_ERROR, null, "The install folder does not exist: {0}", install.getRoot());
        }

        LOGGER.info("INSTALL: {0}", install.getRoot());

        return install;
    }
}
