package org.fogofwarlabs.sc4j.manifest.settings.form;

import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.ModManifestReader;
import org.fogofwarlabs.sc4j.manifest.settings.*;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValueStore;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesFile;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.fogofwarlabs.sc4j.manifest.validation.ProblemCode;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationProblem;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Tests the settings form generated from a settings schema: its fields, their validation and problems, saving without the fields at their
 * defaults and with the saved values of the settings it does not hold, the field of a shared setting that the forms of two mods share, and a
 * form over typed values with every setting type that sets the changed values back.
 */
final class SettingsFormTest {
    private static final @NotNull String MANIFEST = """
                                                    {
                                                      "format": 1,
                                                      "id": "example",
                                                      "name": {"en": "Example"},
                                                      "version": "1.0.0",
                                                      "engine": "0.1",
                                                      "entry": "org.example.ExampleMod",
                                                      "settings": [
                                                        {"key": "folder", "type": "directory", "required": true, "label": {"en": "Game folder", "ko": "게임 폴더"},
                                                         "check": {"contains": ["marker.txt"]},
                                                         "message": {"en": "Choose the folder that holds marker.txt.", "ko": "marker.txt가 있는 폴더를 선택하세요."}},
                                                        {"key": "replay", "type": "file", "extensions": ["sc4r"], "label": {"en": "Replay"}},
                                                        {"key": "locale", "type": "choice", "options": ["en-US", "ko-KR"], "default": "ko-KR", "label": {"en": "Text language"}},
                                                        {"key": "windowed", "type": "boolean", "label": {"en": "Start in a window"}},
                                                        {"key": "frames", "type": "integer", "min": 30, "max": 240, "default": 60, "label": {"en": "Frame rate", "ko": "프레임"}},
                                                        {"key": "player", "type": "string", "required": true, "pattern": "[A-Za-z]+", "label": {"en": "Player name"}}
                                                      ]
                                                    }
                                                    """;
    /**
     * A mod whose game folder, under a key of its own, is shared under the name {@code example-game}.
     */
    private static final @NotNull String GAME_MANIFEST = """
                                                         {"format": 1, "id": "%s", "name": {"en": "Game mod"}, "version": "1.0.0", "engine": "0.1", "entry": "org.example.GameMod",
                                                          "settings": [{"key": "%s", "type": "directory", "required": true, "label": {"en": "Game folder"}, "check": {"contains": ["marker.txt"]},
                                                                        "shared": "example-game"},
                                                                       {"key": "locale", "type": "choice", "options": ["en-US", "ko-KR"], "default": "en-US", "label": {"en": "Text language"}}]}
                                                         """;
    /**
     * A mod whose launcher form shows the music volume among the engine settings.
     */
    private static final @NotNull String SHOWING_MANIFEST = """
                                                            {"format": 1, "id": "example", "name": {"en": "Example"}, "version": "1.0.0", "engine": "0.1",
                                                             "entry": "org.example.ExampleMod", "engineSettings": ["musicVolume"],
                                                             "settings": [{"key": "locale", "type": "choice", "options": ["en-US", "ko-KR"], "default": "en-US",
                                                                           "label": {"en": "Text language"}}]}
                                                            """;

    private static final @NotNull LocalizedText LABEL = LocalizedText.of(Map.of("en", "Option"));
    private static final double GAMMA = 1.25;
    private static final double TOO_BRIGHT = 3;

    /**
     * The speeds of an enumeration setting.
     */
    private enum Speed {
        SLOW,
        FAST
    }

    private static @NotNull SettingsSchema readSchema() throws ManifestException {
        return ModManifestReader.parse(MANIFEST.getBytes(StandardCharsets.UTF_8)).getSettings();
    }

    private static @NotNull FormField requireField(@NotNull SettingsForm form, @NotNull String key) {
        FormField field = form.findField(key);

        Assertions.assertNotNull(field, key);

        return field;
    }

    private static @NotNull ValidationProblem requireProblem(@NotNull FormField field) {
        ValidationProblem problem = field.findProblem();

        Assertions.assertNotNull(problem, field.getDefinition().getName());

        return problem;
    }

    @Test
    void create_should_generate_one_field_per_setting_type_with_the_defaults() throws ManifestException {
        SettingsForm form = SettingsForm.create(readSchema(), Map.of());
        List<SettingType> types = new ArrayList<>();

        for (FormField field : form.getFields()) {
            types.add(field.getDefinition().getType());
        }

        Assertions.assertEquals(Arrays.stream(SettingType.values()).filter(SettingType::isManifestType).toList(), types);
        Assertions.assertNull(requireField(form, "folder").getValue());
        Assertions.assertEquals("ko-KR", requireField(form, "locale").getValue());
        Assertions.assertEquals(Boolean.FALSE, requireField(form, "windowed").getValue());
        Assertions.assertEquals(60L, requireField(form, "frames").getValue());
    }

