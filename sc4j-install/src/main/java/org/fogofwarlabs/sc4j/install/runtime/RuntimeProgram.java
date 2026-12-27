package org.fogofwarlabs.sc4j.install.runtime;

import org.fogofwarlabs.sc4j.base.system.OperatingSystemUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.List;

/**
 * Starts the JVM of a runtime: the Java program and the arguments up to the runtime's main class, which a {@link RuntimeCommand} follows with
 * the runtime's options. {@link InstalledRuntimeProgram} starts the runtime of an install from its launch file; {@link ClasspathRuntimeProgram}
 * starts it from a class path, as a run from the sources does. Other ways to start the JVM extend this class.
 */
public abstract class RuntimeProgram {
    private static final @NotNull String WINDOWS_JAVA = "java.exe";
    private static final @NotNull String UNIX_JAVA = "java";
    private static final @NotNull String BINARY_FOLDER = "bin";
    private static final @NotNull String JAVA_HOME_PROPERTY = "java.home";

    /**
     * @return the Java runtime the JVM of the caller runs on
     */
    public static @NotNull Path getCurrentJavaHome() {
        return Path.of(System.getProperty(JAVA_HOME_PROPERTY));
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
     * @return the Java program of the Java runtime the JVM of the caller runs on ({@link OperatingSystemUtils#isCurrentSystemWindows()})
     */
    public static @NotNull Path getCurrentJavaProgram() {
        return getJavaProgram(getCurrentJavaHome(), OperatingSystemUtils.isCurrentSystemWindows());
    }


    private final @NotNull Path javaProgram;

    /**
     * Creates a {@link RuntimeProgram} instance.
     *
     * @param javaProgram the Java program that starts the JVM
     */
    protected RuntimeProgram(@NotNull Path javaProgram) {
        this.javaProgram = javaProgram;
    }

    /**
     * @return the Java program that starts the JVM
     */
    public @NotNull Path getJavaProgram() {
        return this.javaProgram;
    }


    /**
     * Creates the arguments that start the runtime's JVM: the Java program, the given JVM options, then the program's own arguments up to and
     * including the main class.
     *
     * @param jvmOptions the JVM options of the command, such as {@code -Dname=value}
     * @return the Java program followed by its arguments, one path per argument
     */
    public abstract @NotNull List<@NotNull String> createArguments(@NotNull List<@NotNull String> jvmOptions);

    /**
     * Finds the file the program lacks to start the runtime.
     *
     * @return the first missing file, the Java program first, or {@code null} if none is missing
     */
    public abstract @Nullable Path findMissingFile();
}
