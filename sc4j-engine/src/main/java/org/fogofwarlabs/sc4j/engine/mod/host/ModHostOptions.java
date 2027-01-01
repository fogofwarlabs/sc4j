package org.fogofwarlabs.sc4j.engine.mod.host;

import org.fogofwarlabs.sc4j.base.permission.PermissionStore;
import org.fogofwarlabs.sc4j.base.prompt.UserPrompt;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.beaconlink.api.BeaconLink;
import org.fogofwarlabs.sc4j.engine.client.host.ClientUserPrompt;
import org.fogofwarlabs.sc4j.engine.client.platform.ClientPlatform;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ModServices;
import org.fogofwarlabs.sc4j.engine.mod.RuntimeStarter;
import org.fogofwarlabs.sc4j.engine.mod.identity.ModIdentity;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.install.ModLayout;
import org.fogofwarlabs.sc4j.install.records.InstallationRecords;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.version.ReleaseStatus;
import org.fogofwarlabs.sc4j.translate.Translator;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * Holds what a {@link ModHost} runs a mod with: the install (its shared settings and the mods a jar requires), the mod's files, its permissions and
 * the prompt that asks the user, its pre-run settings, the computer's installation records that fill detected settings, the user's locale, the mod's
 * own arguments, the translator, the starter of new runs of the runtime, the work scope the run's scope opens in, the parent class loader of mod
 * jars, the factory of the run's Beacon.Link, the run's release status and the client platform of a windowed launch. Every part but the install and
 * the client platform has a default, so a test or a tool sets only what it needs; a windowed launch needs the client platform the caller chooses, for
 * example the runtime's desktop platform.
 */
public final class ModHostOptions {
    /**
     * Creates the run's Beacon.Link once the run's mod identity is known. The caller closes what it creates after the mod host is closed.
     */
    @FunctionalInterface
    public interface BeaconLinkFactory {
        /**
         * Creates the run's Beacon.Link; it opens nothing before the mod asks.
         *
         * @param identity the mod identity of the run
         * @return the created Beacon.Link
         */
        @NotNull BeaconLink create(@NotNull ModIdentity identity);
    }

    /**
     * Builds {@link ModHostOptions} instances.
     */
    public static final class Builder {
        private final @NotNull InstallLayout install;
        private @Nullable ModLayout modLayout;
        private @Nullable PermissionStore permissions;
        private @NotNull ClientUserPrompt userPrompt;

        private @Nullable SettingValues settings;
        private @NotNull List<@NotNull String> typedSettings;
        private @NotNull InstallationRecords installationRecords;

        private @NotNull Locale locale;
        private @NotNull List<@NotNull String> arguments;
        private boolean argumentsTyped;

        private @NotNull Translator translator;
        private @NotNull RuntimeStarter runtimeStarter;
        private @Nullable WorkScope work;

        private @NotNull ClassLoader parentClassLoader;

        private @Nullable BeaconLinkFactory beaconLinkFactory;
        private @Nullable ReleaseStatus releaseStatus;

        private @Nullable ClientPlatform clientPlatform;

        /**
         * Creates a {@link Builder} instance with the defaults: the install's files of the mod, permissions that nobody can be asked for, no window
         * for file choices and websites, the settings saved in the mod's files, filled from the computer's installation records, the operating
         * system's locale, no arguments, the unavailable translator, the unavailable runtime starter, a work service of the mod host's own, the class
         * loader of the engine as the parent of mod jars, no Beacon.Link, no release status and no client platform.
         *
         * @param install the install
         */
        public Builder(@NotNull InstallLayout install) {
            this.install     = install;
            this.modLayout   = null;
            this.permissions = null;
            this.userPrompt  = new ClientUserPrompt(UserPrompt.unavailable(), Runnable::run);

            this.settings            = null;
            this.typedSettings       = List.of();
            this.installationRecords = InstallationRecords.system();

            this.locale         = Locale.getDefault();
            this.arguments      = List.of();
            this.argumentsTyped = false;

            this.translator     = Translator.unavailable();
            this.runtimeStarter = RuntimeStarter.unavailable();
            this.work           = null;

            this.parentClassLoader = ModHost.class.getClassLoader();

            this.beaconLinkFactory = null;
            this.releaseStatus     = null;

            this.clientPlatform = null;
        }

        /**
         * Sets the mod's files, for a run that names its own settings file, storage or log folder.
         *
         * @param modLayout the files of the mod the mod host runs
         * @return this instance for chaining
         */
        public @NotNull Builder setModLayout(@NotNull ModLayout modLayout) {
            this.modLayout = modLayout;

            return this;
        }

        /**
         * Sets the permissions of the run, which know the user's answers and ask the launcher. Their own folder is the storage folder of the mod's
         * files.
         *
         * @param permissions the permissions, or {@code null} for permissions that nobody can be asked for
         * @return this instance for chaining
         */
        public @NotNull Builder setPermissions(@Nullable PermissionStore permissions) {
            this.permissions = permissions;

            return this;
        }