    @Test
    void required_settings_without_a_value_block_the_start() throws ManifestException {
        SettingsForm form = SettingsForm.create(readSchema(), Map.of());

        Assertions.assertFalse(form.isValid());
        Assertions.assertEquals(2, form.getInvalidCount());
        Assertions.assertEquals(ProblemCode.VALUE_REQUIRED, requireProblem(requireField(form, "folder")).getCode());
        Assertions.assertEquals(ProblemCode.VALUE_REQUIRED, requireProblem(requireField(form, "player")).getCode());
        Assertions.assertNull(requireField(form, "locale").findProblem());
        Assertions.assertFalse(requireField(form, "player").setInput("   "));
    }

    @Test
    void failed_checks_report_the_setting_message_or_the_problem_code(@TempDir @NotNull Path directory) throws ManifestException {
        SettingsForm form = SettingsForm.create(readSchema(), Map.of());
        FormField folder = requireField(form, "folder");
        FormField frames = requireField(form, "frames");

        Assertions.assertFalse(folder.setInput(directory.toString()));
        Assertions.assertEquals("Choose the folder that holds marker.txt.", requireProblem(folder).getDisplayText("en"));
        Assertions.assertEquals("marker.txt가 있는 폴더를 선택하세요.", requireProblem(folder).getDisplayText("ko"));

        Assertions.assertFalse(frames.setInput("fast"));
        Assertions.assertEquals(ProblemCode.VALUE_TYPE, requireProblem(frames).getCode());
        Assertions.assertFalse(frames.setInput("500"));
        Assertions.assertEquals(ProblemCode.VALUE_RANGE, requireProblem(frames).getCode());

        Assertions.assertFalse(requireField(form, "player").setInput("Player1"));
        Assertions.assertEquals(ProblemCode.VALUE_PATTERN, requireProblem(requireField(form, "player")).getCode());
        Assertions.assertFalse(requireField(form, "replay").setInput(directory.resolve("missing.sc4r").toString()));
        Assertions.assertEquals(ProblemCode.VALUE_FILE, requireProblem(requireField(form, "replay")).getCode());
    }

    @Test
    void save_should_write_values_that_the_runtime_resolves(@TempDir @NotNull Path directory) throws ManifestException,
                                                                                                     IOException,
                                                                                                     SettingValuesException {
        SettingsSchema schema = readSchema();
        SettingsForm form = SettingsForm.create(schema, Map.of());
        SettingValuesFile file = new SettingValuesFile(directory.resolve("userdata").resolve("settings").resolve("example.json"));

        Files.writeString(directory.resolve("marker.txt"), "", StandardCharsets.UTF_8);
        Assertions.assertTrue(requireField(form, "folder").setInput(directory.toString()));
        Assertions.assertTrue(requireField(form, "frames").setInput(" 144 "));
        Assertions.assertTrue(requireField(form, "player").setInput("Commander"));
        Assertions.assertTrue(form.isValid());

        form.save(new SettingValueStore(schema, file, new SettingValuesFile(directory.resolve("userdata").resolve("shared-settings.json"))));

        Map<String, Object> saved = file.read();
        SettingValues values = SettingValues.resolve(schema, saved);

        Assertions.assertEquals(directory, values.get(SettingKey.of("folder", Path.class)));
        Assertions.assertEquals(144, values.get(SettingKey.of("frames", Integer.class)));
        Assertions.assertEquals("Commander", values.get(SettingKey.of("player", String.class)));
        Assertions.assertFalse(values.get(SettingKey.of("windowed", Boolean.class)));
        Assertions.assertFalse(saved.containsKey("replay"));
        Assertions.assertFalse(saved.containsKey("locale"), "a field at its default is not saved");
        Assertions.assertEquals("ko-KR", values.get(SettingKey.of("locale", String.class)));
        Assertions.assertTrue(SettingsForm.create(schema, saved).isValid());
        Assertions.assertFalse(Files.exists(directory.resolve("userdata").resolve("shared-settings.json")));
    }

