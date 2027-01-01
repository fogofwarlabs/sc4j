package org.fogofwarlabs.sc4j.launcher.ui.mods;

import javafx.beans.property.SimpleBooleanProperty;
import javafx.scene.Scene;
import javafx.scene.control.CheckBox;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.install.records.InstallationRecords;
import org.fogofwarlabs.sc4j.launcher.catalog.ModCatalog;
import org.fogofwarlabs.sc4j.launcher.catalog.ModEntry;
import org.fogofwarlabs.sc4j.launcher.i18n.LauncherTexts;
import org.fogofwarlabs.sc4j.launcher.i18n.UiLanguage;
import org.fogofwarlabs.sc4j.launcher.ui.LauncherFxScenario;
import org.fogofwarlabs.sc4j.launcher.ui.ThemeUtils;
import org.fogofwarlabs.sc4j.manifest.ModFolder;
import org.fogofwarlabs.sc4j.manifest.settings.form.FormField;
import org.fogofwarlabs.sc4j.manifest.settings.form.SettingsForm;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesFile;
import org.fogofwarlabs.sc4j.manifest.test.TestJarUtils;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Tests the settings form of the Mods screen: it shows the mod's settings and the listed engine settings and saves every change.
 */
final class ModsScreenTest {
    private static final @NotNull String JAR_NAME = "example.jar";
    private static final @NotNull String MANIFEST = """
                                                    {
                                                      "format": 1,
                                                      "id": "example",
                                                      "name": {"en": "Example"},
                                                      "version": "1.0.0",
                                                      "engine": "%s",
                                                      "entry": "org.example.ExampleMod",
                                                      "settings": [
                                                        {"key": "windowed", "type": "boolean", "label": {"en": "Start in a window"}},
                                                        {"key": "player", "type": "string", "pattern": "[A-Za-z]+", "default": "Rachel", "label": {"en": "Player name"}}
                                                      ]
                                                    }
                                                    """.formatted(EngineVersion.CURRENT);
    /**
     * The same mod with the music volume among the engine settings its form shows.
     */
    private static final @NotNull String SHOWING_MANIFEST = MANIFEST.replace("\"settings\": [",
                                                                             "\"engineSettings\": [\"musicVolume\"], \"settings\": [");
    private static final @NotNull String INVALID_PLAYER = "Jim Rachel";

    private static final double SCENE_WIDTH = 1280;
    private static final double SCENE_HEIGHT = 800;

    /**
     * Ignores every action of the Mods screen.
     */
    private static final class NoActions implements ModsScreen.Actions {
        /**
         * Called when the user selects a mod.
         *
         * @param entry the mod
         */
        @Override
        public void onSelect(@NotNull ModEntry entry) {
        }

        /**
         * Called when the user opens the mods folder.
         */
        @Override
        public void onOpenModsFolder() {
        }

        /**
         * Called when the user asks to scan the mods folder again.
         */
        @Override
        public void onRefresh() {
        }

        /**
         * Called when the user installs a mod.
         */
        @Override
        public void onInstall() {
        }

        /**
         * Called when the user presses Run with a valid form.
         *
         * @param entry the mod
         * @param form  the mod's settings form, to be saved before the start
         */
        @Override
        public void onRun(@NotNull ModEntry entry, @NotNull SettingsForm form) {
        }

        /**
         * Called when the user copies text, such as the problems of a mod.
         *
         * @param text the text for the clipboard
         */
        @Override
        public void onCopy(@NotNull String text) {
        }

        /**
         * Called when the user opens the mod's website.
         *
         * @param address the website address of the manifest
         */
        @Override
        public void onOpenWebsite(@NotNull String address) {
        }

        /**
         * Called when the user opens a folder of the mod's storage that its manifest declares.
         *
         * @param entry  the mod
         * @param folder the folder, an entry of the manifest's folders
         */
        @Override
        public void onOpenFolder(@NotNull ModEntry entry, @NotNull ModFolder folder) {
        }

        /**
         * Called when the user opens what the mod is allowed for always.
         *
         * @param entry the mod
         */
        @Override
        public void onOpenPermissions(@NotNull ModEntry entry) {
        }

        /**
         * Called when the user updates the mod to its newer release.
         *
         * @param entry the mod
         */
        @Override
        public void onUpdate(@NotNull ModEntry entry) {
        }

        /**
         * Called when the user installs another release of the mod, or the installed one again.
         *
         * @param entry the mod
         */
        @Override
        public void onChangeVersion(@NotNull ModEntry entry) {
        }

        /**
         * Called when the user removes the mod.
         *
         * @param entry the mod
         */
        @Override
        public void onRemove(@NotNull ModEntry entry) {
        }
    }

    @BeforeAll
    static void startToolkit() {
        LauncherFxScenario.startToolkit();
    }

