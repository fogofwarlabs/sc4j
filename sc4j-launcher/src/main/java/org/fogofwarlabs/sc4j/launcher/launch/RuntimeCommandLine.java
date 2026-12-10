package org.fogofwarlabs.sc4j.launcher.launch;

import org.fogofwarlabs.sc4j.beaconlink.protocol.file.NodeListFile;
import org.fogofwarlabs.sc4j.install.BeaconLinkFiles;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.install.ModFiles;
import org.fogofwarlabs.sc4j.runtime.link.LauncherLinkAddress;
import org.fogofwarlabs.sc4j.runtime.link.RuntimeArguments;
import org.fogofwarlabs.sc4j.translate.service.model.TranslationDevice;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Builds the command line that starts the runtime for one mod: the Java program, the arguments of the runtime's {@link #LAUNCH_FILE} and
 * the runtime's options ({@link RuntimeArguments}):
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
 *     --launcher-link <install>/userdata/run/launcher-<pid>.sock, when the launcher's link is open
 *     --translation-preset <preset id>, when the launcher translates with an installed preset
 *     --translation-device cpu, when it does and its model runs on the CPU only
 *}
 * {@code --seeds} is left out while neither seed list exists. Each path is one argument. The token of the launcher's link goes into the
 * environment variable {@value LauncherLinkAddress#TOKEN_ENVIRONMENT_VARIABLE} of the process ({@link #getEnvironment()}), never on the command
 * line. A program file the install lacks is reported by {@link #getMissingProgram()}.
 */
public final class RuntimeCommandLine {
    /**
     * The file of the runtime distribution's {@code bin} folder that holds the Java arguments that start the runtime, one per line.
     */
    public static final @NotNull String LAUNCH_FILE = "sc4j-runtime.launch";

    /**
     * The token of {@link #LAUNCH_FILE} that stands for the runtime distribution's folder.
     */
    public static final @NotNull String APPLICATION_HOME_TOKEN = "${APP_HOME}";

    private static final @NotNull String WINDOWS_JAVA = "java.exe";
    private static final @NotNull String UNIX_JAVA = "java";
    private static final @NotNull String BINARY_FOLDER = "bin";
    private static final @NotNull String LIBRARY_FOLDER = "lib";
    private static final @NotNull String JAVA_HOME_PROPERTY = "java.home";
    private static final @NotNull String TEMPORARY_DIRECTORY_OPTION = "-Djava.io.tmpdir=";

    private static final @NotNull String QUOTE = "\"";
    private static final @NotNull String ARGUMENT_SEPARATOR = " ";
    private static final @NotNull String WINDOWS_NAME_PREFIX = "windows";
    private static final @NotNull String OPERATING_SYSTEM_PROPERTY = "os.name";

    /**
     * Creates a {@link RuntimeCommandLine} instance for a mod of an install.
     *
     * @param install           the install
     * @param modId             the mod id, which names the settings file, the storage folder and the log folder
     * @param modJar            the mod jar
     * @param accountDirectory  the folder of the account the game runs with
     * @param portMapping       whether the game's Beacon.Link sessions map their socket on the router
     * @param launcherLink      the address of the launcher's link, or {@code null} if the launcher has no link
     * @param translationPreset the id of the installed preset the launcher translates with, or {@code null} for none
     * @param translationDevice the device the launcher's translation model runs on
     * @param language          the language the launcher shows, the player's language of the game
     * @param javaHome          the Java runtime that runs the runtime
     * @param windows           whether the runtime runs on Windows (Java program {@value #WINDOWS_JAVA})
     * @return the created {@link RuntimeCommandLine} instance
     */
    public static @NotNull RuntimeCommandLine create(@NotNull InstallLayout install, @NotNull String modId, @NotNull Path modJar,
                                                     @NotNull Path accountDirectory, boolean portMapping, @Nullable LauncherLinkAddress launcherLink,
                                                     @Nullable String translationPreset, @NotNull TranslationDevice translationDevice,
                                                     @NotNull Locale language,
                                                     @NotNull Path javaHome, boolean windows) {
        List<String> arguments = new ArrayList<>();
        ModFiles files = install.getModFiles(modId);
        BeaconLinkFiles beaconLinkFiles = install.getBeaconLinkFiles();
        Path settingsFile = files.getSettingsFile();
        NodeListFile nodesFile = new NodeListFile(beaconLinkFiles.getNodesFile());
        Path seedsFile = nodesFile.selectExistingOr(new NodeListFile(beaconLinkFiles.getSeedsFile())).getPath();
        Path java = getJavaProgram(javaHome, windows);
        Path missingProgram = addProgram(arguments, install, java);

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

        arguments.addAll(runtimeArguments.build().toArguments());

        Map<String, String> environment = launcherLink == null ? Map.of()
                                                               : Map.of(LauncherLinkAddress.TOKEN_ENVIRONMENT_VARIABLE, launcherLink.getTokenText());

        return new RuntimeCommandLine(arguments, environment, install.getRoot(), settingsFile, files.getLogDirectory(), missingProgram);
    }

    /**
     * Adds the Java program and the arguments of the runtime's {@link #LAUNCH_FILE} that start the runtime.
     *
     * @param arguments the list that receives the arguments
     * @param install   the install
     * @param java      the Java program
     * @return the program file the install lacks, or {@code null} if it has them all ({@link #findMissingProgram})
     */
    static @Nullable Path addProgram(@NotNull List<@NotNull String> arguments, @NotNull InstallLayout install, @NotNull Path java) {
        List<String> launchArguments = readLaunchArguments(install);

        arguments.add(java.toString());

        if (launchArguments != null) {
            arguments.addAll(launchArguments);
        }

        return findMissingProgram(install, java, launchArguments != null);
    }

    /**
     * Creates the runtime options that name the install, the mod jar and the mod's settings file, storage and log folders.
     *
     * @param install the install
     * @param files   the files of the mod
     * @param modJar  the mod jar
     * @return the created {@link RuntimeArguments.Builder} instance with these options
     */
    static @NotNull RuntimeArguments.Builder createModArguments(@NotNull InstallLayout install, @NotNull ModFiles files, @NotNull Path modJar) {
        return new RuntimeArguments.Builder().setInstall(install.getRoot())
                                             .setMod(modJar)
                                             .setSettings(files.getSettingsFile())
                                             .setStorage(files.getStorageDirectory())
                                             .setLog(files.getLogDirectory());
    }

    /**
     * @return the Java runtime the launcher runs on
     */
    public static @NotNull Path getLauncherJavaHome() {
        return Path.of(System.getProperty(JAVA_HOME_PROPERTY));
    }

    /**
     * @return {@code true} if the launcher runs on Windows, {@code false} otherwise
     */
    public static boolean isWindows() {
        return System.getProperty(OPERATING_SYSTEM_PROPERTY, "").toLowerCase(Locale.ROOT).startsWith(WINDOWS_NAME_PREFIX);
    }

    /**
     * Returns the Java program of a Java runtime.
     *
     * @param javaHome the Java runtime
     * @param windows  whether the program runs on Windows (Java program {@value #WINDOWS_JAVA})
     * @return the Java program {@code <java home>/bin/java}
     */
    public static @NotNull Path getJavaProgram(@NotNull Path javaHome, boolean windows) {
        return javaHome.resolve(BINARY_FOLDER).resolve(windows ? WINDOWS_JAVA : UNIX_JAVA);
    }

    /**
     * Reads the Java arguments of the runtime's {@link #LAUNCH_FILE}: one per non-blank line, stripped, with {@link #APPLICATION_HOME_TOKEN}
     * replaced by the runtime distribution's folder.
     *
     * @param install the install
     * @return the arguments, or {@code null} if the file cannot be read
     */
    static @Nullable List<@NotNull String> readLaunchArguments(@NotNull InstallLayout install) {
        List<String> arguments = new ArrayList<>();

        try {
            for (String line : Files.readAllLines(install.getRuntimeScript(LAUNCH_FILE), StandardCharsets.UTF_8)) {
                if (!line.isBlank()) {
                    arguments.add(line.strip().replace(APPLICATION_HOME_TOKEN, install.getRuntimeDirectory().toString()));
                }
            }
        } catch (IOException exception) {
            return null;
        }

        return arguments;
    }

    /**
     * Finds the program file an install lacks to start a Java program of the runtime distribution.
     *
     * @param install        the install
     * @param java           the Java program
     * @param launchFileRead whether the runtime's {@link #LAUNCH_FILE} could be read
     * @return the first missing of the Java program, the launch file and the runtime library folder, or {@code null} if none is missing
     */
    static @Nullable Path findMissingProgram(@NotNull InstallLayout install, @NotNull Path java, boolean launchFileRead) {
        Path libraries = install.getRuntimeDirectory().resolve(LIBRARY_FOLDER);

        if (!Files.isRegularFile(java)) {
            return java;
        }

        if (!launchFileRead) {
            return install.getRuntimeScript(LAUNCH_FILE);
        }

        return Files.isDirectory(libraries, LinkOption.NOFOLLOW_LINKS) ? null : libraries;
    }

    /**
     * Finds the JVM's temporary folder that a command line names.
     *
     * @param arguments the Java program followed by its arguments
     * @return the folder of the first {@code -Djava.io.tmpdir=} option, or {@code null} if there is none
     */
    static @Nullable Path findTemporaryDirectory(@NotNull List<@NotNull String> arguments) {
        for (String argument : arguments) {
            if (argument.startsWith(TEMPORARY_DIRECTORY_OPTION)) {
                return Path.of(argument.substring(TEMPORARY_DIRECTORY_OPTION.length()));
            }
        }

        return null;
    }


    private final @NotNull List<@NotNull String> arguments;
    private final @NotNull Map<@NotNull String, @NotNull String> environment;
    private final @NotNull Path workingDirectory;

    private final @NotNull Path settingsFile;
    private final @NotNull Path logDirectory;

    private final @Nullable Path missingProgram;

    /**
     * Creates a {@link RuntimeCommandLine} instance.
     *
     * @param arguments        the Java program followed by its arguments
     * @param environment      the variables the process gets in addition to the launcher's environment
     * @param workingDirectory the install folder, the runtime's working folder
     * @param settingsFile     the settings value file the runtime reads
     * @param logDirectory     the folder of the runtime's log files
     * @param missingProgram   the program file the install lacks, or {@code null} if it has them all
     */
    private RuntimeCommandLine(@NotNull List<@NotNull String> arguments, @NotNull Map<@NotNull String, @NotNull String> environment,
                               @NotNull Path workingDirectory, @NotNull Path settingsFile, @NotNull Path logDirectory,
                               @Nullable Path missingProgram) {
        this.arguments        = List.copyOf(arguments);
        this.environment      = Map.copyOf(environment);
        this.workingDirectory = workingDirectory;

        this.settingsFile = settingsFile;
        this.logDirectory = logDirectory;

        this.missingProgram = missingProgram;
    }

    /**
     * @return the Java program followed by its arguments, one path per argument
     */
    public @NotNull List<@NotNull String> getArguments() {
        return this.arguments;
    }

    /**
     * @return the variables the process gets in addition to the launcher's environment, which {@link #describe()} leaves out
     */
    public @NotNull Map<@NotNull String, @NotNull String> getEnvironment() {
        return this.environment;
    }

    /**
     * @return the Java program that starts the runtime
     */
    public @NotNull Path getProgram() {
        return Path.of(this.arguments.getFirst());
    }

    /**
     * @return the JVM's temporary folder the command line names, or {@code null} if it names none
     */
    public @Nullable Path getTemporaryDirectory() {
        return findTemporaryDirectory(this.arguments);
    }

    /**
     * @return the Java program, the launch file or the runtime library folder that the install lacks, or {@code null} if it has them all
     */
    public @Nullable Path getMissingProgram() {
        return this.missingProgram;
    }

    /**
     * @return the install folder, the runtime's working folder
     */
    public @NotNull Path getWorkingDirectory() {
        return this.workingDirectory;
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

    /**
     * Describes the command line on one line for the user, with arguments that hold spaces in double quotes.
     *
     * @return the command line text
     */
    public @NotNull String describe() {
        List<String> parts = new ArrayList<>(this.arguments.size());

        for (String argument : this.arguments) {
            parts.add(argument.isEmpty() || argument.contains(ARGUMENT_SEPARATOR) ? QUOTE + argument + QUOTE : argument);
        }

        return String.join(ARGUMENT_SEPARATOR, parts);
    }
}