        /**
         * Sets who shows the file windows and asks before a website opens; the client's window steps aside for it. The permissions of the run
         * ({@link #setPermissions}) ask through the same prompt.
         *
         * @param userPrompt the prompt
         * @return this instance for chaining
         */
        public @NotNull Builder setUserPrompt(@NotNull ClientUserPrompt userPrompt) {
            this.userPrompt = userPrompt;

            return this;
        }

        /**
         * Sets the run's settings instead of the values saved in the mod's settings files.
         *
         * @param settings the validated values of the manifest's run settings ({@link ModManifest#getRunSettings()})
         * @return this instance for chaining
         */
        public @NotNull Builder setSettings(@NotNull SettingValues settings) {
            this.settings = settings;

            return this;
        }

        /**
         * Sets values of single settings for this run, given on a command line. They override the saved values and are not saved. The mod gets the
         * permission to read the folders and files they name. They are ignored if the options contain all settings of the run ({@link #setSettings}).
         * <p>
         * A list setting is given once per element. A relative path of a {@code directory} or {@code file} setting is resolved against the working
         * folder.
         *
         * @param typedSettings the settings, each {@code key=value}, copied
         * @return this instance for chaining
         */
        public @NotNull Builder setTypedSettings(@NotNull List<@NotNull String> typedSettings) {
            this.typedSettings = List.copyOf(typedSettings);

            return this;
        }

        /**
         * Sets the installation records that fill an empty directory setting that declares {@code detect}.
         *
         * @param installationRecords the records
         * @return this instance for chaining
         */
        public @NotNull Builder setInstallationRecords(@NotNull InstallationRecords installationRecords) {
            this.installationRecords = installationRecords;

            return this;
        }

        /**
         * Sets the user's locale.
         *
         * @param locale the locale
         * @return this instance for chaining
         */
        public @NotNull Builder setLocale(@NotNull Locale locale) {
            this.locale = locale;

            return this;
        }

        /**
         * Sets the mod's own arguments.
         *
         * @param arguments the arguments, copied
         * @return this instance for chaining
         */
        public @NotNull Builder setArguments(@NotNull List<@NotNull String> arguments) {
            this.arguments = List.copyOf(arguments);

            return this;
        }

        /**
         * Sets who wrote the arguments. The default is a mod, whose paths are asked for like any other.
         *
         * @param argumentsTyped {@code true} if the user typed them on a command line, {@code false} if a mod gave them
         * @return this instance for chaining
         */
        public @NotNull Builder setArgumentsTyped(boolean argumentsTyped) {
            this.argumentsTyped = argumentsTyped;

            return this;
        }

        /**
         * Sets the translator of the run; the caller closes it after the mod host is closed.
         *
         * @param translator the translator
         * @return this instance for chaining
         */
        public @NotNull Builder setTranslator(@NotNull Translator translator) {
            this.translator = translator;

            return this;
        }

        /**
         * Sets the starter of new runs of the runtime with the mod ({@link ModContext#getRuntimeStarter()}).
         *
         * @param runtimeStarter the starter
         * @return this instance for chaining
         */
        public @NotNull Builder setRuntimeStarter(@NotNull RuntimeStarter runtimeStarter) {
            this.runtimeStarter = runtimeStarter;

            return this;
        }

        /**
         * Sets the parent of the class loaders of mod jars, which provides the engine and the process's libraries.
         *
         * @param parentClassLoader the class loader
         * @return this instance for chaining
         */
        public @NotNull Builder setParentClassLoader(@NotNull ClassLoader parentClassLoader) {
            this.parentClassLoader = parentClassLoader;

            return this;
        }

        /**
         * Sets the factory of the run's Beacon.Link.
         *
         * @param beaconLinkFactory the factory, or {@code null} for a run without Beacon.Link
         * @return this instance for chaining
         */
        public @NotNull Builder setBeaconLinkFactory(@Nullable BeaconLinkFactory beaconLinkFactory) {
            this.beaconLinkFactory = beaconLinkFactory;

            return this;
        }

        /**
         * Sets the work scope the run's scope opens in ({@link ModContext#getWork()}), for example the root of
         * the process's work service; the caller closes it after the mod host is closed.
         *
         * @param work the parent scope, or {@code null} for a work service the mod host creates and closes itself
         * @return this instance for chaining
         */
        public @NotNull Builder setWork(@Nullable WorkScope work) {
            this.work = work;

            return this;
        }

        /**
         * Sets the run's release status, which the mod finds in its services
         * ({@link ModServices#findReleaseStatus()}).
         *
         * @param releaseStatus the release status, or {@code null} for a run without it
         * @return this instance for chaining
         */
        public @NotNull Builder setReleaseStatus(@Nullable ReleaseStatus releaseStatus) {
            this.releaseStatus = releaseStatus;

            return this;
        }

        /**
         * Sets the client platform a windowed launch runs on, for example the headless platform of a test.
         *
         * @param clientPlatform the platform, or {@code null} for none: the run has tasks only
         * @return this instance for chaining
         */
        public @NotNull Builder setClientPlatform(@Nullable ClientPlatform clientPlatform) {
            this.clientPlatform = clientPlatform;

            return this;
        }

