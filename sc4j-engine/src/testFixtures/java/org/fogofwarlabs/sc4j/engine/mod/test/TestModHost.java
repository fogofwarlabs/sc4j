package org.fogofwarlabs.sc4j.engine.mod.test;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.platform.HeadlessPlatform;
import org.fogofwarlabs.sc4j.engine.mod.Mod;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.host.InstanceModSource;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHostOptions;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.install.records.InstallationRecords;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.ModManifestReader;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * Boots a mod or runs one of its tools in the test's own process through the engine's {@link ModHost}, the way the runtime does, without a jar, a
 * command line or a window: the install is a test folder, the mod instance comes from the test's class path ({@link InstanceModSource}), the
 * installation records name no program, the locale is English, and the run has the unavailable translator and no Beacon.Link unless the options
 * say otherwise.
 */
public final class TestModHost {
    /**
     * The locale of a test run.
     */
    public static final @NotNull Locale LOCALE = Locale.ENGLISH;

    /**
     * Reads the manifest of a mod from the class path: the {@value ModManifestReader#FILE_NAME} of the class loader of the mod's class, the
     * first one it finds.
     *
     * @param modClass the class of the mod
     * @return the validated manifest
     * @throws IOException       if the class path holds no manifest or it cannot be read
     * @throws ManifestException if the manifest is invalid
     */
    public static @NotNull ModManifest readManifest(@NotNull Class<? extends Mod> modClass) throws IOException, ManifestException {
        ClassLoader loader = modClass.getClassLoader();

        try (InputStream input = loader.getResourceAsStream(ModManifestReader.FILE_NAME)) {
            if (input == null) {
                throw Exceptions.newIOException("The class path of {0} holds no {1}", modClass.getName(), ModManifestReader.FILE_NAME);
            }

            return ModManifestReader.parse(input.readAllBytes());
        }
    }

    /**
     * Creates the options of a test run: the install in a test folder, no installation records, {@link #LOCALE} and the headless client
     * platform.
     *
     * @param folder the folder of the test install
     * @return the created {@link ModHostOptions.Builder} instance, open for more options
     */
    public static @NotNull ModHostOptions.Builder createOptions(@NotNull Path folder) {
        return new ModHostOptions.Builder(InstallLayout.of(folder.toAbsolutePath().normalize()))
                .setInstallationRecords(InstallationRecords.NONE)
                .setLocale(LOCALE)
                .setClientPlatform(new HeadlessPlatform());
    }

    /**
     * Boots a mod instance with the options of a test run and the mod's own arguments, taken as typed by the user
     * ({@link ModHostOptions.Builder#setArgumentsTyped}).
     *
     * @param manifest  the validated manifest of the mod
     * @param mod       the mod, not loaded yet
     * @param folder    the folder of the test install
     * @param arguments the mod's own arguments
     * @return the created {@link ModHost} instance, closed by the caller
     * @throws ModException           if the mod refuses the run or cannot be loaded
     * @throws IOException            if the settings files cannot be read or the storage folder cannot be created
     * @throws SettingValuesException if the saved settings are missing or invalid
     */
    public static @NotNull ModHost open(@NotNull ModManifest manifest, @NotNull Mod mod, @NotNull Path folder, @NotNull String @NotNull ... arguments) throws ModException,
                                                                                                                                                              IOException,
                                                                                                                                                              SettingValuesException {
        return ModHost.open(InstanceModSource.of(manifest, mod),
                            createOptions(folder).setArguments(List.of(arguments)).setArgumentsTyped(true).build());
    }

    /**
     * Runs a tool of a mod with the options of a test run and the tool's arguments, taken as typed by the user
     * ({@link ModHostOptions.Builder#setArgumentsTyped}). The mod is not loaded; the tool's class comes from the class loader of the mod's class.
     *
     * @param manifest  the validated manifest of the mod
     * @param mod       the mod, not loaded yet
     * @param folder    the folder of the test install
     * @param toolId    the id of an entry of the manifest's {@code tools}
     * @param arguments the tool's arguments
     * @return the tool's exit status
     * @throws ModException           if the mod has no such tool, or the tool cannot be created, refuses its arguments or fails
     * @throws IOException            if the settings files cannot be read or the storage folder cannot be created
     * @throws SettingValuesException if a settings file is not in the settings value format
     */
    public static int runTool(@NotNull ModManifest manifest, @NotNull Mod mod, @NotNull Path folder, @NotNull String toolId,
                              @NotNull String @NotNull ... arguments) throws ModException, IOException, SettingValuesException {
        return ModHost.runTool(InstanceModSource.of(manifest, mod),
                               createOptions(folder).setArguments(List.of(arguments)).setArgumentsTyped(true).build(), toolId);
    }


    private TestModHost() {
    }
}
