package org.fogofwarlabs.sc4j.launcher.launch;

import org.fogofwarlabs.sc4j.beaconlink.protocol.file.NodeListFile;
import org.fogofwarlabs.sc4j.install.BeaconLinkFiles;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.install.ModLayout;
import org.fogofwarlabs.sc4j.install.runtime.InstalledRuntimeProgram;
import org.fogofwarlabs.sc4j.install.runtime.RuntimeCommand;
import org.fogofwarlabs.sc4j.runtime.link.LauncherLinkAddress;
import org.fogofwarlabs.sc4j.runtime.link.RuntimeArguments;
import org.fogofwarlabs.sc4j.translate.service.model.TranslationDevice;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Builds the command that starts the runtime for one mod: the install's runtime program ({@link InstalledRuntimeProgram}) and the runtime's
 * options ({@link RuntimeArguments}):
 * {@snippet lang = "text":
 * <java home>/bin/java <the lines of <install>/runtime/bin/sc4j-runtime.launch, ${APP_HOME} being <install>/runtime>
 *     --install <install>
 *     --mod <install>/mods/<jar>
 *     --settings <install>/userdata/mods/<modId>/settings.json
 *     --storage <install>/userdata/mods/<modId>
 *     --log <install>/userdata/logs/<modId>
 *     --language <the language tag of the language the launcher shows>
 *     --account <install>/userdata/beaconlink/accounts/<account id>
 *     --seeds <install>/userdata/beaconlink/nodes.json, or <install>/launcher/seeds.json until the user saved a node list
 *     --peers <install>/userdata/beaconlink/peers.json
 *     --no-port-mapping, when the launcher's port mapping setting is off
 *     --launcher-link <install>/userdata/run/<pid>.sock, when the launcher's link is open
 *     --translation-preset <preset id>, when the launcher translates with an installed preset
 *     --translation-device cpu, when it does and its model runs on the CPU only
 *}
 * {@code --seeds} is left out while neither seed list exists. Each path is one argument. The install folder is the working folder. The token
 * of the launcher's link goes into the environment variable {@value LauncherLinkAddress#TOKEN_ENVIRONMENT_VARIABLE} of the process, never on
 * the command line.
 */
public final class RuntimeCommandLine {
    /**
     * Creates a {@link RuntimeCommandLine} instance for a mod of an install.
     *
     * @param install           the install
     * @param modId             the mod id, which names the settings file, the storage folder and the log folder
     * @param modJar            the mod jar
     * @param accountDirectory  the folder of the account the run uses
     * @param portMapping       whether the run's Beacon.Link sessions map their socket on the router
     * @param launcherLink      the address of the launcher's link, or {@code null} if the launcher has no link
     * @param translationPreset the id of the installed preset the launcher translates with, or {@code null} for none
     * @param translationDevice the device the launcher's translation model runs on
     * @param language          the language the launcher shows, which the run uses for the user
     * @param javaHome          the Java runtime that runs the runtime
     * @param windows           whether the runtime runs on Windows (Java program {@code java.exe})
     * @return the created {@link RuntimeCommandLine} instance
     */
    public static @NotNull RuntimeCommandLine create(@NotNull InstallLayout install, @NotNull String modId, @NotNull Path modJar,
                                                     @NotNull Path accountDirectory, boolean portMapping, @Nullable LauncherLinkAddress launcherLink,
                                                     @Nullable String translationPreset, @NotNull TranslationDevice translationDevice,
                                                     @NotNull Locale language,
                                                     @NotNull Path javaHome, boolean windows) {
        ModLayout files = install.getModLayout(modId);
        BeaconLinkFiles beaconLinkFiles = install.getBeaconLinkFiles();
        NodeListFile nodesFile = new NodeListFile(beaconLinkFiles.getNodesFile());
        Path seedsFile = nodesFile.selectExistingOr(new NodeListFile(beaconLinkFiles.getSeedsFile())).getPath();
        RuntimeArguments.Builder runtimeArguments = createModArguments(install, files, modJar);

        runtimeArguments.setLanguage(language)
                        .setAccount(accountDirectory)
                        .setSeedsFile(Files.exists(seedsFile) ? seedsFile : null)
                        .setPeersFile(beaconLinkFiles.getPeersFile())
                        .setPortMapping(portMapping)
                        .setLauncherLink(launcherLink == null ? null : launcherLink.getSocket())
                        .setTranslationPreset(translationPreset)
                        .setTranslationDevice(translationPreset != null && translationDevice != TranslationDevice.AUTOMATIC
                                              ? translationDevice.name().toLowerCase(Locale.ROOT)
                                              : null);

        RuntimeCommand.Builder command = new RuntimeCommand.Builder(InstalledRuntimeProgram.create(install, javaHome, windows));

        command.addArguments(runtimeArguments.build().toArguments())
               .setWorkingDirectory(install.getRoot());

        if (launcherLink != null) {
            command.putEnvironment(LauncherLinkAddress.TOKEN_ENVIRONMENT_VARIABLE, launcherLink.getTokenText());
        }

        return new RuntimeCommandLine(command.build(), files.getSettingsFile(), files.getLogDirectory());
    }

    /**
     * Creates the runtime options that name the install, the mod jar and the mod's settings file, storage and log folders.
     *
     * @param install the install
     * @param files   the files of the mod
     * @param modJar  the mod jar
     * @return the created {@link RuntimeArguments.Builder} instance with these options
     */
    public static @NotNull RuntimeArguments.Builder createModArguments(@NotNull InstallLayout install, @NotNull ModLayout files,
                                                                       @NotNull Path modJar) {
        return new RuntimeArguments.Builder().setInstall(install.getRoot())
                                             .setMod(modJar)
                                             .setSettings(files.getSettingsFile())
                                             .setStorage(files.getStorageDirectory())
                                             .setLog(files.getLogDirectory());
    }


    private final @NotNull RuntimeCommand command;

    private final @NotNull Path settingsFile;
    private final @NotNull Path logDirectory;

    /**
     * Creates a {@link RuntimeCommandLine} instance.
     *
     * @param command      the command that starts the runtime
     * @param settingsFile the settings value file the runtime reads
     * @param logDirectory the folder of the runtime's log files
     */
    private RuntimeCommandLine(@NotNull RuntimeCommand command, @NotNull Path settingsFile, @NotNull Path logDirectory) {
        this.command = command;

        this.settingsFile = settingsFile;
        this.logDirectory = logDirectory;
    }

    /**
     * @return the command that starts the runtime, whose program reports the program file the install lacks
     */
    public @NotNull RuntimeCommand getCommand() {
        return this.command;
    }

    /**
     * @return the settings value file the runtime reads
     */
    public @NotNull Path getSettingsFile() {
        return this.settingsFile;
    }

    /**
     * @return the folder of the runtime's log files
     */
    public @NotNull Path getLogDirectory() {
        return this.logDirectory;
    }
}
