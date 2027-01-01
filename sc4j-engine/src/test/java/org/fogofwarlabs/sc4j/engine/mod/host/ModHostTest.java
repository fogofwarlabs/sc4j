package org.fogofwarlabs.sc4j.engine.mod.host;

import org.fogofwarlabs.sc4j.base.version.Sc4jVersion;
import org.fogofwarlabs.sc4j.engine.mod.*;
import org.fogofwarlabs.sc4j.engine.mod.test.TestModHost;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.ModManifestReader;
import org.fogofwarlabs.sc4j.manifest.settings.*;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesFile;
import org.fogofwarlabs.sc4j.manifest.test.TestJarUtils;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
import org.fogofwarlabs.sc4j.manifest.version.ReleaseState;
import org.fogofwarlabs.sc4j.manifest.version.ReleaseStatus;
import org.fogofwarlabs.sc4j.testmod.BaseLibrary;
import org.fogofwarlabs.sc4j.testmod.ExampleMod;
import org.fogofwarlabs.sc4j.testmod.LayeredMod;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Tests the boot of a mod in the process: the context and run a mod instance gets, its run settings and launch options resolved for the run's
 * player locale, its launch through the host, the launch options of its client, its shutdown, and a mod jar that builds on a required
 * mod jar through layered class loaders.
 */
final class ModHostTest {
    private static final @NotNull String MANIFEST = """
                                                    {"format": 1, "id": "recording", "name": {"en": "Recording"}, "version": "1.0.0", "engine": "%s",
                                                     "entry": "org.example.RecordingMod"}
                                                    """.formatted(EngineVersion.CURRENT);
    private static final @NotNull String LOCALE_MANIFEST = """
                                                           {"format": 1, "id": "texts", "name": {"en": "Texts"}, "version": "1.0.0", "engine": "%s",
                                                            "entry": "org.example.RecordingMod",
                                                            "settings": [{"key": "locale", "type": "choice", "label": {"en": "Text language"},
                                                                          "options": ["enUS", "koKR"], "default": "enUS", "localeDefault": true}]}
                                                           """.formatted(EngineVersion.CURRENT);
    private static final @NotNull String BASE_MANIFEST = """
                                                         {"format": 1, "id": "base", "name": {"en": "Base"}, "version": "%s", "engine": "%s",
                                                          "entry": "%s"}
                                                         """;
    private static final @NotNull String LAYERED_MANIFEST = """
                                                            {"format": 1, "id": "layered", "name": {"en": "Layered"}, "version": "1.0.0", "engine": "%s",
                                                             "entry": "%s", "requires": [{"id": "base", "version": "1.2.0"}]}
                                                            """;

    private static final @NotNull LocalizedText LABEL = LocalizedText.of(Map.of("en", "Option"));
    private static final @NotNull IntegerSetting FRAMES = new IntegerSetting("frames", LABEL, null, false, null, null, 1, null);
    private static final @NotNull BooleanSetting HIDDEN = new BooleanSetting("hidden", LABEL, null, false, false, null);
    private static final @NotNull StringSetting SCREENSHOT = new StringSetting("screenshot", LABEL, null, false, null, null, null);
    private static final @NotNull ChoiceSetting TEXT_LOCALE = new ChoiceSetting("textLocale", LABEL, null, false, "enUS", null,
                                                                                List.of("enUS", "koKR"), true);

    /**
     * Records what the host hands it and does.
     */
    private static final class RecordingMod implements Mod {
        private final @NotNull List<@NotNull String> events;

        private RecordingMod(@NotNull List<@NotNull String> events) {
            this.events = events;
        }

        @Override
        public void load(@NotNull ModContext context, @NotNull ModRegistration registration) {
            this.events.add("load " + context.getLocale() + " " + context.getArguments().getTexts() + " " +
                            context.getFiles().getStorageFolder().exists());

            registration.registerTask(new ModTask() {
                @Override
                public @NotNull String getName() {
                    return "record";
                }

                @Override
                public void run(@NotNull ModRun run, @NotNull LaunchRequest request) {
                    RecordingMod.this.events.add("task " + run.getIdentity().getModId() + " " + request.findJoin());
                }
            });
        }

