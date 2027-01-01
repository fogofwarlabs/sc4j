package org.fogofwarlabs.sc4j.manifest.settings;

import org.fogofwarlabs.sc4j.base.json.JsonReader;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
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
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Tests reading the settings schema of a manifest, resolving it for a locale and validating saved values against its declarative checks.
 */
final class SettingsSchemaTest {
    private static final @NotNull String SCHEMA = """
                                                  [
                                                    {"key": "folder", "type": "directory", "required": true, "label": {"en": "Folder"},
                                                     "check": {"contains": ["game.info", "bin/game.exe"]},
                                                     "message": {"en": "Choose the game folder.", "ko": "게임 폴더를 선택하세요."}},
                                                    {"key": "replay", "type": "file", "extensions": [".sc4r"], "label": {"en": "Replay"}},
                                                    {"key": "locale", "type": "choice", "options": ["en-US", "ko-KR"], "default": "ko-KR", "label": {"en": "Language"}},
                                                    {"key": "music", "type": "boolean", "default": true, "label": {"en": "Music"}},
                                                    {"key": "speed", "type": "integer", "min": 0, "max": 6, "default": 4, "label": {"en": "Speed"}},
                                                    {"key": "name", "type": "string", "pattern": "[A-Za-z]{1,12}", "label": {"en": "Name"},
                                                     "message": {"en": "Use 1 to 12 letters."}}
                                                  ]
                                                  """;

    /**
     * Creates the files that the {@code folder} setting's {@code check.contains} lists.
     *
     * @param directory the game folder
     * @throws IOException if a file cannot be written
     */
    private static void createGameFolder(@NotNull Path directory) throws IOException {
        Files.writeString(directory.resolve("game.info"), "info");
        Files.createDirectories(directory.resolve("bin"));
        Files.writeString(directory.resolve("bin").resolve("game.exe"), "exe");
    }

    /**
     * Reads a schema that must be valid.
     *
     * @param json the {@code settings} list
     * @return the schema
     * @throws IOException if the JSON is broken
     */
    private static @NotNull SettingsSchema readValid(@NotNull String json) throws IOException {
        ValidationResult.Builder problems = new ValidationResult.Builder();
        SettingsSchema schema = SettingsSchema.read((List<?>) JsonReader.parse(json.getBytes(StandardCharsets.UTF_8)), "settings", problems);

        Assertions.assertTrue(problems.isValid(), problems.build().describe());

        return schema;
    }

    private static @NotNull ValidationResult readInvalid(@NotNull String json) throws IOException {
        ValidationResult.Builder problems = new ValidationResult.Builder();

        SettingsSchema.read((List<?>) JsonReader.parse(json.getBytes(StandardCharsets.UTF_8)), "settings", problems);

        ValidationResult result = problems.build();

        Assertions.assertFalse(result.isValid());

        return result;
    }

    private static @NotNull LocalizedText requireValueLabel(@NotNull IntegerSetting setting, int value) {
        LocalizedText label = setting.findValueLabel(value);

        Assertions.assertNotNull(label, "a label of " + value);

        return label;
    }

    @Test
    void read_should_create_one_definition_per_type() throws IOException {
        SettingsSchema schema = readValid(SCHEMA);

        Assertions.assertEquals(List.of(SettingType.DIRECTORY, SettingType.FILE, SettingType.CHOICE, SettingType.BOOLEAN, SettingType.INTEGER,
                                        SettingType.STRING),
                                schema.getDefinitions().stream().map(SettingDefinition::getType).toList());
        Assertions.assertEquals(List.of("sc4r"), ((FileSetting) schema.getDefinitions().get(1)).getExtensions());
        Assertions.assertEquals(4, schema.getDefinitions().get(4).findDefaultValue());
        Assertions.assertNull(schema.findDefinition("missing"));
    }

