package org.fogofwarlabs.sc4j.manifest.settings.value;

import org.fogofwarlabs.sc4j.base.json.JsonReader;
import org.fogofwarlabs.sc4j.manifest.settings.*;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.fogofwarlabs.sc4j.manifest.validation.ProblemCode;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationProblem;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tests the settings value file round trip and the typed values resolved from it, also of an options schema built in code with enumerations,
 * decimal numbers, key bindings and lists.
 */
final class SettingValuesFileTest {
    private static final @NotNull LocalizedText LABEL = LocalizedText.of(Map.of("en", "Option"));
    private static final @NotNull EnumSetting<Quality> QUALITY = new EnumSetting<>("graphics.quality", LABEL, null, false, Quality.HIGH, null,
                                                                                   Quality.class);
    private static final @NotNull DecimalSetting SENSITIVITY = new DecimalSetting("input.sensitivity", LABEL, null, false, 1.0, null, 0.25, 4.0);
    private static final @NotNull KeyBindingSetting HOTKEYS = new KeyBindingSetting("input.hotkeys", LABEL, null, false, KeyBindings.EMPTY, null,
                                                                                    List.of("save", "scrollLeft"), false);
    private static final @NotNull ListSetting<String> RECENT_MAPS = new ListSetting<>("maps.recent", LABEL, null, false, List.of(), null,
                                                                                      new StringSetting("map", LABEL, null, false, null, null, null),
                                                                                      0, 2);
    private static final @NotNull SettingsSchema OPTIONS = SettingsSchema.of(List.of(QUALITY, SENSITIVITY, HOTKEYS, RECENT_MAPS));

    private static final @NotNull String SCHEMA = """
                                                  [
                                                    {"key": "folder", "type": "directory", "required": true, "label": {"en": "Folder"}},
                                                    {"key": "locale", "type": "choice", "options": ["en-US", "ko-KR"], "default": "ko-KR", "label": {"en": "Language"}},
                                                    {"key": "music", "type": "boolean", "label": {"en": "Music"}},
                                                    {"key": "speed", "type": "integer", "min": 0, "max": 6, "label": {"en": "Speed"}},
                                                    {"key": "name", "type": "string", "label": {"en": "Name"}}
                                                  ]
                                                  """;

    /**
     * The graphics quality of the options schema.
     */
    private enum Quality {
        LOW,
        HIGH,
        ULTRA
    }

    private static @NotNull SettingsSchema readSchema() throws IOException {
        ValidationResult.Builder problems = new ValidationResult.Builder();
        SettingsSchema schema = SettingsSchema.read((List<?>) JsonReader.parse(SCHEMA.getBytes(StandardCharsets.UTF_8)), "settings", problems);

        Assertions.assertTrue(problems.isValid(), problems.build().describe());

        return schema;
    }

    @Test
    void write_and_read_should_round_trip_typed_values(@TempDir @NotNull Path directory) throws IOException, SettingValuesException {
        SettingsSchema schema = readSchema();
        SettingValuesFile file = new SettingValuesFile(directory.resolve("settings").resolve("example.json"));
        Map<String, Object> saved = new LinkedHashMap<>();

        saved.put("folder", directory.toString());
        saved.put("music", false);
        saved.put("speed", 5L);
        saved.put("name", "플레이어");

        file.write(saved);

        SettingValues values = SettingValues.resolve(schema, file.read());

        Assertions.assertEquals(directory.toString(), values.get(SettingKey.of("folder", String.class)));
        Assertions.assertEquals("ko-KR", values.get(SettingKey.of("locale", String.class)));
        Assertions.assertFalse(values.get(SettingKey.of("music", Boolean.class)));
        Assertions.assertEquals(5, values.get(SettingKey.of("speed", Integer.class)));
        Assertions.assertEquals("플레이어", values.get(SettingKey.of("name", String.class)));

        file.write(values.toSavedValues());

        Assertions.assertEquals(values.toSavedValues(), SettingValues.resolve(schema, file.read()).toSavedValues());
        Assertions.assertTrue(Files.readString(file.getPath(), StandardCharsets.UTF_8).startsWith("{\n  \"format\": 1,"));
    }

