package org.fogofwarlabs.sc4j.runtime.session;

import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.permission.PermissionStore;
import org.fogofwarlabs.sc4j.base.system.OperatingSystemUtils;
import org.fogofwarlabs.sc4j.engine.mod.RuntimeStarter;
import org.fogofwarlabs.sc4j.engine.mod.StartedRuntime;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.install.ModLayout;
import org.fogofwarlabs.sc4j.install.runtime.*;
import org.fogofwarlabs.sc4j.runtime.RuntimeMain;
import org.fogofwarlabs.sc4j.runtime.link.RuntimeArguments;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.security.CodeSource;
import java.util.ArrayList;
import java.util.List;

/**
 * Creates the commands of new runs of the runtime with the mod of a runtime session: the install's runtime program
 * ({@link InstalledRuntimeProgram}) when the running runtime is the install's, else the class path of the running JVM
 * ({@link ClasspathRuntimeProgram}), as a run from the sources is; then {@code --install}, {@code --mod}, the mod's settings file, storage and
 * log folders, the {@code --setting} values of its command line, the language of the run when its command line names one, the permissions of the run,
 * and the mod arguments after {@code --}. The new run has the working folder of this one, so a relative path in its arguments names the same file.
 */
final class ModRuntimeStarter implements RuntimeStarter {
    private static final @NotNull String CLASS_PATH_PROPERTY = "java.class.path";
    private static final @NotNull List<@NotNull String> SOURCE_RUN_JVM_OPTIONS = List.of("--enable-native-access=ALL-UNNAMED");
    private static final @NotNull List<@NotNull String> MAC_JVM_OPTIONS = List.of("-XstartOnFirstThread", "-Djava.awt.headless=true");

    /**
     * Finds the program that starts the runtime the way the running one was started: the install's program when the running runtime's classes
     * are in the install's runtime folder, else the class path and the native libraries of the running JVM.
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

        jvmOptions.addAll(NativeLibraryUtils.createOptions(System.getProperties()));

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
    private final @NotNull ModLayout modLayout;
    private final @NotNull PermissionStore permissions;
    private final @NotNull RuntimeArguments running;

    /**
     * Creates a {@link ModRuntimeStarter} instance.
     *
     * @param program     the program that starts the runtime
     * @param install     the install
     * @param modJar      the mod jar
     * @param modLayout   the mod's files
     * @param permissions the permissions of the run, passed on to the new one
     * @param running     the command line of the run, whose language, {@code --setting} values and {@code --allow all} are passed on to the new one
     */
    ModRuntimeStarter(@NotNull RuntimeProgram program, @NotNull InstallLayout install, @NotNull Path modJar, @NotNull ModLayout modLayout,
                      @NotNull PermissionStore permissions, @NotNull RuntimeArguments running) {
        this.program     = program;
        this.install     = install;
        this.modJar      = modJar;
        this.modLayout   = modLayout;
        this.permissions = permissions;
        this.running     = running;
    }

    /**
     * Starts a run that shares the console of this one.
     *
     * @param modArguments the arguments of the mod in the new run; a path in them is no permission
     * @return the started run
     * @throws IOException if the process cannot be started
     */
    @Override
    public @NotNull StartedRuntime start(@NotNull List<@NotNull String> modArguments) throws IOException {
        return new ModStartedRuntime(RuntimeProcess.startInheritingOutput(this.createCommand(modArguments)));
    }

    /**
     * Creates the command of a new run: the running mod and its files, the permissions this run has and the mod arguments. The mod chooses
     * neither JVM options nor environment variables.
     *
     * @param modArguments the arguments of the mod in the new run
     * @return the created command
     */
    @NotNull RuntimeCommand createCommand(@NotNull List<@NotNull String> modArguments) {
        RuntimeArguments.Builder arguments = new RuntimeArguments.Builder().setInstall(this.install.getRoot())
                                                                           .setMod(this.modJar)
                                                                           .setSettings(this.modLayout.getSettingsFile())
                                                                           .setStorage(this.modLayout.getStorageDirectory())
                                                                           .setLog(this.modLayout.getLogDirectory())
                                                                           .setLanguage(this.running.findLanguage())
                                                                           .setEverythingAllowed(this.running.isEverythingAllowed())
                                                                           .setStartedByMod(true)
                                                                           .addModArguments(modArguments);

        for (String setting : this.running.getTypedSettings()) {
            arguments.addTypedSetting(setting);
        }

        for (Permission permission : this.permissions.getGrants()) {
            arguments.addAllowed(permission);
        }

        return new RuntimeCommand.Builder(this.program).addArguments(arguments.build().toArguments())
                                                       .setWorkingDirectory(Path.of("").toAbsolutePath())
                                                       .build();
    }
}
