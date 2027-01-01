package org.fogofwarlabs.sc4j.engine.mod.host;

import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.permission.PermissionStatus;
import org.fogofwarlabs.sc4j.engine.mod.*;
import org.fogofwarlabs.sc4j.engine.mod.test.TestModHost;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.install.records.InstallationRecords;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.ModManifestReader;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesFile;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Tests the typed settings of a run and of a tool: they override the saved values, are not saved, and resolve a relative folder against the working
 * folder.
 */
final class ModBootTest {
    private static final @NotNull String MANIFEST = """
                                                    {"format": 1, "id": "typed", "name": {"en": "Typed"}, "version": "1.0.0", "engine": "%s",
                                                     "entry": "org.example.TypedMod", "tools": [{"id": "volume", "entry": "%s"}],
                                                     "settings": [{"key": "account", "type": "string", "required": true, "label": {"en": "Account"}},
                                                                  {"key": "volume", "type": "integer", "default": 5, "max": 9, "label": {"en": "Volume"}},
                                                                  {"key": "music", "type": "boolean", "default": true, "label": {"en": "Music"}},
                                                                  {"key": "data", "type": "directory", "label": {"en": "Data"}, "shared": "typed-data",
                                                                   "detect": {"uninstallEntries": ["Example Data"]}}]}
                                                    """.formatted(EngineVersion.CURRENT, VolumeTool.class.getName());

    private static final @NotNull SettingKey<String> ACCOUNT = SettingKey.of("account", String.class);
    private static final @NotNull SettingKey<Integer> VOLUME = SettingKey.of("volume", Integer.class);
    private static final @NotNull SettingKey<Boolean> MUSIC = SettingKey.of("music", Boolean.class);
    private static final @NotNull SettingKey<String> DATA = SettingKey.of("data", String.class);

    /**
     * Fails the test if the installation records are read.
     */
    private static final @NotNull InstallationRecords UNUSED_RECORDS = new InstallationRecords() {
        @Override
        public @NotNull List<@NotNull Path> findUninstallLocations(@NotNull String entryName) {
            return Assertions.fail("a typed folder is not detected");
        }

        @Override
        public @NotNull List<@NotNull Path> getProgramDirectories() {
            return Assertions.fail("a typed folder is not detected");
        }
    };

    /**
     * Registers nothing.
     */
    private static final class TypedMod implements Mod {
        @Override
        public void load(@NotNull ModContext context, @NotNull ModRegistration registration) {
        }

        @Override
        public void close() {
        }
    }

    /**
     * Returns the volume setting as its exit status.
     */
    public static final class VolumeTool implements ModTool {
        /**
         * Creates a {@link VolumeTool} instance.
         */
        public VolumeTool() {
        }

        @Override
        public int run(@NotNull ModContext context) {
            return context.getSettings().get(VOLUME);
        }
    }

    private static @NotNull ModManifest parseManifest() throws ManifestException {
        return ModManifestReader.parse(MANIFEST.getBytes(StandardCharsets.UTF_8));
    }


    @TempDir
    private @NotNull Path directory;

    private @NotNull SettingValuesFile modFile;
    private @NotNull SettingValuesFile sharedFile;

    @BeforeEach
    void createFiles() {
        InstallLayout install = InstallLayout.of(this.directory);

        this.modFile    = new SettingValuesFile(install.getModLayout("typed").getSettingsFile());
        this.sharedFile = new SettingValuesFile(install.getSharedSettingsFile());
    }

    private @NotNull ModHostOptions createOptions(@NotNull String @NotNull ... typedSettings) {
        return TestModHost.createOptions(this.directory).setTypedSettings(List.of(typedSettings)).build();
    }

    private @NotNull ModHost open(@NotNull ModHostOptions options) throws ManifestException, ModException, IOException, SettingValuesException {
        return ModHost.open(InstanceModSource.of(parseManifest(), new TypedMod()), options);
    }

