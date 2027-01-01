package org.fogofwarlabs.sc4j.engine.mod.host;

import org.fogofwarlabs.sc4j.base.log.LogSink;
import org.fogofwarlabs.sc4j.base.log.Logging;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.manifest.test.TestJarUtils;
import org.fogofwarlabs.sc4j.manifest.test.TestSourceUtils;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Tests loading a mod from its jar: the check of its classes and of the mods it requires before any of them runs, finding the required mods
 * and the identity of the content.
 */
final class JarModSourceTest {
    private static final @NotNull String MANIFEST = """
                                                    {"format": 1, "id": "%s", "name": {"en": "Example"}, "version": "1.0.0", "engine": "%s", "entry": "example.%s",
                                                     "requires": [%s]}
                                                    """;
    /**
     * An entry class that renames the thread as soon as it is initialized.
     */
    private static final @NotNull String ENTRY_SOURCE = """
                                                        package example;
                                                        
                                                        import org.fogofwarlabs.sc4j.engine.mod.*;
                                                        
                                                        public final class %s implements Mod {
                                                            static {
                                                                Thread.currentThread().setName("initialized");
                                                            }
                                                        
                                                            @Override
                                                            public void load(ModContext context, ModRegistration registration) {
                                                            }
                                                        
                                                            @Override
                                                            public void close() {
                                                            }
                                                        
                                                            public static void act() throws Exception {
                                                                %s;
                                                            }
                                                        }
                                                        """;
    private static final @NotNull String HARMLESS = "Math.max(1, 2)";
    private static final @NotNull String REFUSED = "Runtime.getRuntime().exec(new String[]{\"calc\"})";

    /**
     * Writes a mod with one class.
     *
     * @param directory the folder of the compiler's files
     * @param jar       the mod jar
     * @param modId     the mod id
     * @param type      the simple name of the entry class
     * @param statement what the class would do
     * @param requires  the requirements of the manifest
     */
    private static void writeMod(@NotNull Path directory, @NotNull Path jar, @NotNull String modId, @NotNull String type, @NotNull String statement,
                                 @NotNull String requires) throws IOException {
        Path[] classPath = Pattern.compile(File.pathSeparator, Pattern.LITERAL).splitAsStream(System.getProperty("java.class.path")).map(Path::of)
                                  .toArray(Path[]::new);
        Map<String, byte[]> entries = TestSourceUtils.compile(directory.resolve("compiled").resolve(modId),
                                                              Map.of("example." + type, ENTRY_SOURCE.formatted(type, statement)), classPath);

        entries.put(TestJarUtils.MANIFEST_ENTRY, MANIFEST.formatted(modId, EngineVersion.CURRENT, type, requires).getBytes(StandardCharsets.UTF_8));
        Files.createDirectories(jar.getParent());
        TestJarUtils.write(jar, entries);
    }

    private static @NotNull ModException assertRefused(@NotNull Path directory, @NotNull Path jar) throws IOException, ModException {
        try (JarModSource source = JarModSource.read(jar)) {
            ModHostOptions options = new ModHostOptions.Builder(InstallLayout.of(directory)).build();

            return Assertions.assertThrows(ModException.class, () -> source.load(options).close());
        }
    }

    private static @NotNull String getThreadNameAfter(@NotNull Runnable action) throws InterruptedException {
        Thread thread = new Thread(action, "untouched");

        thread.start();
        thread.join();

        return thread.getName();
    }


    @Test
    void create_mod_should_create_a_mod_whose_classes_use_only_what_is_open(@TempDir @NotNull Path directory) throws IOException, ModException,
                                                                                                                     InterruptedException {
        Path jar = directory.resolve("example.jar");

        writeMod(directory, jar, "example", "Example", HARMLESS, "");

        try (JarModSource source = JarModSource.read(jar)) {
            String threadName = getThreadNameAfter(() -> {
                try (LoadedMod loaded = source.load(new ModHostOptions.Builder(InstallLayout.of(directory)).build())) {
                    Assertions.assertEquals("untouched", Thread.currentThread().getName(), "no class of the mod is initialized yet");
                    Assertions.assertEquals(List.of(), loaded.getRequirementData());
                    Assertions.assertEquals("example.Example", source.createMod(loaded.getClassLoader()).getClass().getName());
                } catch (ModException exception) {
                    throw new AssertionError(exception);
                }
            });

            Assertions.assertEquals("initialized", threadName);
        }
    }

