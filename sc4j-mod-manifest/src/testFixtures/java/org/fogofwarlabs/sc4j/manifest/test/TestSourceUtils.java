package org.fogofwarlabs.sc4j.manifest.test;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import javax.tools.ToolProvider;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Compiles Java sources for tests with the compiler of the running JDK.
 */
public final class TestSourceUtils {
    private static final @NotNull String SOURCE_EXTENSION = ".java";
    private static final @NotNull String CLASS_EXTENSION = ".class";
    private static final @NotNull String SOURCE_FOLDER = "sources";
    private static final @NotNull String CLASS_FOLDER = "classes";

    /**
     * Compiles sources.
     *
     * @param directory an empty folder for the sources and classes, created if it is missing
     * @param sources   the source text by qualified class name
     * @param classPath the jars and class folders the sources need
     * @return the class files by jar entry name, such as {@code org/example/ExampleMod.class}, sorted
     * @throws IOException              if a file cannot be read or written
     * @throws IllegalArgumentException if the sources do not compile
     */
    public static @NotNull Map<@NotNull String, byte @NotNull []> compile(@NotNull Path directory, @NotNull Map<@NotNull String, @NotNull String> sources,
                                                                          @NotNull Path @NotNull ... classPath) throws IOException {
        Path classes = Files.createDirectories(directory.resolve(CLASS_FOLDER));
        List<String> arguments = new ArrayList<>(List.of("-proc:none", "-nowarn", "-d", classes.toString(), "-cp",
                                                         Stream.of(classPath).map(Path::toString).collect(Collectors.joining(File.pathSeparator))));

        for (Map.Entry<String, String> source : sources.entrySet()) {
            Path file = directory.resolve(SOURCE_FOLDER).resolve(source.getKey().replace('.', '/') + SOURCE_EXTENSION);

            Files.createDirectories(file.getParent());
            Files.writeString(file, source.getValue(), StandardCharsets.UTF_8);
            arguments.add(file.toString());
        }

        ByteArrayOutputStream errors = new ByteArrayOutputStream();

        if (ToolProvider.getSystemJavaCompiler().run(null, null, errors, arguments.toArray(String[]::new)) != 0) {
            throw Exceptions.newIllegalArgumentException("The sources do not compile:\n{0}", errors.toString(StandardCharsets.UTF_8));
        }

        return readClasses(classes);
    }

    private static @NotNull Map<@NotNull String, byte @NotNull []> readClasses(@NotNull Path directory) throws IOException {
        Map<String, byte[]> classes = new LinkedHashMap<>();
        List<Path> files;

        try (Stream<Path> found = Files.walk(directory)) {
            files = found.filter(file -> file.toString().endsWith(CLASS_EXTENSION)).sorted().toList();
        }

        for (Path file : files) {
            classes.put(directory.relativize(file).toString().replace(File.separatorChar, '/'), Files.readAllBytes(file));
        }

        return classes;
    }


    private TestSourceUtils() {
    }
}