    private static @NotNull ModsScreen createScreen(@NotNull InstallLayout install, @NotNull ModCatalog catalog) {
        return new ModsScreen(install, catalog, LauncherTexts.of(UiLanguage.ENGLISH), 1, new SimpleBooleanProperty(false), new NoActions());
    }

    /**
     * Creates the form of the mod again from the settings value files and returns the value of a setting.
     */
    private static @Nullable Object readSavedValue(@NotNull InstallLayout install, @NotNull ModCatalog catalog, @NotNull ModEntry entry,
                                                   @NotNull String key) {
        SettingsForm form = createScreen(install, catalog).findForm(entry);

        Assertions.assertNotNull(form);

        FormField field = form.findField(key);

        Assertions.assertNotNull(field);

        return field.findValue();
    }

    @Test
    void changed_settings_are_saved_at_once_and_read_by_a_new_form(@TempDir @NotNull Path directory) throws Exception {
        LauncherTexts texts = LauncherTexts.of(UiLanguage.ENGLISH);
        InstallLayout install = InstallLayout.of(directory);

        Files.createDirectories(install.getModsDirectory());
        TestJarUtils.write(install.getModsDirectory().resolve(JAR_NAME),
                           Map.of(TestJarUtils.MANIFEST_ENTRY, MANIFEST.getBytes(StandardCharsets.UTF_8)));

        ModCatalog catalog = ModCatalog.scan(install, InstallationRecords.NONE, Locale.ENGLISH);
        ModEntry entry = catalog.findByJarName(JAR_NAME);

        Assertions.assertNotNull(entry);

        LauncherFxScenario.run(() -> {
            ModsScreen screen = createScreen(install, catalog);
            HBox root = screen.getRoot();
            Scene scene = new Scene(root, SCENE_WIDTH, SCENE_HEIGHT);

            screen.select(entry);
            ThemeUtils.apply(scene, UiLanguage.ENGLISH);
            root.applyCss();
            root.layout();

            CheckBox windowed = (CheckBox) root.lookup(".check-box");
            TextField player = (TextField) root.lookup(".text-field");

            Assertions.assertNotNull(windowed);
            Assertions.assertNotNull(player);

            windowed.fire();
            player.setText(INVALID_PLAYER);

            Assertions.assertEquals(Boolean.TRUE, readSavedValue(install, catalog, entry, "windowed"));
            Assertions.assertEquals(INVALID_PLAYER, readSavedValue(install, catalog, entry, "player"), "an invalid value is saved as entered");

            LauncherFxScenario.findButton(root, texts.get("detail.reset")).fire();

            Assertions.assertEquals(Boolean.FALSE, readSavedValue(install, catalog, entry, "windowed"), "a reset to the defaults is saved");
            Assertions.assertEquals("Rachel", readSavedValue(install, catalog, entry, "player"));

            return null;
        });
    }

    @Test
    void the_form_shows_the_listed_engine_settings_and_a_save_keeps_the_others(@TempDir @NotNull Path directory) throws Exception {
        InstallLayout install = InstallLayout.of(directory);
        SettingValuesFile file = new SettingValuesFile(install.getModLayout("example").getSettingsFile());
        byte[] manifest = SHOWING_MANIFEST.getBytes(StandardCharsets.UTF_8);

        Files.createDirectories(install.getModsDirectory());
        TestJarUtils.write(install.getModsDirectory().resolve(JAR_NAME), Map.of(TestJarUtils.MANIFEST_ENTRY, manifest));
        file.write(Map.of("uiScale", 150L, "musicVolume", 30L));

        ModCatalog catalog = ModCatalog.scan(install, InstallationRecords.NONE, Locale.ENGLISH);
        ModEntry entry = catalog.findByJarName(JAR_NAME);

        Assertions.assertNotNull(entry);

        LauncherFxScenario.run(() -> {
            ModsScreen screen = createScreen(install, catalog);
            HBox root = screen.getRoot();
            Scene scene = new Scene(root, SCENE_WIDTH, SCENE_HEIGHT);
            SettingsForm form = screen.findForm(entry);

            Assertions.assertNotNull(form);
            Assertions.assertEquals(List.of("windowed", "player", "musicVolume"),
                                    form.getFields().stream().map(field -> field.getDefinition().getName()).toList());

            screen.select(entry);
            ThemeUtils.apply(scene, UiLanguage.ENGLISH);
            root.applyCss();
            root.layout();

            CheckBox windowed = (CheckBox) root.lookup(".check-box");

            Assertions.assertNotNull(windowed);

            windowed.fire();

            Assertions.assertEquals(Map.of("windowed", true, "musicVolume", 30L, "uiScale", 150L), file.read(),
                                    "the engine setting the form does not show keeps its saved value");

            return null;
        });
    }
}