    @Test
    void read_should_report_inconsistent_definitions() throws IOException {
        Assertions.assertTrue(readInvalid("[{\"key\": \"a\", \"type\": \"color\", \"label\": {\"en\": \"A\"}}]")
                                      .hasProblem(ProblemCode.SETTING_TYPE_UNKNOWN));
        Assertions.assertTrue(readInvalid("[{\"key\": \"a\", \"type\": \"enum\", \"label\": {\"en\": \"A\"}}]")
                                      .hasProblem(ProblemCode.SETTING_TYPE_UNKNOWN));
        Assertions.assertTrue(readInvalid("[{\"key\": \"a\", \"type\": \"boolean\", \"label\": {\"en\": \"A\"}}," +
                                          " {\"key\": \"a\", \"type\": \"boolean\", \"label\": {\"en\": \"B\"}}]")
                                      .hasProblem(ProblemCode.SETTING_DUPLICATE));
        Assertions.assertTrue(readInvalid("[{\"key\": \"a\", \"type\": \"choice\", \"label\": {\"en\": \"A\"}}]")
                                      .hasProblem(ProblemCode.FIELD_MISSING));
        Assertions.assertTrue(readInvalid("[{\"key\": \"a\", \"type\": \"choice\", \"options\": [\"x\"], \"default\": \"y\", \"label\": {\"en\": \"A\"}}]")
                                      .hasProblem(ProblemCode.SETTING_INVALID));
        Assertions.assertTrue(readInvalid("[{\"key\": \"a\", \"type\": \"integer\", \"min\": 5, \"max\": 1, \"label\": {\"en\": \"A\"}}]")
                                      .hasProblem(ProblemCode.SETTING_INVALID));
        Assertions.assertTrue(readInvalid("[{\"key\": \"a\", \"type\": \"integer\", \"default\": \"4\", \"label\": {\"en\": \"A\"}}]")
                                      .hasProblem(ProblemCode.SETTING_INVALID));
        Assertions.assertTrue(readInvalid("[{\"key\": \"a\", \"type\": \"string\", \"pattern\": \"[\", \"label\": {\"en\": \"A\"}}]")
                                      .hasProblem(ProblemCode.SETTING_INVALID));
        Assertions.assertTrue(readInvalid("[{\"key\": \"a\", \"type\": \"directory\", \"check\": {\"contains\": [\"../x\"]}, \"label\": {\"en\": \"A\"}}]")
                                      .hasProblem(ProblemCode.SETTING_INVALID));
        Assertions.assertTrue(readInvalid("[{\"key\": \"a\", \"type\": \"directory\", \"check\": {\"containsAny\": [\"../x\"]}, \"label\": {\"en\": \"A\"}}]")
                                      .hasProblem(ProblemCode.SETTING_INVALID));
        Assertions.assertTrue(readInvalid("[{\"key\": \"1a\", \"type\": \"boolean\", \"label\": {\"en\": \"A\"}}]")
                                      .hasProblem(ProblemCode.FIELD_VALUE));
        Assertions.assertTrue(readInvalid("[{\"key\": \"a\", \"type\": \"boolean\"}]").hasProblem(ProblemCode.FIELD_MISSING));
    }

    @Test
    void validate_should_accept_values_that_pass_every_check(@TempDir @NotNull Path directory) throws IOException {
        SettingsSchema schema = readValid(SCHEMA).withPlaceChecks();
        Path replay = Files.writeString(directory.resolve("game.SC4R"), "replay");

        createGameFolder(directory);

        Map<String, Object> values = new HashMap<>();

        values.put("folder", directory.toString());
        values.put("replay", replay.toString());
        values.put("name", "Player");

        Assertions.assertTrue(schema.validate(values).isValid(), schema.validate(values).describe());
    }

    @Test
    void validate_should_report_failed_checks_with_the_setting_message(@TempDir @NotNull Path directory) throws IOException {
        SettingsSchema schema = readValid(SCHEMA).withPlaceChecks();
        Map<String, Object> values = new HashMap<>();

        Files.writeString(directory.resolve("game.info"), "info");
        values.put("folder", directory.toString());
        values.put("replay", directory.resolve("game.info").toString());
        values.put("locale", "de-DE");
        values.put("music", "yes");
        values.put("speed", 7L);
        values.put("name", "Player One");

        ValidationResult result = schema.validate(values);
        List<ProblemCode> codes = result.getProblems().stream().map(ValidationProblem::getCode).toList();

        Assertions.assertEquals(List.of(ProblemCode.VALUE_CONTAINS, ProblemCode.VALUE_EXTENSION, ProblemCode.VALUE_OPTION, ProblemCode.VALUE_TYPE,
                                        ProblemCode.VALUE_RANGE, ProblemCode.VALUE_PATTERN),
                                codes);

        ValidationProblem contains = result.getProblems().getFirst();

        Assertions.assertEquals("folder", contains.getSubject());
        Assertions.assertEquals("게임 폴더를 선택하세요.", contains.getDisplayText("ko"));
        Assertions.assertEquals("Use 1 to 12 letters.", result.getProblems().getLast().getDisplayText("ko"));
        Assertions.assertTrue(result.getProblems().get(1).getText().contains("does not have one of the extensions"));
        Assertions.assertEquals("Replay: sc4r file required.", schema.getDefinitions().get(1).describeProblem(result.getProblems().get(1), "en"));
    }