    private int runTool(@NotNull String @NotNull ... typedSettings) throws ManifestException, ModException, IOException, SettingValuesException {
        return ModHost.runTool(InstanceModSource.of(parseManifest(), new TypedMod()), this.createOptions(typedSettings), "volume");
    }

    private void assertRefused(@NotNull String message, @NotNull String @NotNull ... typedSettings) {
        SettingValuesException run = Assertions.assertThrows(SettingValuesException.class, () -> this.open(this.createOptions(typedSettings)));
        SettingValuesException tool = Assertions.assertThrows(SettingValuesException.class, () -> this.runTool(typedSettings));

        Assertions.assertTrue(run.getMessage().contains(message), run::getMessage);
        Assertions.assertTrue(tool.getMessage().contains(message), tool::getMessage);
    }


    @Test
    void a_typed_setting_overrides_the_saved_value_in_a_run_and_a_tool() throws Exception {
        this.modFile.write(Map.of("account", "saved", "volume", 2L));

        try (ModHost host = this.open(this.createOptions("volume=7", "music=false"))) {
            SettingValues settings = host.getRun().getContext().getSettings();

            Assertions.assertEquals("saved", settings.get(ACCOUNT));
            Assertions.assertEquals(7, settings.get(VOLUME));
            Assertions.assertEquals(false, settings.get(MUSIC));
        }

        Assertions.assertEquals(7, this.runTool("volume=7"));
        Assertions.assertEquals(2, this.runTool());
    }

    @Test
    void a_typed_setting_supplies_the_value_of_a_required_setting() throws Exception {
        try (ModHost host = this.open(this.createOptions("account=a=b"))) {
            Assertions.assertEquals("a=b", host.getRun().getContext().getSettings().get(ACCOUNT));
        }

        Assertions.assertThrows(SettingValuesException.class, () -> this.open(this.createOptions("volume=7")));
    }

    @Test
    void a_typed_setting_is_not_saved_with_a_changed_setting() throws Exception {
        this.modFile.write(Map.of("account", "saved", "volume", 2L));
        this.sharedFile.write(Map.of("typed-data", "/shared"));

        try (ModHost host = this.open(this.createOptions("account=typed", "data=typed"))) {
            host.getRun().getContext().getSettings().set(VOLUME, 3);
            host.getRun().saveSettings();
        }

        Assertions.assertEquals("saved", this.modFile.read().get("account"));
        Assertions.assertEquals(3L, this.modFile.read().get("volume"));
        Assertions.assertEquals(Map.of("typed-data", "/shared"), this.sharedFile.read());
    }

    @Test
    void a_relative_typed_folder_resolves_against_the_working_folder_and_is_readable() throws Exception {
        Path workingFolder = Path.of("").toAbsolutePath();
        ModHostOptions options = TestModHost.createOptions(this.directory)
                                            .setInstallationRecords(UNUSED_RECORDS)
                                            .setTypedSettings(List.of("account=typed", "data=src/test"))
                                            .build();

        try (ModHost host = this.open(options)) {
            ModContext context = host.getRun().getContext();
            String data = context.getSettings().get(DATA);

            Assertions.assertEquals(workingFolder.resolve("src/test"), Path.of(data));
            Assertions.assertEquals(PermissionStatus.GRANTED, context.getPermissionStore().getStatus(Permission.ofReadFolder(data)));
        }

        Assertions.assertFalse(Files.exists(this.sharedFile.getPath()));
    }

    @Test
    void open_and_run_tool_should_refuse_a_typed_setting_that_is_unknown_or_invalid() {
        this.assertRefused("sound is not one of the settings", "account=a", "sound=1");
        this.assertRefused("volume", "account=a", "volume=10");
        this.assertRefused("volume", "account=a", "volume=loud");
        this.assertRefused("volume", "account=a", "volume=1", "volume=2");
        this.assertRefused("music", "account=a", "music=yes");
        this.assertRefused("data", "account=a", "data=");
        this.assertRefused("Expected <key>=<value>", "account");
    }
}
