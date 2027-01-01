package org.fogofwarlabs.sc4j.engine.mod.host;

import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.base.log.LogSink;
import org.fogofwarlabs.sc4j.base.log.Logging;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.engine.mod.*;
import org.fogofwarlabs.sc4j.engine.mod.test.TestModHost;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.ModManifestReader;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesFile;
import org.fogofwarlabs.sc4j.manifest.test.TestJarUtils;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
import org.fogofwarlabs.sc4j.testmod.ExampleMod;
import org.fogofwarlabs.sc4j.testmod.ExampleTool;
import org.fogofwarlabs.sc4j.testmod.NotAMod;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

/**
 * Tests the run of a mod's tool by the mod host: without the mod, with settings that have no value, the tools it refuses, the shutdown after a tool
 * that fails, and a tool of a mod jar.
 */
final class ModHostToolTest {
    private static final @NotNull String MANIFEST = """
                                                    {"format": 1, "id": "tools", "name": {"en": "Tools"}, "version": "1.0.0", "engine": "%s",
                                                     "entry": "org.example.ToolMod",
                                                     "tools": [{"id": "count", "entry": "%s"}, {"id": "settings", "entry": "%s"}, {"id": "fail", "entry": "%s"},
                                                               {"id": "missing", "entry": "org.example.MissingTool"}, {"id": "wrong", "entry": "%s"}],
                                                     "settings": [{"key": "account", "type": "string", "required": true, "label": {"en": "Account"}},
                                                                  {"key": "volume", "type": "integer", "default": 5, "max": 9, "label": {"en": "Volume"}}]}
                                                    """.formatted(EngineVersion.CURRENT, ExampleTool.class.getName(), SettingsTool.class.getName(),
                                                                  FailingTool.class.getName(), NotAMod.class.getName());
    private static final @NotNull String UNSUPPORTED_MANIFEST = """
                                                                {"format": 1, "id": "tools", "name": {"en": "Tools"}, "version": "1.0.0", "engine": "0.1",
                                                                 "entry": "org.example.ToolMod", "tools": [{"id": "count"}]}
                                                                """;
    private static final @NotNull String JAR_MANIFEST = """
                                                        {"format": 1, "id": "tools", "name": {"en": "Tools"}, "version": "1.0.0", "engine": "%s",
                                                         "entry": "%s", "tools": [{"id": "count", "entry": "%s"}]}
                                                        """.formatted(EngineVersion.CURRENT, ExampleMod.class.getName(), ExampleTool.class.getName());

    private static final @NotNull SettingKey<String> ACCOUNT = SettingKey.of("account", String.class);
    private static final @NotNull SettingKey<Integer> VOLUME = SettingKey.of("volume", Integer.class);

    private static final long POLL_NANOS = TimeUnit.MILLISECONDS.toNanos(1);

    /**
     * What the tools recorded in the current test.
     */
    private static final @NotNull List<@NotNull String> EVENTS = new CopyOnWriteArrayList<>();

    /**
     * Fails the test when it is loaded or closed.
     */
    private static final class UnusedMod implements Mod {
        @Override
        public void load(@NotNull ModContext context, @NotNull ModRegistration registration) {
            Assertions.fail("a tool runs without the mod");
        }

        @Override
        public void close() {
            Assertions.fail("a tool runs without the mod");
        }
    }

    /**
     * Records the settings it gets and changes one.
     */
    public static final class SettingsTool implements ModTool {
        /**
         * Creates a {@link SettingsTool} instance.
         */
        public SettingsTool() {
        }

        @Override
        public int run(@NotNull ModContext context) {
            SettingValues settings = context.getSettings();

            EVENTS.add("account " + settings.hasValue(ACCOUNT));
            EVENTS.add("volume " + settings.get(VOLUME));
            settings.set(VOLUME, 7);

            return 0;
        }
    }

    /**
     * Fails after it started a durable task, which ends when the work scope of the run closes and records the class loader of the run's thread.
     */
    public static final class FailingTool implements ModTool {
        /**
         * Creates a {@link FailingTool} instance.
         */
        public FailingTool() {
        }

        @Override
        public int run(@NotNull ModContext context) throws ModException {
            Thread runner = Thread.currentThread();
            WorkScope work = context.getWork();

            EVENTS.add("run " + isToolLoader(runner));
            work.getBlocking().executeDurable("record", () -> {
                while (!work.isClosed()) {
                    LockSupport.parkNanos(POLL_NANOS);
                }

                EVENTS.add("work closed " + isToolLoader(runner));
            });

            throw ModException.create("The data is damaged.");
        }

        private static boolean isToolLoader(@NotNull Thread thread) {
            return thread.getContextClassLoader() == FailingTool.class.getClassLoader();
        }
    }

    private static @NotNull ModManifest parseManifest(@NotNull String manifest) throws ManifestException {
        return ModManifestReader.parse(manifest.getBytes(StandardCharsets.UTF_8));
    }