    @Test
    void save_should_keep_the_saved_values_of_the_settings_the_form_does_not_hold(@TempDir @NotNull Path directory) throws ManifestException,
                                                                                                                           IOException,
                                                                                                                           SettingValuesException {
        ModManifest manifest = ModManifestReader.parse(SHOWING_MANIFEST.getBytes(StandardCharsets.UTF_8));
        SettingValuesFile file = new SettingValuesFile(directory.resolve("example.json"));
        SettingValuesFile shared = new SettingValuesFile(directory.resolve("shared-settings.json"));
        SettingValueStore store = new SettingValueStore(manifest.getRunSettings(), file, shared);

        file.write(Map.of("uiScale", 150L, "musicVolume", 30L));

        SettingsForm form = SettingsForm.create(manifest.getLauncherSettings(), store.read());

        Assertions.assertEquals(List.of("locale", "musicVolume"), form.getFields().stream().map(field -> field.getDefinition().getName()).toList());
        Assertions.assertTrue(requireField(form, "musicVolume").setInput("40"));

        form.save(store);

        Assertions.assertEquals(Map.of("uiScale", 150L, "musicVolume", 40L), file.read(),
                                "the engine setting the form does not show keeps its value");

        Files.writeString(file.getPath(), "not json", StandardCharsets.UTF_8);
        form.save(store);

        Assertions.assertEquals(Map.of("musicVolume", 40L), file.read(), "a file without settings values keeps nothing and is replaced");
    }

    @Test
    void a_shared_field_is_one_field_of_both_forms_and_saved_once(@TempDir @NotNull Path directory) throws ManifestException,
                                                                                                           IOException,
                                                                                                           SettingValuesException {
        ModManifest first = ModManifestReader.parse(GAME_MANIFEST.formatted("first", "gameFolder").getBytes(StandardCharsets.UTF_8));
        ModManifest second = ModManifestReader.parse(GAME_MANIFEST.formatted("second", "folder").getBytes(StandardCharsets.UTF_8));
        SettingValuesFile sharedFile = new SettingValuesFile(directory.resolve("shared-settings.json"));
        SettingValuesFile firstFile = new SettingValuesFile(directory.resolve("first.json"));
        SettingValueStore firstStore = new SettingValueStore(first.getSettings(), firstFile, sharedFile);
        SettingValueStore secondStore = new SettingValueStore(second.getSettings(),
                                                              new SettingValuesFile(directory.resolve("second.json")),
                                                              sharedFile);
        Map<String, FormField> sharedFields = new HashMap<>();
        SettingsForm firstForm = SettingsForm.create(first.getSettings(), firstStore.read(), sharedFields);
        SettingsForm secondForm = SettingsForm.create(second.getSettings(), secondStore.read(), sharedFields);
        FormField folder = requireField(firstForm, "gameFolder");

        Assertions.assertSame(folder, firstForm.getFields().getFirst());
        Assertions.assertSame(folder, requireField(secondForm, "folder"));
        Assertions.assertEquals(Map.of("example-game", folder), sharedFields);
        Assertions.assertFalse(firstForm.isValid());
        Assertions.assertFalse(secondForm.isValid());

        Files.writeString(directory.resolve("marker.txt"), "", StandardCharsets.UTF_8);
        Assertions.assertTrue(folder.setInput(directory.toString()));
        Assertions.assertTrue(firstForm.isValid());
        Assertions.assertTrue(secondForm.isValid());

        secondForm.resetToDefaults();
        firstForm.save(firstStore);

        Assertions.assertEquals(directory.toString(), folder.getValue());
        Assertions.assertEquals(Map.of(), firstFile.read(), "the locale at its default is not saved");
        Assertions.assertEquals(Map.of("example-game", directory.toString()), sharedFile.read());
        Assertions.assertTrue(SettingsForm.create(second.getSettings(), secondStore.read()).isValid());
    }

    @Test
    void reset_to_defaults_should_restore_the_default_values() throws ManifestException {
        SettingsForm form = SettingsForm.create(readSchema(), Map.of("locale", "en-US", "frames", 200L));

        form.resetToDefaults();

        Assertions.assertEquals("ko-KR", requireField(form, "locale").getValue());
        Assertions.assertEquals(60L, requireField(form, "frames").getValue());
    }