    @Test
    void resolve_should_reject_missing_required_values_and_typed_access_errors(@TempDir @NotNull Path directory) throws IOException, SettingValuesException {
        SettingsSchema schema = readSchema();
        SettingValuesFile missing = new SettingValuesFile(directory.resolve("missing.json"));

        Assertions.assertEquals(Map.of(), missing.read());

        SettingValuesException exception = Assertions.assertThrows(SettingValuesException.class, () -> SettingValues.resolve(schema, missing.read()));

        Assertions.assertTrue(exception.getResult().hasProblem(ProblemCode.VALUE_REQUIRED));

        SettingValues values = SettingValues.resolve(schema, Map.of("folder", directory.toString()));
        SettingKey<Boolean> music = SettingKey.of("music", Boolean.class);
        SettingKey<Integer> speed = SettingKey.of("speed", Integer.class);

        Assertions.assertFalse(values.hasValue(music));
        Assertions.assertThrows(IllegalStateException.class, () -> values.get(music));
        Assertions.assertThrows(IllegalArgumentException.class, () -> values.get(SettingKey.of("locale", Integer.class)));
        Assertions.assertThrows(IllegalArgumentException.class, () -> values.get(SettingKey.of("unknown", String.class)));
        Assertions.assertThrows(IllegalArgumentException.class, () -> values.set(speed, -1));
    }

    @Test
    void set_should_check_the_value_and_tell_the_listeners_of_a_change(@TempDir @NotNull Path directory) throws IOException, SettingValuesException {
        SettingValues values = SettingValues.resolve(readSchema(), Map.of("folder", directory.toString()));
        SettingKey<Boolean> music = SettingKey.of("music", Boolean.class);
        List<SettingKey<?>> changes = new ArrayList<>();

        values.addListener(changes::add);
        values.set(music, true);
        values.set(music, true);

        Assertions.assertTrue(values.get(music));
        Assertions.assertEquals(List.of(music), changes);
        Assertions.assertEquals(true, values.toSavedValues().get("music"));

        values.set(music, null);

        Assertions.assertFalse(values.hasValue(music));
        Assertions.assertEquals(List.of(music, music), changes);
    }

    @Test
    void read_should_reject_a_broken_file(@TempDir @NotNull Path directory) throws IOException {
        Path broken = Files.writeString(directory.resolve("broken.json"), "{\"format\": 1, \"values\": ");
        Path flat = Files.writeString(directory.resolve("flat.json"), "{\"folder\": \"C:/Games\"}");
        Path future = Files.writeString(directory.resolve("future.json"), "{\"format\": 2, \"values\": {}}");

        for (Path path : List.of(broken, flat, future)) {
            ValidationResult result = Assertions.assertThrows(SettingValuesException.class, () -> new SettingValuesFile(path).read()).getResult();

            Assertions.assertTrue(result.hasProblem(ProblemCode.VALUES_SYNTAX), path.toString());
        }
    }

    @Test
    void write_and_read_should_round_trip_the_values_of_an_options_schema_built_in_code(@TempDir @NotNull Path directory) throws IOException,
                                                                                                                                 SettingValuesException {
        SettingValues values = SettingValues.ofDefaults(OPTIONS);
        SettingValuesFile file = new SettingValuesFile(directory.resolve("options.json"));
        KeyBindings bindings = KeyBindings.EMPTY.withBinding("save", KeyStroke.of("S", KeyStroke.CONTROL))
                                                .withBinding("scrollLeft", KeyStroke.of("LEFT", 0));

        Assertions.assertEquals(Quality.HIGH, values.get(QUALITY.getKey()));
        Assertions.assertEquals(List.of(), values.get(SettingKey.ofList("maps.recent", String.class)));

        values.set(QUALITY.getKey(), Quality.ULTRA);
        values.set(SENSITIVITY.getKey(), 2.5);
        values.set(HOTKEYS.getKey(), bindings);
        values.set(RECENT_MAPS.getKey(), List.of("Ford", "Plains"));

        file.write(values.toSavedValues());

        SettingValues read = SettingValues.resolve(OPTIONS, file.read());

        Assertions.assertEquals(Quality.ULTRA, read.get(SettingKey.of("graphics.quality", Quality.class)));
        Assertions.assertEquals(2.5, read.get(SettingKey.of("input.sensitivity", Double.class)));
        Assertions.assertEquals(bindings, read.get(SettingKey.of("input.hotkeys", KeyBindings.class)));
        Assertions.assertEquals(List.of("Ford", "Plains"), read.get(SettingKey.ofList("maps.recent", String.class)));
        Assertions.assertEquals("ultra", read.toSavedValues().get("graphics.quality"));
        Assertions.assertEquals(Map.of("save", "control+S", "scrollLeft", "LEFT"), read.toSavedValues().get("input.hotkeys"));
        Assertions.assertNull(OPTIONS.findDefinition(SettingKey.ofList("maps.recent", Integer.class)));
    }

