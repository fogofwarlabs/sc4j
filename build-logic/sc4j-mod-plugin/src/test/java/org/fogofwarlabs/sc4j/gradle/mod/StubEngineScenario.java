package org.fogofwarlabs.sc4j.gradle.mod;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;

import javax.tools.ToolProvider;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Writes a Maven repository with stubs of the engine modules that the tasks of the mod plugin start: a mod check that prints its arguments and
 * refuses a mod jar with the entry {@value #REFUSED_ENTRY}, and a runtime that prints its arguments.
 */
final class StubEngineScenario {
    /**
     * The jar entry that the stub of the mod check refuses.
     */
    static final @NotNull String REFUSED_ENTRY = "refused.txt";
    /**
     * The start of the line in which the stub of the mod check names its arguments but the class path and the report.
     */
    static final @NotNull String CHECK_PREFIX = "Check args: ";
    /**
     * The start of the line in which the stub of the runtime names its arguments.
     */
    static final @NotNull String RUN_PREFIX = "Run args: ";

    private static final @NotNull String CHECK_CLASS = "org/fogofwarlabs/sc4j/check/ModCheckMain";
    private static final @NotNull String CHECK_SOURCE = """
                                                        package org.fogofwarlabs.sc4j.check;
                                                        
                                                        import java.nio.file.Files;
                                                        import java.nio.file.Path;
                                                        import java.util.zip.ZipFile;
                                                        
                                                        public final class ModCheckMain {
                                                            public static void main(String[] args) throws Exception {
                                                                try (ZipFile jar = new ZipFile(args[2])) {
                                                                    boolean refused = jar.getEntry("%s") != null;
                                                        
                                                                    System.out.println("%s" + String.join(" ", args).substring(args[0].length() + args[1].length() + 2));
                                                                    Files.writeString(Path.of(args[1]), refused ? "refused" : "");
                                                                    System.exit(refused ? 1 : 0);
                                                                }
                                                            }
                                                        }
                                                        """;
    private static final @NotNull String RUNTIME_CLASS = "org/fogofwarlabs/sc4j/runtime/RuntimeMain";
    private static final @NotNull String RUNTIME_SOURCE = """
                                                          package org.fogofwarlabs.sc4j.runtime;
                                                          
                                                          public final class RuntimeMain {
                                                              public static void main(String[] args) {
                                                                  System.out.println("%s" + String.join(" ", args));
                                                              }
                                                          }
                                                          """;
    private static final @NotNull String POM = """
                                               <project xmlns="http://maven.apache.org/POM/4.0.0">
                                                   <modelVersion>4.0.0</modelVersion>
                                                   <groupId>%s</groupId>
                                                   <artifactId>%s</artifactId>
                                                   <version>%s</version>
                                               </project>
                                               """;

    /**
     * Writes the repository.
     *
     * @param repository the folder of the repository
     * @param engine     the engine properties of the plugin
     * @throws IOException if a file cannot be written
     */
    static void write(@NotNull Path repository, @NotNull Properties engine) throws IOException {
        Path classes = repository.resolve("classes");

        compile(classes, CHECK_CLASS, CHECK_SOURCE.formatted(REFUSED_ENTRY, CHECK_PREFIX));
        compile(classes, RUNTIME_CLASS, RUNTIME_SOURCE.formatted(RUN_PREFIX));

        for (String module : List.of("sc4j-engine", "sc4j-engine-script", "sc4j-runtime")) {
            String group = engine.getProperty("group");
            String version = engine.getProperty("version");
            Path folder = Files.createDirectories(repository.resolve(group.replace('.', '/')).resolve(module).resolve(version));

            Files.writeString(folder.resolve(module + "-" + version + ".pom"), POM.formatted(group, module, version), StandardCharsets.UTF_8);
            writeJar(folder.resolve(module + "-" + version + ".jar"),
                     module.equals("sc4j-runtime") ? classes : Files.createDirectories(folder.resolve("empty")));
        }
    }

    private static void compile(@NotNull Path classes, @NotNull String className, @NotNull String source) throws IOException {
        Path file = classes.resolve(className + ".java");
        ByteArrayOutputStream errors = new ByteArrayOutputStream();

        Files.createDirectories(file.getParent());
        Files.writeString(file, source, StandardCharsets.UTF_8);

        int exitCode = ToolProvider.getSystemJavaCompiler().run(null, null, errors, "-d", classes.toString(), file.toString());

        Assertions.assertEquals(0, exitCode, errors.toString(StandardCharsets.UTF_8));
    }

    private static void writeJar(@NotNull Path jar, @NotNull Path classes) throws IOException {
        List<Path> files;

        try (Stream<Path> found = Files.walk(classes)) {
            files = found.filter(file -> file.toString().endsWith(".class")).sorted().toList();
        }

        try (OutputStream output = Files.newOutputStream(jar); ZipOutputStream zip = new ZipOutputStream(output)) {
            zip.putNextEntry(new ZipEntry("META-INF/"));
            zip.closeEntry();

            for (Path file : files) {
                zip.putNextEntry(new ZipEntry(classes.relativize(file).toString().replace('\\', '/')));
                zip.write(Files.readAllBytes(file));
                zip.closeEntry();
            }
        }
    }


    private StubEngineScenario() {
    }
}
