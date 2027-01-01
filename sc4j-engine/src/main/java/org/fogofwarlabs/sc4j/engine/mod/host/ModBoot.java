package org.fogofwarlabs.sc4j.engine.mod.host;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.io.LocalPathUtils;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.permission.PermissionKind;
import org.fogofwarlabs.sc4j.base.permission.PermissionPrompt;
import org.fogofwarlabs.sc4j.base.permission.PermissionStore;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.base.work.WorkService;
import org.fogofwarlabs.sc4j.base.work.WorkSettings;
import org.fogofwarlabs.sc4j.engine.client.host.ClientUserPrompt;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ModFiles;
import org.fogofwarlabs.sc4j.engine.mod.ProgramArguments;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.install.ModLayout;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.settings.SettingsSchema;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValueStore;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesFile;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationProblem;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
import org.fogofwarlabs.sc4j.net.access.NetworkAccess;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Boots what a run of a mod and a run of one of its tools share, and holds what shuts it down. {@link #open} checks the mod and resolves its files;
 * the caller then reads the settings ({@link #readSettings} or {@link #readUsableSettings}), opens the mod's classes ({@link #load}), creates the mod
 * or the tool from them and opens its context ({@link #openContext}). {@link #close} releases what was opened in reverse order, after the shutdown
 * steps the caller added.
 */
final class ModBoot implements AutoCloseable {
    private static final @NotNull Logger LOGGER = Logger.of(ModHost.class);
    private static final @NotNull String WORK_SCOPE_NAME = "mod";

    /**
     * Checks that this engine supports the mod and resolves the mod's files: those of the options ({@link ModHostOptions#findModLayout()}), else the
     * install's.
     *
     * @param source  the mod
     * @param options what the mod runs with
     * @return the created {@link ModBoot} instance, closed by the caller
     * @throws ModException           if the mod needs another engine, or the files of the options are another mod's
     * @throws SettingValuesException if a typed setting is unknown or its value invalid; every problem is logged
     */
    static @NotNull ModBoot open(@NotNull ModSource source, @NotNull ModHostOptions options) throws ModException, SettingValuesException {
        ModManifest manifest = source.getManifest();
        ValidationResult engine = manifest.checkEngine(EngineVersion.CURRENT);

        if (!engine.isValid()) {
            logProblems("MANIFEST", engine);

            throw ModException.create("The mod {0} needs an unsupported engine version.", manifest.getId());
        }

        ModLayout layout = resolveLayout(options, manifest);

        LOGGER.info("MOD: {0} {1} (engine {2}, entry {3})", manifest.getId(), manifest.getVersion(), manifest.getEngine(), manifest.getEntry());

        SettingValueStore settingsStore = createSettingsStore(options, layout, manifest);

        return new ModBoot(source, options, layout, settingsStore, parseTypedSettings(options, settingsStore.getSchema()));
    }

    private static @NotNull ModLayout resolveLayout(@NotNull ModHostOptions options, @NotNull ModManifest manifest) throws ModException {
        ModLayout layout = options.findModLayout();

        if (layout == null) {
            return options.getInstall().getModLayout(manifest.getId());
        }

        if (!layout.getModId().equals(manifest.getId())) {
            throw ModException.create("The files of the mod {0} are given for the mod {1}.", manifest.getId(), layout.getModId());
        }

        return layout;
    }

    private static @NotNull SettingValueStore createSettingsStore(@NotNull ModHostOptions options, @NotNull ModLayout layout,
                                                                  @NotNull ModManifest manifest) {
        InstallLayout install = options.getInstall();

        return new SettingValueStore(manifest.getRunSettings().withLocale(options.getLocale()), new SettingValuesFile(layout.getSettingsFile()),
                                     new SettingValuesFile(install.getSharedSettingsFile()));
    }

    private static @NotNull TypedSettings parseTypedSettings(@NotNull ModHostOptions options, @NotNull SettingsSchema schema) throws SettingValuesException {
        List<String> texts = options.findSettings() == null ? options.getTypedSettings() : List.of();

        try {
            return TypedSettings.parse(schema, texts, Path.of("").toAbsolutePath());
        } catch (SettingValuesException exception) {
            logProblems("SETTING", exception.getResult());

            throw exception;
        }
    }

    private static @NotNull PermissionStore resolvePermissions(@NotNull ModHostOptions options, @NotNull ModLayout layout,
                                                               @NotNull ModManifest manifest, @NotNull WorkScope work) throws ModException {
        InstallLayout install = options.getInstall();
        PermissionStore permissions = options.findPermissions();

        if (permissions == null) {
            return new PermissionStore(layout.getStorageDirectory(), install.createProtectedPlaces(), PermissionPrompt.unavailable(),
                                       work.getBlocking());
        }

        if (!permissions.getOwnFolder().equals(layout.getStorageDirectory())) {
            throw ModException.create("The permissions of the mod {0} are given for another storage folder: {1}", manifest.getId(),
                                      permissions.getOwnFolder());
        }

        if (!permissions.getProtectedPlaces().isProtected(install.getRoot())) {
            throw ModException.create("The permissions of the mod {0} do not protect the install {1}.", manifest.getId(), install.getRoot());
        }

        return permissions;
    }

    /**
     * Asks in one window for the places outside that links directly in the storage folder lead to, such as a map folder the user moved to another
     * drive. The mod does not know them and could not ask ahead of its first frame. A refusal only leaves them closed.
     *
     * @param layout      the mod's files, whose storage folder exists
     * @param permissions the permissions of the run
     * @throws IOException if the storage folder cannot be read
     */
    private static void askForLinks(@NotNull ModLayout layout, @NotNull PermissionStore permissions) throws IOException {
        List<Permission> outside = new ArrayList<>();

        try (DirectoryStream<Path> entries = Files.newDirectoryStream(layout.getStorageDirectory())) {
            for (Path entry : entries) {
                Path target = LocalPathUtils.findLinkTarget(entry);

                if (target == null) {
                    continue;
                }

                // A share is not looked at before the answer; a folder permission fits both.
                boolean isFile = !LocalPathUtils.isNetworkShare(target) && Files.isRegularFile(target);
                Permission permission = Permission.of(isFile ? PermissionKind.WRITE_FILE : PermissionKind.WRITE_FOLDER, target.toString());

                if (!permissions.isRealGranted(permission)) {
                    outside.add(permission);
                }
            }
        }

        if (!outside.isEmpty()) {
            permissions.getPermissions().request(outside.toArray(Permission[]::new)).join();
        }
    }

    /**
     * Logs each problem of a check as an error.
     *
     * @param subject the checked part of the mod, the start of the log lines
     * @param result  the result of the check
     */
    static void logProblems(@NotNull String subject, @NotNull ValidationResult result) {
        for (ValidationProblem problem : result.getProblems()) {
            LOGGER.error("{0}: {1}", subject, problem.describe());
        }
    }


    private final @NotNull ModSource source;
    private final @NotNull ModHostOptions options;

    private final @NotNull ModLayout layout;
    private final @NotNull SettingValueStore settingsStore;
    private final @NotNull TypedSettings typedSettings;

    private final @NotNull Deque<IgnoreException.@NotNull Callback> shutdownSteps;

    /**
     * Creates a {@link ModBoot} instance that opened nothing yet.
     *
     * @param source        the mod
     * @param options       what the mod runs with
     * @param layout        the mod's files
     * @param settingsStore the settings files of the run
     * @param typedSettings the settings the user typed for the run
     */
    private ModBoot(@NotNull ModSource source, @NotNull ModHostOptions options,
                    @NotNull ModLayout layout, @NotNull SettingValueStore settingsStore, @NotNull TypedSettings typedSettings) {
        this.source  = source;
        this.options = options;

        this.layout        = layout;
        this.settingsStore = settingsStore;
        this.typedSettings = typedSettings;

        this.shutdownSteps = new ArrayDeque<>();
    }

    /**
     * @return the mod's files
     */
    @NotNull ModLayout getLayout() {
        return this.layout;
    }

    /**
     * @return the settings files of the run, with the schema resolved for the run's player locale ({@link SettingsSchema#withLocale})
     */
    @NotNull SettingValueStore getSettingsStore() {
        return this.settingsStore;
    }

    /**
     * @return the settings the user typed for the run
     */
    @NotNull TypedSettings getTypedSettings() {
        return this.typedSettings;
    }


    /**
     * Returns the run's settings: the given values ({@link ModHostOptions#findSettings()}), else the typed ones
     * ({@link ModHostOptions#getTypedSettings()}) over the saved ones, which must pass their checks.
     *
     * @return the values of the settings
     * @throws IOException            if a settings file cannot be read or written
     * @throws SettingValuesException if a required setting has no value or a saved one is invalid; every problem is logged
     */
    @NotNull SettingValues readSettings() throws IOException, SettingValuesException {
        SettingValues given = this.options.findSettings();

        if (given != null) {
            return given;
        }

        try {
            return SettingValues.resolve(this.settingsStore.getSchema(), this.readRunSettings());
        } catch (SettingValuesException exception) {
            logProblems("SETTING", exception.getResult());

            throw exception;
        }
    }

    /**
     * Returns the settings a run can use: the given values ({@link ModHostOptions#findSettings()}), else the typed ones
     * ({@link ModHostOptions#getTypedSettings()}) over the saved ones that pass their checks and the defaults of the others. A setting with
     * neither has no value; the saved values that fail their checks are logged.
     *
     * @return the values of the settings
     * @throws IOException            if a settings file cannot be read or written
     * @throws SettingValuesException if a settings file is not in the settings value format; every problem is logged
     */
    @NotNull SettingValues readUsableSettings() throws IOException, SettingValuesException {
        SettingValues given = this.options.findSettings();

        if (given != null) {
            return given;
        }

        ValidationResult.Builder problems = new ValidationResult.Builder();
        Map<String, Object> runValues;

        try {
            runValues = this.readRunSettings();
        } catch (SettingValuesException exception) {
            logProblems("SETTING", exception.getResult());

            throw exception;
        }

        SettingValues settings = SettingValues.resolve(this.settingsStore.getSchema(), runValues, problems);

        for (ValidationProblem problem : problems.build().getProblems()) {
            LOGGER.warning("SETTING: {0}", problem.describe());
        }

        return settings;
    }

    /**
     * Reads the saved values of the settings without a typed value and adds the typed values; an empty directory setting that declares
     * {@code detect} is filled from the installation records and saved.
     *
     * @return the parsed values by setting key
     * @throws IOException            if a settings file cannot be read or written
     * @throws SettingValuesException if a settings file is not in the settings value format
     */
    private @NotNull Map<@NotNull String, @NotNull Object> readRunSettings() throws IOException, SettingValuesException {
        SettingValueStore store = new SettingValueStore(this.typedSettings.getSavedSettings(), this.settingsStore.getModFile(),
                                                        this.settingsStore.getSharedFile());

        LOGGER.info("SETTINGS: {0}, shared {1}, typed {2}", store.getModFile().getPath(), store.getSharedFile().getPath(),
                    this.typedSettings.getValues().keySet());

        Map<String, Object> values = new LinkedHashMap<>(store.resolve(this.options.getInstallationRecords()));

        values.putAll(this.typedSettings.getValues());

        return values;
    }

    /**
     * Creates the mod's storage folder and opens the class loaders of the mod's classes.
     *
     * @return the opened classes of the mod, closed with the boot
     * @throws ModException if a required mod is missing or unusable, or a mod uses what is not open to mods
     * @throws IOException  if the storage folder cannot be created
     */
    @NotNull LoadedMod load() throws ModException, IOException {
        Files.createDirectories(this.layout.getStorageDirectory());
        LOGGER.info("STORAGE: {0}", this.layout.getStorageDirectory());

        LoadedMod loaded = this.source.load(this.options);

        this.shutdownSteps.push(loaded::close);

        return loaded;
    }

    /**
     * Opens what the mod or a tool of it runs with and creates its context: the class loader of the mod's classes becomes the thread's context class
     * loader, the run's work scope opens, the run's permissions are taken ({@link ModHostOptions#findPermissions()}, by default ones that nobody can
     * be asked for) and allow the folders and files the typed settings name, and the user is asked in one window for the places outside that links
     * directly in the storage folder lead to.
     *
     * @param settings   the run's settings
     * @param loaded     the opened classes of the mod
     * @param entryClass the class of the mod or the tool, which the logger is named after
     * @return the context of the run
     * @throws ModException if the given permissions do not fit the mod or the install
     * @throws IOException  if the storage folder cannot be read
     */
    @NotNull ModContext openContext(@NotNull SettingValues settings, @NotNull LoadedMod loaded, @NotNull Class<?> entryClass) throws ModException,
                                                                                                                                     IOException {
        Thread thread = Thread.currentThread();
        ClassLoader previous = thread.getContextClassLoader();

        thread.setContextClassLoader(loaded.getClassLoader());
        this.shutdownSteps.push(() -> thread.setContextClassLoader(previous));

        ModManifest manifest = this.source.getManifest();
        WorkScope work = this.openWork();
        PermissionStore permissions = resolvePermissions(this.options, this.layout, manifest, work);

        this.typedSettings.getPlaces().forEach(permissions::grant);
        askForLinks(this.layout, permissions);

        ClientUserPrompt prompt = this.options.getUserPrompt();
        ModFiles files = new ModFiles(permissions, prompt, work.getBlocking());
        ProgramArguments arguments = ProgramArguments.of(this.options.getArguments(), Path.of(""), permissions, this.options.isArgumentsTyped());

        return new ModContext(manifest, settings,
                              files, new NetworkAccess(permissions), permissions, prompt,
                              this.options.getLocale(), arguments,
                              Logger.of(entryClass), this.options.getTranslator(), this.options.getRuntimeStarter(), work);
    }

    /**
     * Opens the run's work scope under the given scope ({@link ModHostOptions#findWork()}), or under a work service of the boot's own.
     *
     * @return the run's work scope, closed with the boot
     */
    private @NotNull WorkScope openWork() {
        WorkScope parent = this.options.findWork();

        if (parent == null) {
            WorkService service = WorkService.create(WorkSettings.createDefault());

            this.shutdownSteps.push(service::close);
            parent = service.getRoot();
        }

        WorkScope work = parent.openChild(WORK_SCOPE_NAME);

        this.shutdownSteps.push(work::close);

        return work;
    }

    /**
     * Adds a step to the shutdown, which runs before the steps added so far.
     *
     * @param step the step; a failure is ignored
     */
    void addShutdownStep(@NotNull IgnoreException.Callback step) {
        this.shutdownSteps.push(step);
    }


    /**
     * Runs the shutdown steps in reverse order: those of the caller, then the close of the run's work scope and of the boot's own work service if it
     * created one, the restore of the thread's context class loader and the release of the mod's class loaders. A second call does nothing.
     */
    @Override
    public void close() {
        while (!this.shutdownSteps.isEmpty()) {
            IgnoreException.execute(
                    this.shutdownSteps.pop()
            );
        }
    }
}