    @Test
    void read_should_take_the_labels_of_options_and_values_which_problems_name() throws IOException {
        SettingsSchema schema = readValid("""
                                          [
                                            {"key": "quality", "type": "choice", "options": ["low", "high"],
                                             "label": {"en": "Quality", "ko": "품질"}, "optionLabels": {"low": {"en": "Low", "ko": "낮음"}}},
                                            {"key": "frames", "type": "integer", "min": 0, "max": 240, "label": {"en": "Frames", "ko": "프레임"},
                                             "valueLabels": {"0": {"en": "None", "ko": "없음"}}}
                                          ]
                                          """);
        ChoiceSetting quality = (ChoiceSetting) schema.getDefinitions().getFirst();
        IntegerSetting frames = (IntegerSetting) schema.getDefinitions().getLast();
        ValidationResult result = schema.validate(Map.of("quality", "medium", "frames", 300L));

        Assertions.assertEquals("낮음", quality.getOptionLabel("low").get("ko"));
        Assertions.assertEquals("high", quality.getOptionLabel("high").get("ko"), "an option without a label shows itself");
        Assertions.assertEquals("없음", requireValueLabel(frames, 0).get("ko"));
        Assertions.assertNull(frames.findValueLabel(60));
        Assertions.assertEquals("Quality: one of Low, high.", quality.describeProblem(result.getProblems().getFirst(), "en"));
        Assertions.assertEquals("프레임: 범위 0 .. 240.", frames.describeProblem(result.getProblems().getLast(), "ko"));
    }

    @Test
    void read_should_refuse_labels_of_no_option_or_value() throws IOException {
        String choice = "[{\"key\": \"a\", \"type\": \"choice\", \"options\": [\"x\"], \"label\": {\"en\": \"A\"}," +
                        " \"optionLabels\": %s}]";
        String integer = "[{\"key\": \"a\", \"type\": \"integer\", \"min\": 0, \"max\": 9, \"label\": {\"en\": \"A\"}," +
                         " \"valueLabels\": %s}]";

        Assertions.assertTrue(readInvalid(choice.formatted("{\"y\": {\"en\": \"Y\"}}")).hasProblem(ProblemCode.SETTING_INVALID));
        Assertions.assertTrue(readInvalid(choice.formatted("{\"x\": \"X\"}")).hasProblem(ProblemCode.FIELD_TYPE));
        Assertions.assertTrue(readInvalid(integer.formatted("{\"10\": {\"en\": \"Ten\"}}")).hasProblem(ProblemCode.SETTING_INVALID));
        Assertions.assertTrue(readInvalid(integer.formatted("{\"one\": {\"en\": \"One\"}}")).hasProblem(ProblemCode.SETTING_INVALID));
    }

    @Test
    void validate_should_require_a_value_without_default() throws IOException {
        SettingsSchema schema = readValid(SCHEMA);
        ValidationResult result = schema.validate(Map.of());

        Assertions.assertEquals(1, result.getProblems().size());
        Assertions.assertEquals(ProblemCode.VALUE_REQUIRED, result.getProblems().getFirst().getCode());
        Assertions.assertEquals("folder", result.getProblems().getFirst().getSubject());
        Assertions.assertNull(result.getProblems().getFirst().findMessage());
    }