        @Override
        public void close() {
            this.events.add("close");
        }
    }

    private static @NotNull ModManifest parseManifest(@NotNull String manifest) throws ManifestException {
        return ModManifestReader.parse(manifest.getBytes(StandardCharsets.UTF_8));
    }

    private static @NotNull SettingValues readLaunchOptions(@NotNull Mod mod, @NotNull Path directory,
                                                            @NotNull String @NotNull ... arguments) throws ManifestException,
                                                                                                           ModException,
                                                                                                           IOException,
                                                                                                           SettingValuesException {
        try (ModHost host = TestModHost.open(parseManifest(MANIFEST), mod, directory, arguments)) {
            return host.readLaunchOptions();
        }
    }

    private static void openInstalled(@NotNull Path jar, @NotNull Path directory) throws IOException, ModException, SettingValuesException {
        try (JarModSource source = JarModSource.read(jar)) {
            ModHost.open(source, TestModHost.createOptions(directory).build()).close();
        }
    }


    @Test
    void open_should_load_the_mod_and_close_it_after_its_launch(@TempDir @NotNull Path directory) throws ManifestException,
                                                                                                         ModException,
                                                                                                         IOException,
                                                                                                         SettingValuesException {
        List<String> events = new ArrayList<>();
        LaunchRequest request = new LaunchRequest.Builder().setTask("record").setJoin(JoinTarget.parse("localhost:6112")).build();

        try (ModHost host = TestModHost.open(parseManifest(MANIFEST), new RecordingMod(events), directory, "--fast")) {
            ModRun run = host.getRun();

            Assertions.assertEquals(List.of("load " + TestModHost.LOCALE + " [--fast] true"), events);
            Assertions.assertEquals("recording", run.getIdentity().getModId());
            Assertions.assertNull(run.getServices().findBeaconLink());
            Assertions.assertNull(run.getServices().findReleaseStatus(), "a test run reads no release");
            Assertions.assertEquals(InstallLayout.of(directory).getModLayout("recording").getStorageDirectory(),
                                    Path.of(run.getContext().getFiles().getStorageFolder().getLocation()));

            host.launch(request);

            Assertions.assertEquals("task recording localhost:6112", events.getLast());
            Assertions.assertEquals(List.of("record"), host.getTaskNames(), "a mod without games has no default task");
            Assertions.assertThrows(ModException.class, () -> host.launch(LaunchRequest.CLIENT), "the mod has no client");
            Assertions.assertThrows(ModException.class, () -> host.launch(new LaunchRequest.Builder().setTask("simulate").build()));
        }

        Assertions.assertEquals("close", events.getLast());
    }

    @Test
    void open_should_offer_the_mod_the_release_status_of_its_options(@TempDir @NotNull Path directory) throws ManifestException,
                                                                                                              ModException,
                                                                                                              IOException,
                                                                                                              SettingValuesException {
        ReleaseStatus status = ReleaseStatus.of(Sc4jVersion.CURRENT, ReleaseState.UNKNOWN, null);
        ModHostOptions options = TestModHost.createOptions(directory).setReleaseStatus(status).build();

        try (ModHost host = ModHost.open(InstanceModSource.of(parseManifest(MANIFEST), new RecordingMod(new ArrayList<>())), options)) {
            Assertions.assertSame(status, host.getRun().getServices().findReleaseStatus());
        }
    }

