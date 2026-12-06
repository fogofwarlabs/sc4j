package org.fogofwarlabs.sc4j.runtime.session;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.log.Logging;
import org.fogofwarlabs.sc4j.base.log.RollingLogFile;
import org.fogofwarlabs.sc4j.base.version.Sc4jVersion;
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
 * Runs one mod from its jar: turns the command line into the options of the engine's {@link ModHost}, wires the run's Beacon.Link,
 * launcher link and translator, and boots, launches and shuts down the mod through the host:
 * <ol>
 * <li>open the log, check the command line and paths, read the account folder the command line names ({@code --account}) and start using
 * it, which keeps it from being deleted while the run lasts but never from other runs, and read the seeds it names ({@code --seeds},
 * {@code --seed}); set up where the native backends load their libraries from, before any of them loads
 * ({@code lib/natives} of the runtime's folder, a property already set wins);</li>
 * <li>read and validate the manifest ({@link JarModSource}); resolve the mod's files (the install's, with the settings file, storage and log
 * folders the command line names); once the log is open, connect to the launcher that started the run when the command line names its link
 * ({@code --launcher-link}, with the token of the environment variable {@value LauncherLinkAddress#TOKEN_ENVIRONMENT_VARIABLE}); a link that
 * cannot be connected is logged and the run goes on without it;</li>
 * <li>open the mod's translator: over the launcher link when the run has one, which translates with a local service of the preset the
 * command line names ({@code --translation-preset}, on {@code --translation-device}) once the link closes; without a link a local service
 * of that preset; else a translator that answers every request as unavailable. A preset id that SC4J does not offer is logged and gives no
 * local service;</li>
 * <li>boot the mod in a {@link ModHost} with the player's language ({@code --language}), the mod's arguments and a Beacon.Link factory for the
 * account, the seeds and the peers file ({@code --peers}) when the command line names a seed source (the Beacon.Link opens nothing until the
 * mod opens a session; without an account it plays as a guest) and the run's release status, which reads the latest SC4J release once when
 * the mod first asks for it: from the launcher's own look over the launcher link when the run has one ({@link LauncherReleaseReader}), else
 * from the SC4J releases;</li>
 * <li>run the tool the command line names ({@code --tool}), or launch the mod with the launch request of the command line: the headless task
 * ({@code --task}) or the client, the {@code --replay} with the mod's format it is in, the {@code --join} target and the client's
 * {@code --input-script}, whose steps are checked before the launch;</li>
 * <li>shut down in the reverse order of what was opened.</li>
 * </ol>
 * A failure ends the sequence with its {@link RuntimeExitCode}: command line and settings errors with
 * {@link RuntimeExitCode#CONFIGURATION_ERROR}, a mod that cannot be loaded, validated or that refuses the run with
 * {@link RuntimeExitCode#MOD_FAILURE}, and a failure while the mod runs with {@link RuntimeExitCode#RUN_FAILURE}. A mod's refusal is logged with
 * its message; the stack trace is logged for unexpected exceptions and for the cause a refusal carries. A tool that runs to its end gives the
 * process its own exit status ({@link #getToolStatus()}).
 */
public final class RuntimeSession {
    private static final @NotNull Logger LOGGER = Logger.of(RuntimeSession.class);

    /**
     * Parses the command line and runs the session it describes; {@code --help} prints the usage.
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
     * Parses the command line, runs the session it describes and gives the process's exit status: the status of the run's {@link RuntimeExitCode},
     * or the tool's own status when a tool ran to its end.
     *
     * @param arguments the process arguments
     * @return the exit status of the process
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
     * @return the link to the launcher that started the run, or {@code null} before it connects, when the command line names none or when it cannot be connected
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
     * Runs the session sequence and shuts down what it opened, in reverse order.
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

        this.connectLauncherLink();

        String toolId = this.commandLine.getTool();
        Locale language = this.commandLine.getLanguage();
        ModHostOptions options = ModHostOptions.builder(install)
                                               .setFiles(files)
                                               .setLocale(language != null ? language : Locale.getDefault())
                                               .setArguments(toolId == null ? this.commandLine.getModArguments() : List.of())
                                               .setTranslator(this.openTranslator(install))
                                               .setParentClassLoader(this.modParent)
                                               .setBeaconLinkFactory(beaconLinkSetup == null
                                                                     ? null
                                                                     : identity -> this.createBeaconLink(beaconLinkSetup, identity))
                                               .setReleaseStatus(toolId == null ? this.createReleaseStatus() : null)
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
     * Creates the launch request of the command line: the headless task or the client, the replay with the mod's format it is in, the game to
     * join, and for a client run the values of the client's launch options from the mod arguments and the input script, checked here.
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
     * Creates the run's Beacon.Link for the run's identity; a shutdown step closes it after the host.
     */
    private @NotNull BeaconLink createBeaconLink(@NotNull ClientSetup setup, @NotNull ModIdentity identity) {
        ClientBeaconLink beaconLink = ClientBeaconLink.create(setup, ParticipantIdentity.of(identity), this.commandLine.isPortMapping());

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
     * Connects to the launcher's link that the command line names, with the token of the environment; a link that cannot be connected is logged
     * and the session goes on without it.
     */
    private void connectLauncherLink() {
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
            client = LauncherLinkClient.connect(LauncherLinkAddress.of(socket, tokenText), Sc4jVersion.CURRENT.toString());
        } catch (IllegalArgumentException | LauncherLinkException exception) {
            LOGGER.warning("LAUNCHER LINK: none, {0}", exception.getMessage());

            return;
        }

        this.launcherLink = client;

        this.shutdownSteps.push(client::close);
        LOGGER.info("LAUNCHER LINK: {0}", socket);
    }

    /**
     * Creates the run's release status: it reads the latest SC4J release from the launcher's look over the launcher link when the session has
     * one, with the SC4J releases as the fallback, else from the SC4J releases.
     *
     * @return the release status of the run
     */
    private @NotNull ReleaseStatus createReleaseStatus() {
        LauncherLinkClient link = this.launcherLink;

        if (link == null) {
            return ReleaseStatus.ofRunningVersion();
        }

        return ReleaseStatus.ofReader(Sc4jVersion.CURRENT, new LauncherReleaseReader(link, ReleaseReader.ofSc4jReleases()));
    }

    /**
     * Opens the mod's translator: a {@link LinkTranslator} over the launcher link when the session has one, with a local service of the preset
     * the command line names for the time after the link closes; without a link a local {@link TranslationService} of that preset; else the
     * unavailable translator. The translator is closed by a shutdown step.
     *
     * @param install the install, whose translation files hold the presets
     * @return the translator of the run
     * @throws SessionFailure if the command line names an unknown device
     */
    private @NotNull Translator openTranslator(@NotNull InstallLayout install) throws SessionFailure {
        String presetId = this.commandLine.getTranslationPreset();
        TranslationPreset preset = presetId == null ? null : TranslationPresetUtils.findPreset(presetId);
        TranslationFiles translationFiles = install.getTranslationFiles();
        TranslationModelOptions options = new TranslationModelOptions(this.readTranslationDevice());
        Supplier<TranslationService> localFactory = preset == null ? null : () -> new TranslationService(preset, options, translationFiles);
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
     * Reads the account folder the command line names ({@code --account}) and starts using the account for the run, so that it cannot be
     * deleted meanwhile; other runs of the account are welcome.
     *
     * @return the account in use, or {@code null} for a run without an account (a guest)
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
     * Reads the seeds the command line names, the node list ({@code --seeds}) first, then the nodes named one by one ({@code --seed}).
     *
     * @param account the account in use, or {@code null} for a guest
     * @return the setup of the run's Beacon.Link, or {@code null} if the command line names no seed source, so that the run offers no Beacon.Link
     * @throws SessionFailure if the seed list does not exist or cannot be read, or a seed is invalid
     */
    private @Nullable ClientSetup readBeaconLinkSetup(@Nullable Account account) throws SessionFailure {
        if (!this.commandLine.hasSeedSource()) {
            return null;
        }

        Path seedsFile = this.commandLine.getSeedsFile();
        List<ConfiguredNode> seeds = new ArrayList<>();

        if (seedsFile != null) {
            if (!Files.isRegularFile(seedsFile)) {
                throw SessionFailure.create(RuntimeExitCode.CONFIGURATION_ERROR, null, "The seed list does not exist: {0}", seedsFile);
            }

            try {
                seeds.addAll(KnownNodes.readSeeds(seedsFile, null));
            } catch (IOException exception) {
                throw SessionFailure.create(RuntimeExitCode.CONFIGURATION_ERROR, exception,
                                            "The seed list cannot be used: {0}", exception.getMessage());
            }
        }

        for (String seed : this.commandLine.getSeeds()) {
            try {
                seeds.add(ConfiguredNode.parse(seed, null));
            } catch (IllegalArgumentException exception) {
                throw SessionFailure.create(RuntimeExitCode.CONFIGURATION_ERROR, null, "The seed {0} is invalid: {1}", seed, exception.getMessage());
            }
        }

        LOGGER.info("BEACON.LINK: {0} seeds, peers file {1}", seeds.size(), this.commandLine.getPeersFile());

        return ClientSetup.of(account, seeds, this.commandLine.getPeersFile());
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