    @Test
    void a_form_over_typed_values_holds_every_code_setting_type_and_applies_only_the_changed_settings_back() throws SettingValuesException {
        EnumSetting<Speed> speed = new EnumSetting<>("speed", LABEL, null, false, Speed.SLOW, null, Speed.class);
        DecimalSetting gamma = new DecimalSetting("gamma", LABEL, null, false, 1.0, null, 0.5, 2.0);
        KeyBindingSetting keys = new KeyBindingSetting("keys", LABEL, null, false, KeyBindings.EMPTY, null, List.of("save", "load"), false);
        ListSetting<Integer> seeks = new ListSetting<>("seeks", LABEL, null, false, List.of(), null,
                                                       new IntegerSetting("seek", LABEL, null, false, null, null, 0, null), 0, 3);
        PairSetting window = new PairSetting("window", LABEL, null, false, new IntegerPair(640, 480), null, 'x', new IntegerPair(1, 1), null);
        DecimalPairSetting scale = new DecimalPairSetting("scale", LABEL, null, false, new DecimalPair(1, 1), null,
                                                          'x', new DecimalPair(0.5, 0.5), new DecimalPair(4, 4));
        BooleanSetting sound = new BooleanSetting("sound", LABEL, null, false, true, null);
        SettingValues values = SettingValues.ofDefaults(SettingsSchema.of(List.of(speed, gamma, keys, seeks, window, scale, sound)));
        SettingsForm form = SettingsForm.create(values);
        List<SettingKey<?>> changed = new ArrayList<>();
        KeyStroke save = KeyStroke.ofCharacter('s', KeyStroke.CONTROL);

        values.addListener(changed::add);

        Assertions.assertEquals(List.of(SettingType.ENUM, SettingType.DECIMAL, SettingType.KEY_BINDINGS, SettingType.LIST, SettingType.PAIR,
                                        SettingType.DECIMAL_PAIR, SettingType.BOOLEAN),
                                form.getFields().stream().map(field -> field.getDefinition().getType()).toList());
        Assertions.assertEquals(speed.toJson(Speed.SLOW), requireField(form, "speed").getValue());
        Assertions.assertEquals("1.0x1.0", requireField(form, "scale").getValue(), "a field holds the value in the settings value file's form");
        Assertions.assertTrue(form.isValid());

        Assertions.assertTrue(requireField(form, "speed").setInput(speed.toJson(Speed.FAST)));
        Assertions.assertFalse(requireField(form, "gamma").setInput(Double.toString(TOO_BRIGHT)));
        Assertions.assertThrows(IllegalStateException.class, () -> form.applyTo(values), "an invalid form applies nothing");
        Assertions.assertTrue(requireField(form, "gamma").setInput(" " + GAMMA + " "));
        Assertions.assertTrue(requireField(form, "keys").setInput(Map.of("save", save.toString())));
        Assertions.assertTrue(requireField(form, "seeks").setInput(List.of(10L, 20L)));
        Assertions.assertTrue(requireField(form, "scale").setInput("1.5x2.25"));
        Assertions.assertFalse(requireField(form, "scale").setInput("1.5x2.25x3"));
        Assertions.assertTrue(requireField(form, "scale").setInput("1.5x2.25"));
        Assertions.assertTrue(requireField(form, "sound").setInput(Boolean.TRUE));
        Assertions.assertTrue(changed.isEmpty(), "the form holds the values until they are applied");

        form.applyTo(values);

        Assertions.assertEquals(List.of(speed.getKey(), gamma.getKey(), keys.getKey(), seeks.getKey(), scale.getKey()), changed,
                                "the unchanged window and sound are not set");
        Assertions.assertEquals(Speed.FAST, values.get(speed.getKey()));
        Assertions.assertEquals(GAMMA, values.get(gamma.getKey()));
        Assertions.assertEquals(save, values.get(keys.getKey()).find("save"));
        Assertions.assertEquals(List.of(10, 20), values.get(seeks.getKey()));
        Assertions.assertEquals(new DecimalPair(1.5, 2.25), values.get(scale.getKey()));
        Assertions.assertEquals(new IntegerPair(640, 480), values.get(window.getKey()));
    }

    @Test
    void an_empty_field_applies_its_setting_default() throws SettingValuesException {
        DecimalPairSetting scale = new DecimalPairSetting("scale", LABEL, null, false, new DecimalPair(1, 1), null, 'x', null, null);
        SettingValues values = SettingValues.ofDefaults(SettingsSchema.of(List.of(scale)));

        values.set(scale.getKey(), new DecimalPair(2, 2));

        SettingsForm form = SettingsForm.create(values);

        Assertions.assertEquals("2.0x2.0", requireField(form, "scale").getValue());
        Assertions.assertTrue(requireField(form, "scale").setInput("  "));

        form.applyTo(values);

        Assertions.assertEquals(new DecimalPair(1, 1), values.get(scale.getKey()));
    }
}