    @Test
    void open_should_resolve_locale_default_settings_and_launch_options_for_the_runs_player_locale(@TempDir @NotNull Path directory) throws ManifestException,
                                                                                                                                            ModException,
                                                                                                                                            IOException,
                                                                                                                                            SettingValuesException {
        SettingKey<String> locale = SettingKey.of("locale", String.class);
        ModHostOptions korean = TestModHost.createOptions(directory).setLocale(Locale.KOREA).build();
        ModHostOptions english = TestModHost.createOptions(directory).build();
        Mod declaring = new Mod() {
            @Override
            public void load(@NotNull ModContext context, @NotNull ModRegistration registration) {
                registration.registerLaunchOptions(SettingsSchema.of(List.of(TEXT_LOCALE)));
            }

            @Override
            public void close() {
            }
        };

        try (ModHost host = ModHost.open(InstanceModSource.of(parseManifest(LOCALE_MANIFEST), declaring), korean)) {
            ModRun run = host.getRun();

            Assertions.assertEquals("koKR", run.getContext().getSettings().get(locale), "the option of the run's player locale");
            Assertions.assertEquals("koKR", host.readLaunchOptions().get(TEXT_LOCALE.getKey()), "a launch option follows the locale too");

            run.getContext().getSettings().set(locale, "enUS");
            run.getContext().getSettings().set(locale, "koKR");
            run.saveChangedSettings();
        }

        try (ModHost host = ModHost.open(InstanceModSource.of(parseManifest(LOCALE_MANIFEST), declaring), english)) {
            Assertions.assertEquals("enUS", host.getRun().getContext().getSettings().get(locale), "the default was not saved as a choice");
            Assertions.assertEquals("enUS", host.readLaunchOptions().get(TEXT_LOCALE.getKey()));
        }
    }

    @Test
    void open_should_give_only_the_options_that_fail_their_checks_their_defaults(@TempDir @NotNull Path directory) throws ManifestException,
                                                                                                                          ModException,
                                                                                                                          IOException,
                                                                                                                          SettingValuesException {
        IntegerSetting speed = new IntegerSetting("speed", LABEL, null, false, 3, null, 1, 6);
        Mod mod = new Mod() {
            @Override
            public void load(@NotNull ModContext context, @NotNull ModRegistration registration) {
                registration.registerOptions(SettingsSchema.of(List.of(speed, HIDDEN)));
            }

            @Override
            public void close() {
            }
        };
        SettingValuesFile optionsFile = new SettingValuesFile(InstallLayout.of(directory).getModLayout("recording").getOptionsFile());

        optionsFile.write(Map.of("speed", 9L, "hidden", true));

        try (ModHost host = TestModHost.open(parseManifest(MANIFEST), mod, directory)) {
            SettingValues options = host.getRun().getOptions();

            Assertions.assertEquals(3, options.get(speed.getKey()), "the value above the maximum gives the default");
            Assertions.assertTrue(options.get(HIDDEN.getKey()), "the valid value is kept");
        }
    }

    @Test
    void read_launch_options_should_type_the_client_arguments_of_a_mod_that_declares_launch_options(@TempDir @NotNull Path directory) throws ManifestException,
                                                                                                                                             ModException,
                                                                                                                                             IOException,
                                                                                                                                             SettingValuesException {
        Mod declaring = new Mod() {
            @Override
            public void load(@NotNull ModContext context, @NotNull ModRegistration registration) {
                Assertions.assertThrows(IllegalArgumentException.class,
                                        () -> registration.registerLaunchOptions(SettingsSchema.of(List.of(FRAMES)), Map.of("-x", "speed")));

                registration.registerLaunchOptions(SettingsSchema.of(List.of(FRAMES, HIDDEN, SCREENSHOT)), Map.of("-f", "frames", "-h", "hidden"));
            }

            @Override
            public void close() {
            }
        };

        try (ModHost host = TestModHost.open(parseManifest(MANIFEST), declaring, directory)) {
            SettingValues options = readLaunchOptions(declaring, directory, "--frames", "120", "--hidden", "--screenshot", "shot.png");
            LaunchRequest request = new LaunchRequest.Builder().setOptions(options).build();

            Assertions.assertEquals(120, request.getOptions().get(FRAMES.getKey()));
            Assertions.assertTrue(request.getOptions().get(HIDDEN.getKey()));
            Assertions.assertEquals("shot.png", request.getOptions().get(SCREENSHOT.getKey()));
            Assertions.assertFalse(host.readLaunchOptions().get(HIDDEN.getKey()), "an option not given keeps its default");
            Assertions.assertEquals(60, readLaunchOptions(declaring, directory, "-f", "60", "-h").get(FRAMES.getKey()),
                                    "an alias stands for its option");
            Assertions.assertThrows(ModException.class, () -> readLaunchOptions(declaring, directory, "--frames", "0"), "a value fails its check");
            Assertions.assertThrows(ModException.class, () -> readLaunchOptions(declaring, directory, "--speed", "2"), "no such option");
            Assertions.assertThrows(ModException.class, () -> readLaunchOptions(declaring, directory, "--frames"), "an option without its value");
            Assertions.assertTrue(LaunchRequest.CLIENT.getOptions().getSchema().getDefinitions().isEmpty());
        }

        try (ModHost host = TestModHost.open(parseManifest(MANIFEST), new RecordingMod(new ArrayList<>()), directory, "--fast")) {
            Assertions.assertTrue(host.readLaunchOptions().getSchema().getDefinitions().isEmpty(),
                                  "a mod without launch options reads its arguments itself");
        }
    }

