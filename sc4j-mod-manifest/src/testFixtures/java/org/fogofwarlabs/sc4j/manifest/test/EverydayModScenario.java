package org.fogofwarlabs.sc4j.manifest.test;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Holds a mod that uses the JDK as ordinary mods do: language features, threads, streams, pictures, values, service files and resource bundles.
 */
public final class EverydayModScenario {
    /**
     * The class of the mod with the method {@code public static String run()}, which uses every part and describes what came out.
     */
    public static final @NotNull String MAIN_CLASS = "demo.Everyday";
    /**
     * The result of {@code run()}.
     */
    public static final @NotNull String RESULT = """
                                                 circle2,square3,zerg,hey,text,number5,other,null,0 run 3[]true0true0072472
                                                 1 1 {a=1} 11 4950
                                                 own text hello {a=b} ff 1 2 1 true true
                                                 8 80ff0000
                                                 6e340b 32 12 localhost 15.0 1180591620717411303424 1.2 a+b 3 3,2,1 2 2026-01-02 true 9
                                                 service world""";

    private static final @NotNull String PACKAGE = "demo";
    private static final @NotNull String SOURCE_FOLDER = "everyday/";
    private static final @NotNull List<@NotNull String> CLASSES = List.of("Everyday", "Language", "Threads", "Streams", "Pictures", "Values", "Service");

    /**
     * Compiles the mod.
     *
     * @param directory an empty folder for the sources and classes
     * @return the class files and resources by jar entry name, without a manifest
     * @throws IOException if a file cannot be read or written
     */
    public static @NotNull Map<@NotNull String, byte @NotNull []> createEntries(@NotNull Path directory) throws IOException {
        Map<String, String> sources = new LinkedHashMap<>();

        for (String name : CLASSES) {
            sources.put(PACKAGE + "." + name, readSource(name));
        }

        Map<String, byte[]> entries = new LinkedHashMap<>(TestSourceUtils.compile(directory, sources));

        entries.put("demo/text.txt", "own text\n".getBytes(StandardCharsets.UTF_8));
        entries.put("demo/words.properties", "hello=world\n".getBytes(StandardCharsets.UTF_8));
        entries.put("META-INF/services/java.lang.Runnable", "demo.Service\njava.lang.Thread\n".getBytes(StandardCharsets.UTF_8));

        return entries;
    }

    private static @NotNull String readSource(@NotNull String name) throws IOException {
        String resource = SOURCE_FOLDER + name + ".java";

        try (InputStream input = EverydayModScenario.class.getResourceAsStream(resource)) {
            if (input == null) {
                throw Exceptions.newIOException("Missing resource {0}", resource);
            }

            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }


    private EverydayModScenario() {
    }
}
