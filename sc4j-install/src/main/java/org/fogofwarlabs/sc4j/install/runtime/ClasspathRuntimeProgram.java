package org.fogofwarlabs.sc4j.install.runtime;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Starts the runtime from a class path, as a run from the sources does:
 * {@snippet lang = "text":
 * <java home>/bin/java <JVM options of the command> <JVM options of the program> -cp <class path> <main class>
 *}
 */
public class ClasspathRuntimeProgram extends RuntimeProgram {
    private static final @NotNull String CLASS_PATH_OPTION = "-cp";

    /**
     * Creates a {@link ClasspathRuntimeProgram} instance.
     *
     * @param javaHome   the Java runtime that runs the runtime
     * @param windows    whether the runtime runs on Windows ({@link RuntimeProgram#getJavaProgram(Path, boolean)})
     * @param jvmOptions the JVM options of every command of the program, such as the native library path
     * @param classPath  the jars and class folders of the runtime, in class path order
     * @param mainClass  the binary name of the runtime's main class
     * @return the created {@link ClasspathRuntimeProgram} instance
     */
    public static @NotNull ClasspathRuntimeProgram create(@NotNull Path javaHome, boolean windows, @NotNull List<@NotNull String> jvmOptions,
                                                          @NotNull List<@NotNull Path> classPath, @NotNull String mainClass) {
        return new ClasspathRuntimeProgram(getJavaProgram(javaHome, windows), jvmOptions, classPath, mainClass);
    }


    private final @NotNull List<@NotNull String> jvmOptions;
    private final @NotNull List<@NotNull Path> classPath;
    private final @NotNull String mainClass;

    /**
     * Creates a {@link ClasspathRuntimeProgram} instance.
     *
     * @param javaProgram the Java program that starts the JVM
     * @param jvmOptions  the JVM options of every command of the program
     * @param classPath   the jars and class folders of the runtime, in class path order
     * @param mainClass   the binary name of the runtime's main class
     */
    protected ClasspathRuntimeProgram(@NotNull Path javaProgram, @NotNull List<@NotNull String> jvmOptions, @NotNull List<@NotNull Path> classPath,
                                      @NotNull String mainClass) {
        super(javaProgram);

        this.jvmOptions = List.copyOf(jvmOptions);
        this.classPath  = List.copyOf(classPath);
        this.mainClass  = mainClass;
    }

    /**
     * @return the JVM options of every command of the program
     */
    public @NotNull List<@NotNull String> getJvmOptions() {
        return this.jvmOptions;
    }

    /**
     * @return the jars and class folders of the runtime, in class path order
     */
    public @NotNull List<@NotNull Path> getClassPath() {
        return this.classPath;
    }

    /**
     * @return the binary name of the runtime's main class
     */
    public @NotNull String getMainClass() {
        return this.mainClass;
    }


    /**
     * Creates the arguments that start the runtime's JVM: the Java program, the given JVM options, the program's JVM options, the class path
     * and the main class.
     *
     * @param jvmOptions the JVM options of the command, such as {@code -Dname=value}
     * @return the Java program followed by its arguments, one path per argument
     */
    @Override
    public @NotNull List<@NotNull String> createArguments(@NotNull List<@NotNull String> jvmOptions) {
        List<String> arguments = new ArrayList<>();
        List<String> classPathEntries = new ArrayList<>(this.classPath.size());

        for (Path entry : this.classPath) {
            classPathEntries.add(entry.toString());
        }

        arguments.add(this.getJavaProgram().toString());
        arguments.addAll(jvmOptions);
        arguments.addAll(this.jvmOptions);
        arguments.add(CLASS_PATH_OPTION);
        arguments.add(String.join(File.pathSeparator, classPathEntries));
        arguments.add(this.mainClass);

        return arguments;
    }

    /**
     * Finds the file the program lacks to start the runtime.
     *
     * @return the Java program if it is missing, else the first missing class path entry, or {@code null} if none is missing
     */
    @Override
    public @Nullable Path findMissingFile() {
        if (!Files.isRegularFile(this.getJavaProgram())) {
            return this.getJavaProgram();
        }

        for (Path entry : this.classPath) {
            if (!Files.exists(entry)) {
                return entry;
            }
        }

        return null;
    }
}