        /**
         * Builds a {@link ModHostOptions} instance with the options set.
         *
         * @return the created {@link ModHostOptions} instance
         */
        public @NotNull ModHostOptions build() {
            return new ModHostOptions(this);
        }
    }

    private final @NotNull InstallLayout install;
    private final @Nullable ModLayout modLayout;
    private final @Nullable PermissionStore permissions;
    private final @NotNull ClientUserPrompt userPrompt;

    private final @Nullable SettingValues settings;
    private final @NotNull List<@NotNull String> typedSettings;
    private final @NotNull InstallationRecords installationRecords;

    private final @NotNull Locale locale;
    private final @NotNull List<@NotNull String> arguments;
    private final boolean argumentsTyped;

    private final @NotNull Translator translator;
    private final @NotNull RuntimeStarter runtimeStarter;
    private final @Nullable WorkScope work;

    private final @NotNull ClassLoader parentClassLoader;

    private final @Nullable BeaconLinkFactory beaconLinkFactory;
    private final @Nullable ReleaseStatus releaseStatus;

    private final @Nullable ClientPlatform clientPlatform;

    /**
     * Creates a {@link ModHostOptions} instance.
     *
     * @param builder the builder
     */
    private ModHostOptions(@NotNull Builder builder) {
        this.install     = builder.install;
        this.modLayout   = builder.modLayout;
        this.permissions = builder.permissions;
        this.userPrompt  = builder.userPrompt;

        this.settings            = builder.settings;
        this.typedSettings       = builder.typedSettings;
        this.installationRecords = builder.installationRecords;

        this.locale         = builder.locale;
        this.arguments      = builder.arguments;
        this.argumentsTyped = builder.argumentsTyped;

        this.translator     = builder.translator;
        this.runtimeStarter = builder.runtimeStarter;
        this.work           = builder.work;

        this.parentClassLoader = builder.parentClassLoader;

        this.beaconLinkFactory = builder.beaconLinkFactory;
        this.releaseStatus     = builder.releaseStatus;

        this.clientPlatform = builder.clientPlatform;
    }

    /**
     * @return the install: its shared settings and its mods folder, where a mod jar's required mods are found
     */
    public @NotNull InstallLayout getInstall() {
        return this.install;
    }

    /**
     * @return the mod's files, or {@code null} for the install's files of the mod
     */
    public @Nullable ModLayout findModLayout() {
        return this.modLayout;
    }

    /**
     * @return the permissions of the run, or {@code null} for permissions that nobody can be asked for
     */
    public @Nullable PermissionStore findPermissions() {
        return this.permissions;
    }

    /**
     * @return the prompt that shows the file windows and asks before a website opens
     */
    public @NotNull ClientUserPrompt getUserPrompt() {
        return this.userPrompt;
    }

    /**
     * @return the mod's pre-run settings, or {@code null} for the values saved in its settings files
     */
    public @Nullable SettingValues findSettings() {
        return this.settings;
    }

    /**
     * @return the values of single settings for this run, each {@code key=value} as the user typed it
     */
    public @NotNull List<@NotNull String> getTypedSettings() {
        return this.typedSettings;
    }

    /**
     * @return the installation records that fill an empty directory setting that declares {@code detect}
     */
    public @NotNull InstallationRecords getInstallationRecords() {
        return this.installationRecords;
    }

    /**
     * @return the user's locale
     */
    public @NotNull Locale getLocale() {
        return this.locale;
    }

    /**
     * @return the mod's own arguments
     */
    public @NotNull List<@NotNull String> getArguments() {
        return this.arguments;
    }

    /**
     * @return {@code true} if the user typed the arguments, {@code false} if a mod gave them
     */
    public boolean isArgumentsTyped() {
        return this.argumentsTyped;
    }

    /**
     * @return the translator of the run
     */
    public @NotNull Translator getTranslator() {
        return this.translator;
    }

    /**
     * @return the starter of new runs of the runtime with the mod
     */
    public @NotNull RuntimeStarter getRuntimeStarter() {
        return this.runtimeStarter;
    }

    /**
     * @return the work scope the run's scope opens in, or {@code null} for a work service the mod host creates and closes itself
     */
    public @Nullable WorkScope findWork() {
        return this.work;
    }

    /**
     * @return the parent of the class loaders of mod jars
     */
    public @NotNull ClassLoader getParentClassLoader() {
        return this.parentClassLoader;
    }

    /**
     * @return the factory of the run's Beacon.Link, or {@code null} for a run without Beacon.Link
     */
    public @Nullable BeaconLinkFactory findBeaconLinkFactory() {
        return this.beaconLinkFactory;
    }

    /**
     * @return the run's release status, or {@code null} for a run without it
     */
    public @Nullable ReleaseStatus findReleaseStatus() {
        return this.releaseStatus;
    }

    /**
     * @return the client platform a windowed launch runs on, or {@code null} if the run has none
     */
    public @Nullable ClientPlatform findClientPlatform() {
        return this.clientPlatform;
    }
}