    @Test
    void set_should_refuse_values_that_fail_the_checks_of_an_options_schema_built_in_code() throws SettingValuesException {
        SettingValues values = SettingValues.ofDefaults(OPTIONS);
        KeyStroke save = KeyStroke.of("S", KeyStroke.CONTROL);
        KeyBindings twice = KeyBindings.EMPTY.withBinding("save", save).withBinding("scrollLeft", save);
        EnumSetting<Quality> lowOrHigh = new EnumSetting<>("quality", LABEL, null, false, null, null,
                                                           Quality.class, List.of(Quality.LOW, Quality.HIGH));
        ValidationResult.Builder problems = new ValidationResult.Builder();

        Assertions.assertThrows(IllegalArgumentException.class, () -> values.set(SENSITIVITY.getKey(), 5.0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> values.set(HOTKEYS.getKey(), KeyBindings.EMPTY.withBinding("jump", save)));
        Assertions.assertThrows(IllegalArgumentException.class, () -> values.set(HOTKEYS.getKey(), twice));
        Assertions.assertThrows(IllegalArgumentException.class, () -> values.set(RECENT_MAPS.getKey(), List.of("Ford", "Plains", "Delta")));

        lowOrHigh.check(Quality.ULTRA, problems);

        Assertions.assertTrue(problems.build().hasProblem(ProblemCode.VALUE_OPTION));

        Map<String, Object> saved = Map.of("graphics.quality", "medium", "maps.recent", List.of(1L));
        SettingValuesException exception = Assertions.assertThrows(SettingValuesException.class, () -> SettingValues.resolve(OPTIONS, saved));

        Assertions.assertEquals(List.of(ProblemCode.VALUE_TYPE, ProblemCode.VALUE_TYPE),
                                exception.getResult().getProblems().stream().map(ValidationProblem::getCode).toList());
    }

    @Test
    void resolve_should_give_the_default_for_each_invalid_value_and_keep_the_others() {
        Map<String, Object> saved = Map.of("graphics.quality", "medium", "input.sensitivity", 2.0, "maps.recent", List.of(1L));
        ValidationResult.Builder problems = new ValidationResult.Builder();
        SettingValues values = SettingValues.resolve(OPTIONS, saved, problems);
        ValidationResult result = problems.build();

        Assertions.assertEquals(Quality.HIGH, values.get(QUALITY.getKey()));
        Assertions.assertEquals(2.0, values.get(SENSITIVITY.getKey()));
        Assertions.assertEquals(List.of(), values.get(RECENT_MAPS.getKey()));
        Assertions.assertEquals(List.of("graphics.quality", "maps.recent"), result.getProblems().stream().map(ValidationProblem::getSubject).toList());
    }

    @Test
    void resolve_should_leave_a_required_setting_without_a_usable_value_and_a_default_without_a_value() throws IOException {
        SettingsSchema schema = readSchema();
        SettingKey<String> folder = SettingKey.of("folder", String.class);
        ValidationResult.Builder missing = new ValidationResult.Builder();
        ValidationResult.Builder invalid = new ValidationResult.Builder();

        Assertions.assertFalse(SettingValues.resolve(schema, Map.of(), missing).hasValue(folder));
        Assertions.assertTrue(missing.isValid(), "a missing value is no problem");
        Assertions.assertFalse(SettingValues.resolve(schema, Map.of("folder", 5L), invalid).hasValue(folder));
        Assertions.assertEquals(List.of(ProblemCode.VALUE_TYPE), invalid.build().getProblems().stream().map(ValidationProblem::getCode).toList());
    }

    @Test
    void a_key_binding_setting_that_shares_strokes_binds_one_character_key_to_several_actions(@TempDir @NotNull Path directory) throws IOException,
                                                                                                                                       SettingValuesException {
        KeyBindingSetting cards = new KeyBindingSetting("input.cards", LABEL, null, false, KeyBindings.EMPTY, null,
                                                        List.of("marine.attack", "tank.attack", "tank.siege"), true);
        SettingsSchema schema = SettingsSchema.of(List.of(cards));
        SettingValues values = SettingValues.ofDefaults(schema);
        SettingValuesFile file = new SettingValuesFile(directory.resolve("options.json"));
        KeyStroke attack = KeyStroke.ofCharacter('a', 0);
        KeyBindings bindings = KeyBindings.EMPTY.withBinding("marine.attack", attack)
                                                .withBinding("tank.attack", attack)
                                                .withBinding("tank.siege", KeyStroke.ofCharacter('o', KeyStroke.SHIFT));

        values.set(cards.getKey(), bindings);

        file.write(values.toSavedValues());

        SettingValues read = SettingValues.resolve(schema, file.read());

        Assertions.assertTrue(cards.isSharingStrokes());
        Assertions.assertEquals(bindings, read.get(cards.getKey()));
        Assertions.assertEquals(Map.of("marine.attack", "'a'", "tank.attack", "'a'", "tank.siege", "shift+'o'"),
                                read.toSavedValues().get("input.cards"));
    }
}