    @Test
    void open_should_refuse_a_mod_that_refuses_the_run_and_release_it(@TempDir @NotNull Path directory) throws ManifestException {
        List<String> events = new ArrayList<>();
        Mod refusing = new Mod() {
            @Override
            public void load(@NotNull ModContext context, @NotNull ModRegistration registration) throws ModException {
                events.add("load");

                throw ModException.create("The data is not supported.");
            }

            @Override
            public void close() {
                events.add("close");
            }
        };
        ModManifest manifest = parseManifest(MANIFEST);
        ModException refused = Assertions.assertThrows(ModException.class, () -> TestModHost.open(manifest, refusing, directory).close());

        Assertions.assertEquals("The mod refused the run: The data is not supported.", refused.getMessage());
        Assertions.assertEquals(List.of("load"), events, "a mod that refuses the run releases what it opened itself");
    }

    @Test
    void open_should_give_a_jar_mod_the_classes_of_the_mod_jar_it_requires(@TempDir @NotNull Path directory) throws IOException,
                                                                                                                    ModException,
                                                                                                                    SettingValuesException {
        InstallLayout install = InstallLayout.of(directory);
        Path layeredJar = install.getModsDirectory().resolve("layered.jar");

        Files.createDirectories(install.getModsDirectory());
        TestJarUtils.write(install.getModsDirectory().resolve("base.jar"),
                           TestJarUtils.createEntries(BASE_MANIFEST.formatted("1.2.3", EngineVersion.CURRENT, ExampleMod.class.getName()),
                                                      ExampleMod.class, BaseLibrary.class));
        TestJarUtils.write(layeredJar,
                           TestJarUtils.createEntries(LAYERED_MANIFEST.formatted(EngineVersion.CURRENT, LayeredMod.class.getName()),
                                                      LayeredMod.class));

        try (JarModSource source = JarModSource.read(layeredJar);
             ModHost host = ModHost.open(source, TestModHost.createOptions(directory).build())) {
            Path layers = Path.of(host.getRun().getContext().getFiles().getFile(LayeredMod.LAYERS_FILE).getLocation());

            Assertions.assertEquals(List.of("mod:layered", "mod:base"), Files.readAllLines(layers, StandardCharsets.UTF_8));
        }

        TestJarUtils.write(install.getModsDirectory().resolve("base.jar"),
                           TestJarUtils.createEntries(BASE_MANIFEST.formatted("1.1.0", EngineVersion.CURRENT, ExampleMod.class.getName()),
                                                      ExampleMod.class, BaseLibrary.class));

        ModException outdated = Assertions.assertThrows(ModException.class, () -> openInstalled(layeredJar, directory));

        Assertions.assertTrue(outdated.getMessage().contains("the installed version is 1.1.0"), outdated.getMessage());

        Files.delete(install.getModsDirectory().resolve("base.jar"));

        ModException missing = Assertions.assertThrows(ModException.class, () -> openInstalled(layeredJar, directory));

        Assertions.assertTrue(missing.getMessage().contains("which is not installed"), missing.getMessage());
    }
}