    @Test
    void load_should_refuse_a_mod_before_any_of_its_classes_runs(@TempDir @NotNull Path directory) throws IOException, ModException,
                                                                                                          InterruptedException {
        Path jar = directory.resolve("bad.jar");
        List<String> lines = new CopyOnWriteArrayList<>();
        LogSink sink = (level, line) -> lines.add(line);

        writeMod(directory, jar, "bad", "Bad", REFUSED, "");
        Logging.addSink(sink);

        try {
            String threadName = getThreadNameAfter(() -> {
                try {
                    ModException refused = assertRefused(directory, jar);

                    Assertions.assertTrue(refused.getMessage().endsWith(": bad"), refused.getMessage());
                } catch (IOException | ModException exception) {
                    throw new AssertionError(exception);
                }
            });

            Assertions.assertEquals("untouched", threadName);
        } finally {
            Logging.removeSink(sink);
        }

        Assertions.assertTrue(lines.stream().anyMatch(line -> line.contains("CODE bad") && line.contains("java.lang.Runtime")), lines::toString);
    }

    @Test
    void load_should_check_the_required_mods_too(@TempDir @NotNull Path directory) throws IOException, ModException {
        Path mods = InstallLayout.of(directory).getModsDirectory();
        Path jar = directory.resolve("example.jar");

        writeMod(directory, mods.resolve("bad.jar"), "bad", "Bad", REFUSED, "");
        writeMod(directory, mods.resolve("middle.jar"), "middle", "Middle", HARMLESS, "{\"id\": \"bad\", \"version\": \"1.0.0\"}");
        writeMod(directory, jar, "example", "Example", HARMLESS, "{\"id\": \"middle\", \"version\": \"1.0.0\"}");

        ModException refused = assertRefused(directory, jar);

        Assertions.assertTrue(refused.getMessage().endsWith(": bad"), refused.getMessage());
    }

    @Test
    void load_should_refuse_requirements_that_cannot_be_met(@TempDir @NotNull Path directory) throws IOException, ModException {
        Path mods = InstallLayout.of(directory).getModsDirectory();
        Path jar = directory.resolve("example.jar");
        Path cyclicJar = directory.resolve("cyclic.jar");

        writeMod(directory, jar, "example", "Example", HARMLESS, "{\"id\": \"base\", \"version\": \"2.0.0\"}");
        writeMod(directory, cyclicJar, "cyclic", "Cyclic", HARMLESS, "{\"id\": \"other\", \"version\": \"1.0.0\"}");
        writeMod(directory, mods.resolve("other.jar"), "other", "Other", HARMLESS, "{\"id\": \"cyclic\", \"version\": \"1.0.0\"}");
        Files.copy(cyclicJar, mods.resolve("cyclic.jar"));

        Assertions.assertTrue(assertRefused(directory, jar).getMessage().contains("is not installed"));
        Assertions.assertTrue(assertRefused(directory, cyclicJar).getMessage().contains("require each other"));

        writeMod(directory, mods.resolve("base.jar"), "base", "Base", HARMLESS, "");

        Assertions.assertTrue(assertRefused(directory, jar).getMessage().contains("the installed version is 1.0.0"));

        Files.copy(mods.resolve("base.jar"), mods.resolve("copy.jar"));

        Assertions.assertTrue(assertRefused(directory, jar).getMessage().contains("several jars"));
    }

    @Test
    void the_content_digest_should_belong_to_the_opened_jar(@TempDir @NotNull Path directory) throws IOException, ModException {
        Path first = directory.resolve("first.jar");
        Path second = directory.resolve("second.jar");
        Path other = directory.resolve("other.jar");

        writeMod(directory, first, "example", "Example", HARMLESS, "");
        writeMod(directory, other, "example", "Example", "Math.min(1, 2)", "");
        Files.copy(first, second);

        try (JarModSource source = JarModSource.read(first); JarModSource same = JarModSource.read(second);
             JarModSource different = JarModSource.read(other)) {
            Assertions.assertArrayEquals(source.computeContentDigest(), same.computeContentDigest());
            Assertions.assertFalse(Arrays.equals(source.computeContentDigest(), different.computeContentDigest()));
        }
    }

    @Test
    void read_should_refuse_what_is_no_mod_jar_and_leave_no_file_open(@TempDir @NotNull Path directory) throws IOException {
        Path jar = directory.resolve("broken.jar");

        Assertions.assertThrows(ModException.class, () -> JarModSource.read(jar));

        Files.writeString(jar, "no jar");

        Assertions.assertThrows(ModException.class, () -> JarModSource.read(jar));

        TestJarUtils.write(jar, Map.of(TestJarUtils.MANIFEST_ENTRY, "{}".getBytes(StandardCharsets.UTF_8)));

        Assertions.assertThrows(ModException.class, () -> JarModSource.read(jar));

        Files.delete(jar);

        try (Stream<Path> files = Files.list(directory)) {
            Assertions.assertEquals(0, files.count());
        }
    }
}
