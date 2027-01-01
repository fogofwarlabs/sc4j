package org.fogofwarlabs.sc4j.install.runtime;

import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Starts the runtime of an install: the Java program of a Java runtime followed by the lines of the runtime's {@link #LAUNCH_FILE}, with
 * {@link #APPLICATION_HOME_TOKEN} replaced by the runtime distribution's folder:
 * {@snippet lang = "text":
 * <java home>/bin/java <JVM options of the command> <the lines of <install>/runtime/bin/sc4j-runtime.launch>
 *}
 * The launch file is read when the program is created.
 */
public class InstalledRuntimeProgram extends RuntimeProgram {
    /**
     * The file of the runtime distribution's {@code bin} folder that holds the Java arguments that start the runtime, one per line.
     */
    public static final @NotNull String LAUNCH_FILE = "sc4j-runtime.launch";

    /**
     * The token of {@link #LAUNCH_FILE} that stands for the runtime distribution's folder.
     */
    public static final @NotNull String APPLICATION_HOME_TOKEN = "${APP_HOME}";

    private static final @NotNull String LIBRARY_FOLDER = "lib";

    /**
     * Creates an {@link InstalledRuntimeProgram} instance for the runtime of an install and reads its launch file.
     *
     * @param install  the install
     * @param javaHome the Java runtime that runs the runtime
     * @param windows  whether the runtime runs on Windows ({@link RuntimeProgram#getJavaProgram(Path, boolean)})
     * @return the created {@link InstalledRuntimeProgram} instance
     */
    public static @NotNull InstalledRuntimeProgram create(@NotNull InstallLayout install, @NotNull Path javaHome, boolean windows) {
        return new InstalledRuntimeProgram(install, getJavaProgram(javaHome, windows), readLaunchArguments(install));
    }

    /**
     * Reads the Java arguments of the runtime's {@link #LAUNCH_FILE}: one per non-blank line, stripped, with {@link #APPLICATION_HOME_TOKEN}
     * replaced by the runtime distribution's folder.
     *
     * @param install the install
     * @return the arguments, or {@code null} if the file cannot be read
     */
    private static @Nullable List<@NotNull String> readLaunchArguments(@NotNull InstallLayout install) {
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


    private final @NotNull InstallLayout install;
    private final @Nullable List<@NotNull String> launchArguments;

    /**
     * Creates an {@link InstalledRuntimeProgram} instance.
     *
     * @param install         the install
     * @param javaProgram     the Java program that starts the JVM
     * @param launchArguments the arguments of the launch file, or {@code null} if it cannot be read
     */
    protected InstalledRuntimeProgram(@NotNull InstallLayout install, @NotNull Path javaProgram, @Nullable List<@NotNull String> launchArguments) {
        super(javaProgram);

        this.install         = install;
        this.launchArguments = launchArguments == null ? null : List.copyOf(launchArguments);
    }

    /**
     * @return the install whose runtime the program starts
     */
    public @NotNull InstallLayout getInstall() {
        return this.install;
    }

    /**
     * @return the arguments of the launch file, or {@code null} if it could not be read
     */
    public @Nullable List<@NotNull String> findLaunchArguments() {
        return this.launchArguments;
    }


    /**
     * Creates the arguments that start the runtime's JVM: the Java program, the given JVM options, then the arguments of the launch file. A
     * launch file that could not be read adds nothing.
     *
     * @param jvmOptions the JVM options of the command, such as {@code -Dname=value}
     * @return the Java program followed by its arguments, one path per argument
     */
    @Override
    public @NotNull List<@NotNull String> createArguments(@NotNull List<@NotNull String> jvmOptions) {
        List<String> arguments = new ArrayList<>();

        arguments.add(this.getJavaProgram().toString());
        arguments.addAll(jvmOptions);

        if (this.launchArguments != null) {
            arguments.addAll(this.launchArguments);
        }

        return arguments;
    }

    /**
     * Finds the file the program lacks to start the runtime.
     *
     * @return the first missing of the Java program, the launch file and the runtime library folder, or {@code null} if none is missing
     */
    @Override
    public @Nullable Path findMissingFile() {
        Path libraries = this.install.getRuntimeDirectory().resolve(LIBRARY_FOLDER);

        if (!Files.isRegularFile(this.getJavaProgram())) {
            return this.getJavaProgram();
        }

        if (this.launchArguments == null) {
            return this.install.getRuntimeScript(LAUNCH_FILE);
        }

        return Files.isDirectory(libraries, LinkOption.NOFOLLOW_LINKS) ? null : libraries;
    }
}