    @Test
    void validate_should_report_places_that_do_not_exist_with_place_checks(@TempDir @NotNull Path directory) throws IOException {
        SettingsSchema schema = readValid(SCHEMA);
        Map<String, Object> values = Map.of("folder", directory.resolve("missing").toString(), "replay", directory.resolve("missing.sc4r").toString());
        ValidationResult result = schema.withPlaceChecks().validate(values);

        Assertions.assertTrue(schema.validate(values).isValid(), schema.validate(values).describe());
        Assertions.assertEquals(List.of(ProblemCode.VALUE_DIRECTORY, ProblemCode.VALUE_FILE),
                                result.getProblems().stream().map(ValidationProblem::getCode).toList());
    }

    @Test
    void validate_should_check_the_extension_of_a_file_without_looking_at_the_disk() throws IOException {
        SettingsSchema schema = readValid(SCHEMA);

        Assertions.assertTrue(schema.validate(Map.of("folder", "game", "replay", "missing.SC4R")).isValid());
        Assertions.assertTrue(schema.validate(Map.of("folder", "game", "replay", "missing.txt")).hasProblem(ProblemCode.VALUE_EXTENSION));
    }

    @Test
    void with_place_checks_should_reach_the_elements_of_a_list(@TempDir @NotNull Path directory) {
        LocalizedText label = LocalizedText.of(Map.of("en", "Replays"));
        FileSetting replay = new FileSetting("replay", label, null, false, null, null, List.of());
        SettingsSchema schema = SettingsSchema.of(List.of(new ListSetting<>("replays", label, null, false, null, null, replay, 0, 4)));
        Map<String, Object> values = Map.of("replays", List.of(directory.resolve("missing.sc4r").toString()));

        Assertions.assertTrue(schema.validate(values).isValid());
        Assertions.assertTrue(schema.withPlaceChecks().validate(values).hasProblem(ProblemCode.VALUE_FILE));
    }

    @Test
    void read_should_refuse_the_key_of_an_engine_setting_and_merge_should_follow_with_the_engine_settings() throws IOException {
        ValidationResult.Builder problems = new ValidationResult.Builder();
        String json = """
                      [{"key": "vsync", "type": "boolean", "label": {"en": "Sync"}}]
                      """;
        SettingsSchema refused = SettingsSchema.read((List<?>) JsonReader.parse(json.getBytes(StandardCharsets.UTF_8)), "settings", problems);
        SettingsSchema merged = readValid(SCHEMA).merge(EngineSettings.SCHEMA);

        Assertions.assertTrue(problems.build().hasProblem(ProblemCode.SETTING_DUPLICATE));
        Assertions.assertTrue(refused.getDefinitions().isEmpty());
        Assertions.assertEquals("folder", merged.getDefinitions().getFirst().getName());
        Assertions.assertSame(EngineSettings.SCHEMA.findDefinition(EngineSettings.VSYNC), merged.findDefinition(EngineSettings.VSYNC));
        Assertions.assertNull(merged.findDefinition(SettingKey.of("vsync", Boolean.class)));
        Assertions.assertThrows(IllegalArgumentException.class, () -> EngineSettings.SCHEMA.merge(EngineSettings.SCHEMA));
    }

    @Test
    void with_locale_should_default_a_locale_choice_to_the_locales_option_and_not_save_it() throws IOException, SettingValuesException {
        String json = """
                      [{"key": "locale", "type": "choice", "label": {"en": "Text language"}, "options": ["en-US", "ko-KR"], "default": "en-US",
                        "localeDefault": true},
                       {"key": "music", "type": "boolean", "default": true, "label": {"en": "Music"}}]
                      """;
        SettingsSchema schema = readValid(json);
        SettingsSchema korean = schema.withLocale(Locale.KOREA);
        SettingKey<String> key = SettingKey.of("locale", String.class);
        SettingValues values = SettingValues.resolve(korean, Map.of());

        Assertions.assertEquals("en-US", SettingValues.resolve(schema, Map.of()).get(key), "an unresolved schema gives the declared default");
        Assertions.assertEquals("ko-KR", values.get(key));
        Assertions.assertSame(schema.getDefinitions().getLast(), korean.getDefinitions().getLast(), "the other settings stay");

        values.set(key, "ko-KR");

        Assertions.assertEquals(Map.of(), values.toSavedValues(), "the locale's option is the default, not a choice");

        values.set(key, "en-US");

        Assertions.assertEquals(Map.of("locale", "en-US"), values.toSavedValues());
    }
}
