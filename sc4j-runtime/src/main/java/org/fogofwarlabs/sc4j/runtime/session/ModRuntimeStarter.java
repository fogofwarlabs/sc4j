package org.fogofwarlabs.sc4j.runtime.session;

import org.fogofwarlabs.sc4j.base.system.OperatingSystemUtils;
import org.fogofwarlabs.sc4j.engine.mod.RuntimeStarter;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.install.ModFiles;
import org.fogofwarlabs.sc4j.install.runtime.ClasspathRuntimeProgram;
import org.fogofwarlabs.sc4j.install.runtime.InstalledRuntimeProgram;
import org.fogofwarlabs.sc4j.install.runtime.RuntimeCommand;
import org.fogofwarlabs.sc4j.install.runtime.RuntimeProgram;
import org.fogofwarlabs.sc4j.runtime.RuntimeMain;
import org.fogofwarlabs.sc4j.runtime.link.RuntimeArguments;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.security.CodeSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Creates the commands of new runs of the runtime with the mod of a runtime session: the install's runtime program
 * ({@link InstalledRuntimeProgram}) when the running runtime is the install's, else the class path of the running JVM
 * ({@link ClasspathRuntimeProgram}), as a run from the sources is; then {@code --install}, {@code --mod}, the mod's settings file, storage and
 * log folders, the language of the run when its command line names one, and the mod arguments after {@code --}. The install folder is the
 * working folder.
 */
final class ModRuntimeStarter implements RuntimeStarter {
    private static final @NotNull String CLASS_PATH_PROPERTY = "java.class.path";
    private static final @NotNull List<@NotNull String> SOURCE_RUN_JVM_OPTIONS = List.of("--enable-native-access=ALL-UNNAMED");
    private static final @NotNull List<@NotNull String> MAC_JVM_OPTIONS = List.of("-XstartOnFirstThread", "-Djava.awt.headless=true");

    /**
     * Finds the program that starts the runtime the way the running one was started: the install's program when the running runtime's classes
     * are in the install's runtime folder, else the class path of the running JVM with the JVM options of a run from the sources.
     *
     * @param install the install
     * @return the program
     */
    static @NotNull RuntimeProgram findCurrentProgram(@NotNull InstallLayout install) {
        Path javaHome = RuntimeProgram.getCurrentJavaHome();
        boolean windows = OperatingSystemUtils.isCurrentSystemWindows();
        Path location = findCodeLocation();

        if (location != null && location.startsWith(install.getRuntimeDirectory().toAbsolutePath().normalize())) {
            return InstalledRuntimeProgram.create(install, javaHome, windows);
        }

        List<String> jvmOptions = new ArrayList<>(SOURCE_RUN_JVM_OPTIONS);
        List<Path> classPath = new ArrayList<>();

        if (OperatingSystemUtils.isCurrentSystemMac()) {
            jvmOptions.addAll(MAC_JVM_OPTIONS);
        }

        for (String entry : System.getProperty(CLASS_PATH_PROPERTY, "").split(File.pathSeparator)) {
            if (!entry.isEmpty()) {
                classPath.add(Path.of(entry));
            }
        }

        return ClasspathRuntimeProgram.create(javaHome, windows, jvmOptions, classPath, RuntimeMain.class.getName());
    }

    private static @Nullable Path findCodeLocation() {
        CodeSource codeSource = ModRuntimeStarter.class.getProtectionDomain().getCodeSource();

        if (codeSource == null) {
            return null;
        }

        try {
            return Path.of(codeSource.getLocation().toURI()).toAbsolutePath().normalize();
        } catch (URISyntaxException | IllegalArgumentException exception) {
            return null;
        }
    }


    private final @NotNull RuntimeProgram program;
    private final @NotNull InstallLayout install;
    private final @NotNull Path modJar;
    private final @NotNull ModFiles files;
    private final @Nullable Locale language;

    /**
     * Creates a {@link ModRuntimeStarter} instance.
     *
     * @param program  the program that starts the runtime
     * @param install  the install
     * @param modJar   the mod jar
     * @param files    the mod's files
     * @param language the language of the run, or {@code null} when its command line names none
     */
    ModRuntimeStarter(@NotNull RuntimeProgram program, @NotNull InstallLayout install, @NotNull Path modJar, @NotNull ModFiles files,
                      @Nullable Locale language) {
        this.program  = program;
        this.install  = install;
        this.modJar   = modJar;
        this.files    = files;
        this.language = language;
    }

    /**
     * Creates the command of a new run of the runtime with the running mod. The arguments of the returned builder end with the mod arguments;
     * the caller adds JVM options and environment variables and may change the working folder, which is the install folder.
     *
     * @param modArguments the arguments of the mod in the new run, which only the mod interprets
     * @return the created {@link RuntimeCommand.Builder} instance
     */
    @Override
    public @NotNull RuntimeCommand.Builder createCommand(@NotNull List<@NotNull String> modArguments) {
        RuntimeArguments arguments = new RuntimeArguments.Builder().setInstall(this.install.getRoot())
                                                                   .setMod(this.modJar)
                                                                   .setSettings(this.files.getSettingsFile())
                                                                   .setStorage(this.files.getStorageDirectory())
                                                                   .setLog(this.files.getLogDirectory())
                                                                   .setLanguage(this.language)
                                                                   .addModArguments(modArguments)
                                                                   .build();

        return new RuntimeCommand.Builder(this.program).addArguments(arguments.toArguments()).setWorkingDirectory(this.install.getRoot());
    }
}