    private static int runTool(@NotNull String manifest, @NotNull Path directory, @NotNull String toolId,
                               @NotNull String @NotNull ... arguments) throws ManifestException,
                                                                              ModException,
                                                                              IOException,
                                                                              SettingValuesException {
        return TestModHost.runTool(parseManifest(manifest), new UnusedMod(), directory, toolId, arguments);
    }

    private static void assertRefused(@NotNull String manifest, @NotNull Path directory, @NotNull String toolId, @NotNull String reason) {
        ModException refused = Assertions.assertThrows(ModException.class, () -> runTool(manifest, directory, toolId));

        Assertions.assertTrue(refused.getMessage().contains(reason), refused.getMessage());
    }


    @BeforeEach
    void clearEvents() {
        EVENTS.clear();
    }

    @Test
    void run_tool_should_run_the_tool_without_the_mod(@TempDir @NotNull Path directory) throws ManifestException,
                                                                                               ModException,
                                                                                               IOException,
                                                                                               SettingValuesException {
        Assertions.assertEquals(2, runTool(MANIFEST, directory, "count", "a", "b"));
    }

    @Test
    void run_tool_should_run_without_a_required_setting_and_save_no_change(@TempDir @NotNull Path directory) throws ManifestException,
                                                                                                                    ModException,
                                                                                                                    IOException,
                                                                                                                    SettingValuesException {
        SettingValuesFile file = new SettingValuesFile(InstallLayout.of(directory).getModLayout("tools").getSettingsFile());
        Map<String, Object> saved = Map.of("volume", 20L);
        List<String> lines = new CopyOnWriteArrayList<>();
        LogSink sink = (level, line) -> lines.add(level + " " + line);

        file.write(saved);
        Logging.addSink(sink);

        try {
            Assertions.assertEquals(0, runTool(MANIFEST, directory, "settings"));
        } finally {
            Logging.removeSink(sink);
        }

        Assertions.assertEquals(List.of("account false", "volume 5"), EVENTS, "an unusable value gives the default");
        Assertions.assertEquals(saved, file.read());
        Assertions.assertEquals(1, lines.stream().filter(line -> line.startsWith(LogLevel.WARNING + " ") && line.contains("SETTING: ")).count(),
                                lines::toString);
        Assertions.assertThrows(SettingValuesException.class, () -> TestModHost.open(parseManifest(MANIFEST), new UnusedMod(), directory),
                                "a run of the mod needs its required settings");
    }

    @Test
    void run_tool_should_refuse_a_settings_file_it_cannot_parse(@TempDir @NotNull Path directory) throws IOException {
        Path file = InstallLayout.of(directory).getModLayout("tools").getSettingsFile();

        Files.createDirectories(file.getParent());
        Files.writeString(file, "{");

        Assertions.assertThrows(SettingValuesException.class, () -> runTool(MANIFEST, directory, "settings"));
        Assertions.assertEquals(List.of(), EVENTS);
    }

    @Test
    void run_tool_should_refuse_a_tool_it_cannot_create(@TempDir @NotNull Path directory) {
        assertRefused(MANIFEST, directory, "export", "The mod tools has no tool export.");
        assertRefused(MANIFEST, directory, "missing", "cannot be loaded");
        assertRefused(MANIFEST, directory, "wrong", "does not implement " + ModTool.class.getName());
        assertRefused(UNSUPPORTED_MANIFEST, directory, "count", "needs an unsupported engine version");
    }

    @Test
    void run_tool_should_close_the_work_before_it_restores_the_class_loader_when_the_tool_fails(@TempDir @NotNull Path directory) throws IOException {
        Thread thread = Thread.currentThread();
        ClassLoader previous = thread.getContextClassLoader();

        try (URLClassLoader caller = new URLClassLoader(new URL[0], previous)) {
            thread.setContextClassLoader(caller);
            assertRefused(MANIFEST, directory, "fail", "The data is damaged.");

            Assertions.assertEquals(List.of("run true", "work closed true"), EVENTS);
            Assertions.assertSame(caller, thread.getContextClassLoader());
        } finally {
            thread.setContextClassLoader(previous);
        }
    }

    @Test
    void run_tool_should_run_a_tool_of_a_mod_jar_only_from_that_jar(@TempDir @NotNull Path directory) throws IOException,
                                                                                                             ModException,
                                                                                                             SettingValuesException {
        Path complete = directory.resolve("complete.jar");
        Path incomplete = directory.resolve("incomplete.jar");
        ModHostOptions options = TestModHost.createOptions(directory).setArguments(List.of("a")).build();

        TestJarUtils.write(complete, TestJarUtils.createEntries(JAR_MANIFEST, ExampleMod.class, ExampleTool.class));
        TestJarUtils.write(incomplete, TestJarUtils.createEntries(JAR_MANIFEST, ExampleMod.class));

        try (JarModSource source = JarModSource.read(complete); JarModSource without = JarModSource.read(incomplete)) {
            Assertions.assertEquals(1, ModHost.runTool(source, options, "count"));
            Assertions.assertThrows(ModException.class, () -> ModHost.runTool(without, options, "count"));
        }
    }
}
