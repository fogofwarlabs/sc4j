package org.fogofwarlabs.sc4j.manifest;

import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.manifest.settings.*;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.manifest.test.TestJarUtils;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.fogofwarlabs.sc4j.manifest.validation.ProblemCode;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationProblem;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tests reading and validating a mod manifest from bytes and from a mod jar.
 */
final class ModManifestReaderTest {
    private static final @NotNull String VALID_MANIFEST = """
                                                          {
                                                            "format": 1,
                                                            "id": "example-mod",
                                                            "name": {"en": "Example", "ko": "예제"},
                                                            "version": "1.2.3-beta.1",
                                                            "engine": "0.1",
                                                            "entry": "org.example.ExampleMod",
                                                            "description": {"en": "An example."},
                                                            "authors": ["Fog of War Labs"],
                                                            "license": "MIT",
                                                            "website": "https://example.org",
                                                            "images": {"icon": "meta/icon.png", "screenshots": ["meta/screenshots/1.png"]},
                                                            "settings": [
                                                              {"key": "gameFolder", "type": "directory", "required": true, "label": {"en": "Folder", "ko": "폴더"},
                                                               "check": {"contains": ["game.info", "bin/game.exe"]},
                                                               "message": {"en": "Choose the game folder.", "ko": "게임 폴더를 선택하세요."},
                                                               "detect": {"uninstallEntries": ["Example Game"], "programFolders": ["Example Game"]},
                                                               "shared": "example-game"},
                                                              {"key": "dataDirectory", "type": "directory", "label": {"en": "Data"}},
                                                              {"key": "locale", "type": "choice", "options": ["en-US", "ko-KR"], "default": "ko-KR",
                                                               "label": {"en": "Text language"}}
                                                            ]
                                                          }
                                                          """;

    private static final @NotNull String ICON_ENTRY = "meta/icon.png";
    private static final @NotNull String SCREENSHOT_ENTRY = "meta/screenshots/1.png";

    private static @NotNull ValidationResult parseInvalid(@NotNull String manifest) {
        return Assertions.assertThrows(ManifestException.class, () -> ModManifestReader.parse(manifest.getBytes(StandardCharsets.UTF_8))).getResult();
    }

    private static @NotNull Map<String, byte[]> createEntries(boolean withIcon, boolean withScreenshot) {
        Map<String, byte[]> entries = new LinkedHashMap<>();

        entries.put(TestJarUtils.MANIFEST_ENTRY, VALID_MANIFEST.getBytes(StandardCharsets.UTF_8));

        if (withIcon) {
            entries.put(ICON_ENTRY, TestJarUtils.PNG_CONTENTS);
        }

        if (withScreenshot) {
            entries.put(SCREENSHOT_ENTRY, TestJarUtils.PNG_CONTENTS);
        }

        return entries;
    }

    private static @NotNull String createManifestWithNotices(@NotNull String notices) {
        return VALID_MANIFEST.replace("\"website\": \"https://example.org\",",
                                      "\"website\": \"https://example.org\",\n  \"notices\": " + notices + ",");
    }

    private static @NotNull List<@NotNull String> listNoticeSubjects(@NotNull String notices) {
        return parseInvalid(createManifestWithNotices(notices)).getProblems().stream().map(ValidationProblem::getSubject).toList();
    }

    private static @NotNull String createManifestWithTools(@NotNull String tools, @NotNull EngineVersion engine) {
        return VALID_MANIFEST.replace("\"engine\": \"0.1\"", "\"engine\": \"" + engine + "\"")
                             .replace("\"website\": \"https://example.org\",", "\"website\": \"https://example.org\",\n  \"tools\": " + tools + ",");
    }

    private static @NotNull List<@NotNull String> listToolSubjects(@NotNull String tools) {
        return parseInvalid(createManifestWithTools(tools, EngineVersion.CURRENT)).getProblems().stream().map(ValidationProblem::getSubject).toList();
    }

    private static @NotNull String createManifestWithRequirements(@NotNull String requirements) {
        return VALID_MANIFEST.replace("\"website\": \"https://example.org\",",
                                      "\"website\": \"https://example.org\",\n  \"requires\": " + requirements + ",");
    }

    private static @NotNull List<@NotNull String> listRequirementSubjects(@NotNull String requirements) {
        return parseInvalid(createManifestWithRequirements(requirements)).getProblems().stream().map(ValidationProblem::getSubject).toList();
    }

    private static @NotNull String createManifestWithFolders(@NotNull String folders) {
        return VALID_MANIFEST.replace("\"website\": \"https://example.org\",",
                                      "\"website\": \"https://example.org\",\n  \"folders\": " + folders + ",");
    }

    private static @NotNull List<@NotNull String> listFolderSubjects(@NotNull String folders) {
        return parseInvalid(createManifestWithFolders(folders)).getProblems().stream().map(ValidationProblem::getSubject).toList();
    }

    private static @NotNull String createManifestWithEngineDefaults(@NotNull String defaults) {
        return VALID_MANIFEST.replace("\"website\": \"https://example.org\",",
                                      "\"website\": \"https://example.org\",\n  \"engineDefaults\": " + defaults + ",");
    }

    private static @NotNull String createManifestWithEngineSettings(@NotNull String engineSettings) {
        return VALID_MANIFEST.replace("\"website\": \"https://example.org\",",
                                      "\"website\": \"https://example.org\",\n  \"engineSettings\": " + engineSettings + ",");
    }

    private static @NotNull List<@NotNull String> listNames(@NotNull SettingsSchema schema) {
        return schema.getDefinitions().stream().map(SettingDefinition::getName).toList();
    }

    private static @NotNull String createFolder(@NotNull String id, @NotNull String path) {
        return "{\"id\": \"" + id + "\", \"path\": \"" + path + "\", \"label\": {\"en\": \"Open folder\"}}";
    }

    @Test
    void parse_should_read_every_field_of_a_valid_manifest() throws ManifestException {
        ModManifest manifest = ModManifestReader.parse(VALID_MANIFEST.getBytes(StandardCharsets.UTF_8));

        Assertions.assertEquals(1, manifest.getFormat());
        Assertions.assertEquals("example-mod", manifest.getId());
        Assertions.assertEquals("1.2.3-beta.1", manifest.getVersion().toString());
        Assertions.assertEquals(EngineVersion.parse("0.1"), manifest.getEngine());
        Assertions.assertEquals("org.example.ExampleMod", manifest.getEntry());
        Assertions.assertEquals("예제", manifest.getName().get("ko"));
        Assertions.assertEquals("An example.", manifest.findDescription() == null ? null : manifest.findDescription().get("ko"));
        Assertions.assertEquals(List.of("Fog of War Labs"), manifest.getAuthors());
        Assertions.assertEquals("MIT", manifest.findLicense());
        Assertions.assertEquals("https://example.org", manifest.findWebsite());
        Assertions.assertEquals(List.of(ICON_ENTRY, SCREENSHOT_ENTRY), manifest.getImages().getEntries());

        List<SettingDefinition<?>> settings = manifest.getSettings().getDefinitions();

        Assertions.assertEquals(3, settings.size());

        DirectorySetting folder = (DirectorySetting) settings.get(0);
        DirectorySetting data = (DirectorySetting) settings.get(1);

        Assertions.assertEquals("gameFolder", folder.getName());
        Assertions.assertTrue(folder.isRequired());
        Assertions.assertEquals(List.of("game.info", "bin/game.exe"), folder.getContainedPaths());
        Assertions.assertEquals("게임 폴더를 선택하세요.", folder.findMessage() == null ? null : folder.findMessage().get("ko"));
        Assertions.assertEquals(List.of("Example Game"), folder.getUninstallEntries());
        Assertions.assertEquals(List.of("Example Game"), folder.getProgramFolders());
        Assertions.assertEquals("example-game", folder.findSharedName());
        Assertions.assertFalse(data.isRequired());
        Assertions.assertEquals(List.of(), data.getUninstallEntries());
        Assertions.assertNull(data.findSharedName());

        ChoiceSetting locale = (ChoiceSetting) settings.get(2);

        Assertions.assertNull(locale.findSharedName());
        Assertions.assertEquals("ko-KR", locale.findDefaultValue());
        Assertions.assertEquals(List.of("en-US", "ko-KR"), locale.getOptions());
        Assertions.assertTrue(manifest.checkEngine(EngineVersion.parse("0.1")).isValid());
    }

    @Test
    void parse_should_reject_broken_json() {
        ValidationResult result = parseInvalid("{\"format\": 1, \"id\": ");

        Assertions.assertTrue(result.hasProblem(ProblemCode.MANIFEST_SYNTAX), result.describe());
        Assertions.assertTrue(parseInvalid("[1, 2]").hasProblem(ProblemCode.FIELD_TYPE));
    }

    @Test
    void parse_should_report_every_missing_required_field() {
        ValidationResult result = parseInvalid("{}");
        List<String> subjects = result.getProblems().stream().filter(problem -> problem.getCode() == ProblemCode.FIELD_MISSING)
                                      .map(ValidationProblem::getSubject).toList();

        Assertions.assertEquals(List.of("format", "id", "version", "engine", "entry", "name"), subjects);
    }

    @Test
    void parse_should_report_unknown_fields_of_every_object() {
        String manifest = VALID_MANIFEST.replace("\"format\": 1,", "\"format\": 1, \"main\": \"org.example.ExampleMod\",")
                                        .replace("\"engine\": \"0.1\"", "\"engine\": \"" + EngineVersion.CURRENT + "\"")
                                        .replace("\"icon\": \"meta/icon.png\"", "\"icon\": \"meta/icon.png\", \"logo\": \"meta/logo.png\"")
                                        .replace("\"required\": true,", "\"required\": true, \"min\": 1,")
                                        .replace("\"contains\": [", "\"containz\": [], \"contains\": [")
                                        .replace("\"programFolders\": [\"Example Game\"]", "\"programFolders\": [\"Example Game\"], \"registry\": []")
                                        .replace("\"default\": \"ko-KR\",", "\"default\": \"ko-KR\", \"systemDefault\": true,");
        String withObjects = manifest.replace("\"website\": \"https://example.org\",",
                                              """
                                              "website": "https://example.org",
                                              "requires": [{"id": "base-mod", "version": "1.0.0", "optional": true}],
                                              "tools": [{"id": "script", "entry": "org.example.Script", "main": "org.example.Script"}],
                                              "folders": [{"id": "maps", "path": "maps", "label": {"en": "Maps"}, "icon": "maps.png"}],
                                              """);
        ValidationResult result = parseInvalid(withObjects);

        Assertions.assertEquals(List.of("requires[0].optional", "images.logo", "settings[0].check.containz", "settings[0].detect.registry",
                                        "settings[0].min", "settings[2].systemDefault", "tools[0].main", "folders[0].icon", "main"),
                                result.getProblems().stream().map(ValidationProblem::getSubject).toList());
        Assertions.assertTrue(result.getProblems().stream().allMatch(problem -> problem.getCode() == ProblemCode.FIELD_UNKNOWN), result.describe());
    }

    @Test
    void parse_should_reject_bad_id_version_engine_and_entry_syntax() {
        Assertions.assertTrue(parseInvalid(VALID_MANIFEST.replace("\"example-mod\"", "\"Example\"")).hasProblem(ProblemCode.ID_SYNTAX));
        Assertions.assertTrue(parseInvalid(VALID_MANIFEST.replace("\"example-mod\"", "\"example--mod\"")).hasProblem(ProblemCode.ID_SYNTAX));
        Assertions.assertTrue(parseInvalid(VALID_MANIFEST.replace("\"example-mod\"", "\"../mod\"")).hasProblem(ProblemCode.ID_SYNTAX));
        Assertions.assertTrue(parseInvalid(VALID_MANIFEST.replace("\"1.2.3-beta.1\"", "\"1.2\"")).hasProblem(ProblemCode.VERSION_SYNTAX));
        Assertions.assertTrue(parseInvalid(VALID_MANIFEST.replace("\"engine\": \"0.1\"", "\"engine\": \"one\"")).hasProblem(ProblemCode.ENGINE_SYNTAX));
        Assertions.assertTrue(parseInvalid(VALID_MANIFEST.replace("org.example.ExampleMod", "org.example.Example Mod")).hasProblem(ProblemCode.ENTRY_SYNTAX));
        Assertions.assertTrue(parseInvalid(VALID_MANIFEST.replace("\"format\": 1", "\"format\": 2")).hasProblem(ProblemCode.FORMAT_UNSUPPORTED));
        Assertions.assertTrue(parseInvalid(VALID_MANIFEST.replace("\"meta/icon.png\"", "\"../icon.png\"")).hasProblem(ProblemCode.FIELD_VALUE));
        Assertions.assertTrue(parseInvalid(VALID_MANIFEST.replace("\"ko\": \"예제\"", "\"Korean\": \"예제\"")).hasProblem(ProblemCode.FIELD_VALUE));
    }

    @ParameterizedTest
    @ValueSource(strings = {"file:///C:/Windows/System32/calc.exe", "ms-settings:", "C:/a.exe", "example.org", "https://example.com@other.net"})
    void parse_should_reject_a_website_that_is_no_web_address(@NotNull String website) {
        ValidationResult result = parseInvalid(VALID_MANIFEST.replace("https://example.org", website));

        Assertions.assertEquals(List.of("website"), result.getProblems().stream().map(ValidationProblem::getSubject).toList());
        Assertions.assertTrue(result.hasProblem(ProblemCode.FIELD_VALUE), result.describe());
    }

    @Test
    void parse_should_reject_a_website_that_is_no_web_address() {
        for (String website : List.of("example.org", "file:///C:/secret.txt", "ftp://example.org", "https://example.org@other.net", "https://", "a b")) {
            ValidationResult result = parseInvalid(VALID_MANIFEST.replace("https://example.org", website));

            Assertions.assertEquals(List.of("website"), result.getProblems().stream().map(ValidationProblem::getSubject).toList(), website);
            Assertions.assertTrue(result.hasProblem(ProblemCode.FIELD_VALUE), website);
        }
    }

    @Test
    void parse_should_reject_invalid_localized_message() {
        ValidationResult result = parseInvalid(VALID_MANIFEST.replace("\"message\": {\"en\": \"Choose the game folder.\", \"ko\": \"게임 폴더를 선택하세요.\"}",
                                                                      "\"message\": \"Choose the game folder.\""));

        Assertions.assertEquals(List.of("settings[0].message"), result.getProblems().stream().map(ValidationProblem::getSubject).toList());
        Assertions.assertTrue(result.hasProblem(ProblemCode.FIELD_TYPE));
    }

    @Test
    void parse_should_reject_invalid_detect_and_shared_fields_of_a_directory_setting() {
        ValidationResult badShared = parseInvalid(VALID_MANIFEST.replace("\"shared\": \"example-game\"", "\"shared\": \"Example Game\""));
        ValidationResult badEntry = parseInvalid(VALID_MANIFEST.replace("\"uninstallEntries\": [\"Example Game\"]",
                                                                        "\"uninstallEntries\": [\"Game & del\"]"));
        ValidationResult badFolder = parseInvalid(VALID_MANIFEST.replace("\"programFolders\": [\"Example Game\"]",
                                                                         "\"programFolders\": [\"../Game\"]"));
        ValidationResult sameShared = parseInvalid(VALID_MANIFEST.replace("\"label\": {\"en\": \"Data\"}",
                                                                          "\"label\": {\"en\": \"Data\"}, \"shared\": \"example-game\""));

        Assertions.assertEquals(List.of("settings[0].shared"), badShared.getProblems().stream().map(ValidationProblem::getSubject).toList());
        Assertions.assertEquals(List.of("settings[0].detect.uninstallEntries"), badEntry.getProblems().stream().map(ValidationProblem::getSubject).toList());
        Assertions.assertEquals(List.of("settings[0].detect.programFolders"), badFolder.getProblems().stream().map(ValidationProblem::getSubject).toList());
        Assertions.assertEquals(List.of("settings[1].shared"), sameShared.getProblems().stream().map(ValidationProblem::getSubject).toList());
        Assertions.assertTrue(sameShared.hasProblem(ProblemCode.SETTING_DUPLICATE), sameShared.describe());
    }

    @Test
    void parse_should_read_the_tools_in_listed_order() throws ManifestException {
        ModManifest manifest = ModManifestReader.parse(createManifestWithTools("""
                                                                               [{"id": "script", "entry": "org.example.Script",
                                                                                 "description": {"en": "Runs a script."}},
                                                                                {"id": "map-check", "entry": "org.example.MapCheck"}]
                                                                               """, EngineVersion.CURRENT).getBytes(StandardCharsets.UTF_8));
        ModToolEntry script = manifest.findTool("script");
        ModToolEntry mapCheck = manifest.findTool("map-check");

        Assertions.assertEquals(List.of("script", "map-check"), manifest.getTools().stream().map(ModToolEntry::getId).toList());
        Assertions.assertNotNull(script);
        Assertions.assertEquals("org.example.Script", script.getEntry());
        Assertions.assertNotNull(script.findDescription());
        Assertions.assertEquals("Runs a script.", script.findDescription().get("en"));
        Assertions.assertNotNull(mapCheck);
        Assertions.assertEquals("org.example.MapCheck", mapCheck.getEntry());
        Assertions.assertNull(mapCheck.findDescription());
        Assertions.assertNull(manifest.findTool("missing"));
        Assertions.assertEquals(List.of(), ModManifestReader.parse(VALID_MANIFEST.getBytes(StandardCharsets.UTF_8)).getTools());
    }

    @Test
    void parse_should_reject_invalid_tools() {
        Assertions.assertEquals(List.of("tools"), listToolSubjects("{\"id\": \"script\"}"));
        Assertions.assertEquals(List.of("tools[0]"), listToolSubjects("[\"script\"]"));
        Assertions.assertEquals(List.of("tools[0].id", "tools[0].entry"), listToolSubjects("[{\"description\": {\"en\": \"Runs a script.\"}}]"));
        Assertions.assertEquals(List.of("tools[0].entry"), listToolSubjects("[{\"id\": \"script\"}]"));
        Assertions.assertEquals(List.of("tools[0].entry"), listToolSubjects("[{\"id\": \"script\", \"entry\": \"org/example/Script\"}]"));
        Assertions.assertEquals(List.of("tools[0].id"), listToolSubjects("[{\"id\": \"Script Tool\", \"entry\": \"org.example.Script\"}]"));
        Assertions.assertEquals(List.of("tools[1].id"),
                                listToolSubjects("[{\"id\": \"script\", \"entry\": \"org.example.A\"}, {\"id\": \"script\", \"entry\": \"org.example.B\"}]"));
    }

    @Test
    void parse_should_not_read_the_tools_of_a_mod_for_an_unsupported_engine_version() throws ManifestException {
        EngineVersion unsupported = EngineVersion.parse("0.1");

        for (String tools : List.of("[{\"id\": \"script\"}]", "[{\"id\": \"script\", \"main\": \"org.example.Script\"}]", "5")) {
            ModManifest manifest = ModManifestReader.parse(createManifestWithTools(tools, unsupported).getBytes(StandardCharsets.UTF_8));

            Assertions.assertEquals(List.of(), manifest.getTools(), tools);
            Assertions.assertTrue(manifest.checkEngine(EngineVersion.CURRENT).hasProblem(ProblemCode.ENGINE_UNSUPPORTED), tools);
        }
    }

    @Test
    void parse_should_read_the_required_mods_in_listed_order() throws ManifestException {
        ModManifest manifest = ModManifestReader.parse(createManifestWithRequirements("""
                                                                                      [{"id": "base-game", "version": "0.3.1"},
                                                                                       {"id": "maps", "version": "1.0.0"}]
                                                                                      """).getBytes(StandardCharsets.UTF_8));
        List<ModRequirement> requirements = manifest.getRequirements();

        Assertions.assertEquals(List.of("base-game 0.3.1", "maps 1.0.0"), requirements.stream().map(ModRequirement::toString).toList());
        Assertions.assertEquals(List.of(), ModManifestReader.parse(VALID_MANIFEST.getBytes(StandardCharsets.UTF_8)).getRequirements());
    }

    @Test
    void parse_should_reject_invalid_required_mods() {
        Assertions.assertEquals(List.of("requires"), listRequirementSubjects("{\"id\": \"base\"}"));
        Assertions.assertEquals(List.of("requires[0].version"), listRequirementSubjects("[{\"id\": \"base\"}]"));
        Assertions.assertEquals(List.of("requires[0].version"), listRequirementSubjects("[{\"id\": \"base\", \"version\": \"1.0\"}]"));
        Assertions.assertEquals(List.of("requires[0].id"), listRequirementSubjects("[{\"id\": \"Base Game\", \"version\": \"1.0.0\"}]"));
        Assertions.assertEquals(List.of("requires[0].id"), listRequirementSubjects("[{\"id\": \"example-mod\", \"version\": \"1.0.0\"}]"));
        Assertions.assertEquals(List.of("requires[1].id"), listRequirementSubjects("[{\"id\": \"base\", \"version\": \"1.0.0\"}, " +
                                                                                   "{\"id\": \"base\", \"version\": \"1.1.0\"}]"));
    }

    @Test
    void is_satisfied_by_should_follow_the_engine_version_rule() {
        ModRequirement unstable = new ModRequirement("base", SemanticVersion.parse("0.3.1"));
        ModRequirement stable = new ModRequirement("base", SemanticVersion.parse("1.2.0"));

        Assertions.assertTrue(unstable.isSatisfiedBy(SemanticVersion.parse("0.3.1")));
        Assertions.assertTrue(unstable.isSatisfiedBy(SemanticVersion.parse("0.3.4")));
        Assertions.assertFalse(unstable.isSatisfiedBy(SemanticVersion.parse("0.3.0")));
        Assertions.assertFalse(unstable.isSatisfiedBy(SemanticVersion.parse("0.4.0")));
        Assertions.assertTrue(stable.isSatisfiedBy(SemanticVersion.parse("1.5.0")));
        Assertions.assertFalse(stable.isSatisfiedBy(SemanticVersion.parse("1.1.9")));
        Assertions.assertFalse(stable.isSatisfiedBy(SemanticVersion.parse("2.0.0")));
    }

    @Test
    void parse_should_read_the_folders_in_listed_order() throws ManifestException {
        String declared = """
                          [{"id": "maps", "path": "maps", "label": {"en": "Open maps folder", "ko": "맵 폴더 열기"}},
                           {"id": "autoReplays", "path": "./replays//auto/", "label": {"en": "Open replays folder"}}]
                          """;
        ModManifest manifest = ModManifestReader.parse(createManifestWithFolders(declared).getBytes(StandardCharsets.UTF_8));
        List<ModFolder> folders = manifest.getFolders();

        Assertions.assertEquals(List.of("maps", "autoReplays"), folders.stream().map(ModFolder::getId).toList());
        Assertions.assertEquals(List.of("maps", "replays/auto"), folders.stream().map(ModFolder::getPath).toList());
        Assertions.assertEquals("맵 폴더 열기", folders.get(0).getLabel().get("ko"));
        Assertions.assertEquals("Open replays folder", folders.get(1).getLabel().get("ko"));
        Assertions.assertEquals(List.of(), ModManifestReader.parse(VALID_MANIFEST.getBytes(StandardCharsets.UTF_8)).getFolders());
    }

    @Test
    void parse_should_reject_folder_paths_outside_the_storage_folder() {
        Assertions.assertEquals(List.of("folders[0].path"), listFolderSubjects("[" + createFolder("maps", "") + "]"));
        Assertions.assertEquals(List.of("folders[0].path"), listFolderSubjects("[" + createFolder("maps", "./") + "]"));
        Assertions.assertEquals(List.of("folders[0].path"), listFolderSubjects("[" + createFolder("maps", "/maps") + "]"));
        Assertions.assertEquals(List.of("folders[0].path"), listFolderSubjects("[" + createFolder("maps", "C:/maps") + "]"));
        Assertions.assertEquals(List.of("folders[0].path"), listFolderSubjects("[" + createFolder("maps", "C:maps") + "]"));
        Assertions.assertEquals(List.of("folders[0].path"), listFolderSubjects("[" + createFolder("maps", "\\\\\\\\server\\\\maps") + "]"));
        Assertions.assertEquals(List.of("folders[0].path"), listFolderSubjects("[" + createFolder("maps", "..") + "]"));
        Assertions.assertEquals(List.of("folders[0].path"), listFolderSubjects("[" + createFolder("maps", "maps/../../other") + "]"));
        Assertions.assertEquals(List.of("folders[0].path"), listFolderSubjects("[" + createFolder("maps", " maps") + "]"));
    }

    @Test
    void parse_should_reject_invalid_folders() {
        Assertions.assertEquals(List.of("folders"), listFolderSubjects("{\"id\": \"maps\"}"));
        Assertions.assertEquals(List.of("folders[0]"), listFolderSubjects("[\"maps\"]"));
        Assertions.assertEquals(List.of("folders[0].path", "folders[0].label"), listFolderSubjects("[{\"id\": \"maps\"}]"));
        Assertions.assertEquals(List.of("folders[0].id"), listFolderSubjects("[" + createFolder("1maps", "maps") + "]"));
        Assertions.assertEquals(List.of("folders[0].id"), listFolderSubjects("[" + createFolder("my maps", "maps") + "]"));
        Assertions.assertEquals(List.of("folders[1].id"),
                                listFolderSubjects("[" + createFolder("maps", "maps") + ", " + createFolder("maps", "other") + "]"));
        Assertions.assertEquals(List.of("folders[0].label.en"),
                                listFolderSubjects("[{\"id\": \"maps\", \"path\": \"maps\", \"label\": {\"en\": \" \"}}]"));
    }

    @Test
    void parse_should_give_the_engine_settings_the_defaults_of_the_manifest_without_saving_them() throws ManifestException, SettingValuesException {
        String defaults = "{\"gameFrameLimit\": 300, \"menuFrameLimit\": 100, \"vsync\": \"off\"}";
        ModManifest manifest = ModManifestReader.parse(createManifestWithEngineDefaults(defaults).getBytes(StandardCharsets.UTF_8));
        SettingValues values = SettingValues.ofDefaults(manifest.getEngineSettings());
        SettingDefinition<Integer> runLimit = manifest.getRunSettings().findDefinition(EngineSettings.GAME_FRAME_LIMIT);

        Assertions.assertEquals(300, values.get(EngineSettings.GAME_FRAME_LIMIT));
        Assertions.assertEquals(100, values.get(EngineSettings.MENU_FRAME_LIMIT));
        Assertions.assertEquals(VsyncMode.OFF, values.get(EngineSettings.VSYNC));
        Assertions.assertEquals(EngineSettings.SCHEMA.getDefinitions().stream().map(SettingDefinition::getName).toList(),
                                manifest.getEngineSettings().getDefinitions().stream().map(SettingDefinition::getName).toList());
        Assertions.assertNotNull(runLimit);
        Assertions.assertEquals(300, runLimit.findDefaultValue(), "the launcher's form and the runtime read the mod's default");
        Assertions.assertEquals(Map.of(), values.toSavedValues(), "a value equal to its default is not saved");

        values.set(EngineSettings.GAME_FRAME_LIMIT, 0);

        Assertions.assertEquals(Map.of("gameFrameLimit", 0L), values.toSavedValues());
        Assertions.assertEquals(EngineSettings.SCHEMA, ModManifestReader.parse(VALID_MANIFEST.getBytes(StandardCharsets.UTF_8)).getEngineSettings());
    }

    @Test
    void parse_should_reject_engine_defaults_of_unknown_settings_and_values_that_fail_their_checks() {
        String defaults = "{\"frameRate\": 60, \"gameFrameLimit\": 5000, \"vsync\": \"sometimes\", \"uiScale\": \"big\"}";
        List<String> subjects = parseInvalid(createManifestWithEngineDefaults(defaults)).getProblems().stream()
                                                                                        .map(ValidationProblem::getSubject).toList();

        Assertions.assertEquals(List.of("engineDefaults.frameRate", "engineDefaults.gameFrameLimit",
                                        "engineDefaults.vsync", "engineDefaults.uiScale"),
                                subjects);
        Assertions.assertTrue(parseInvalid(createManifestWithEngineDefaults("[]")).hasProblem(ProblemCode.FIELD_TYPE));
    }

    @Test
    void parse_should_read_the_engine_settings_the_launcher_shows_in_listed_order() throws ManifestException {
        String shownWithDefaults = "[\"musicVolume\", \"uiScale\"],\n  \"engineDefaults\": {\"musicVolume\": 70}";
        ModManifest manifest = ModManifestReader.parse(createManifestWithEngineSettings(shownWithDefaults).getBytes(StandardCharsets.UTF_8));
        ModManifest plain = ModManifestReader.parse(VALID_MANIFEST.getBytes(StandardCharsets.UTF_8));
        SettingDefinition<Integer> music = manifest.getLauncherSettings().findDefinition(EngineSettings.MUSIC_VOLUME);

        Assertions.assertEquals(List.of("musicVolume", "uiScale"), listNames(manifest.getShownEngineSettings()));
        Assertions.assertEquals(List.of("gameFolder", "dataDirectory", "locale", "musicVolume", "uiScale"),
                                listNames(manifest.getLauncherSettings()));
        Assertions.assertNotNull(music);
        Assertions.assertEquals(70, music.findDefaultValue(), "a shown engine setting has the mod's default");
        Assertions.assertEquals(listNames(manifest.getSettings().merge(EngineSettings.SCHEMA)), listNames(manifest.getRunSettings()),
                                "the runtime still has every engine setting");
        Assertions.assertEquals(List.of(), listNames(plain.getShownEngineSettings()), "a manifest shows no engine setting by default");
        Assertions.assertEquals(listNames(plain.getSettings()), listNames(plain.getLauncherSettings()));
    }

    @Test
    void parse_should_reject_unknown_and_repeated_engine_settings() {
        List<ValidationProblem> problems = parseInvalid(createManifestWithEngineSettings("[\"frameRate\", \"vsync\", \"vsync\"]")).getProblems();

        Assertions.assertEquals(List.of("engineSettings[0]", "engineSettings[2]"), problems.stream().map(ValidationProblem::getSubject).toList());
        Assertions.assertEquals(List.of(ProblemCode.SETTING_INVALID, ProblemCode.SETTING_DUPLICATE),
                                problems.stream().map(ValidationProblem::getCode).toList());
        Assertions.assertTrue(parseInvalid(createManifestWithEngineSettings("\"vsync\"")).hasProblem(ProblemCode.FIELD_TYPE));
    }

    @Test
    void check_engine_should_reject_another_major_and_another_minor_version_at_major_zero() throws ManifestException {
        ModManifest higherMinor = ModManifestReader.parse(VALID_MANIFEST.replace("\"engine\": \"0.1\"", "\"engine\": \"0.2\"")
                                                                        .getBytes(StandardCharsets.UTF_8));
        ModManifest otherMajor = ModManifestReader.parse(VALID_MANIFEST.replace("\"engine\": \"0.1\"", "\"engine\": \"1.0\"")
                                                                       .getBytes(StandardCharsets.UTF_8));

        Assertions.assertTrue(higherMinor.checkEngine(EngineVersion.parse("0.1")).hasProblem(ProblemCode.ENGINE_UNSUPPORTED));
        Assertions.assertTrue(higherMinor.checkEngine(EngineVersion.parse("0.3")).hasProblem(ProblemCode.ENGINE_UNSUPPORTED));
        Assertions.assertTrue(higherMinor.checkEngine(EngineVersion.parse("0.2")).isValid());
        Assertions.assertTrue(otherMajor.checkEngine(EngineVersion.parse("0.9")).hasProblem(ProblemCode.ENGINE_UNSUPPORTED));
    }

    @Test
    void read_should_return_the_manifest_and_the_named_images(@TempDir @NotNull Path directory) throws IOException, ManifestException {
        Path jar = directory.resolve("example.jar");

        TestJarUtils.write(jar, createEntries(true, true));

        ModArchive archive = ModManifestReader.read(jar);

        Assertions.assertEquals("example-mod", archive.getManifest().getId());
        Assertions.assertArrayEquals(TestJarUtils.PNG_CONTENTS, archive.findImage(ICON_ENTRY));
        Assertions.assertArrayEquals(TestJarUtils.PNG_CONTENTS, archive.findImage(SCREENSHOT_ENTRY));
        Assertions.assertNull(archive.findImage("meta/banner.png"));
    }

    @Test
    void read_should_leave_an_opened_jar_open(@TempDir @NotNull Path directory) throws IOException, ManifestException {
        Path path = directory.resolve("example.jar");

        TestJarUtils.write(path, createEntries(true, true));

        try (ModJar jar = ModJar.open(path)) {
            ModArchive archive = ModManifestReader.read(jar);

            Assertions.assertEquals(path, archive.getPath());
            Assertions.assertEquals("example-mod", archive.getManifest().getId());

            try (InputStream icon = jar.openEntry(ICON_ENTRY)) {
                Assertions.assertArrayEquals(TestJarUtils.PNG_CONTENTS, icon.readAllBytes());
            }
        }
    }

    @Test
    void read_should_reject_missing_and_non_png_images(@TempDir @NotNull Path directory) throws IOException {
        Path jar = directory.resolve("example.jar");
        Map<String, byte[]> entries = createEntries(false, true);

        entries.put(SCREENSHOT_ENTRY, "not an image".getBytes(StandardCharsets.UTF_8));
        TestJarUtils.write(jar, entries);

        ValidationResult result = Assertions.assertThrows(ManifestException.class, () -> ModManifestReader.read(jar)).getResult();

        Assertions.assertEquals(List.of(ICON_ENTRY, SCREENSHOT_ENTRY), result.getProblems().stream().map(ValidationProblem::getSubject).toList());
        Assertions.assertTrue(result.getProblems().stream().allMatch(problem -> problem.getCode() == ProblemCode.IMAGE_MISSING));
    }

    @Test
    void read_should_reject_a_jar_without_manifest_and_a_file_that_is_not_a_jar(@TempDir @NotNull Path directory) throws IOException {
        Path withoutManifest = directory.resolve("empty.jar");
        Path notJar = directory.resolve("text.jar");

        TestJarUtils.write(withoutManifest, Map.of(ICON_ENTRY, TestJarUtils.PNG_CONTENTS));
        Files.writeString(notJar, "not a zip file");

        Assertions.assertTrue(Assertions.assertThrows(ManifestException.class, () -> ModManifestReader.read(withoutManifest))
                                        .getResult().hasProblem(ProblemCode.MANIFEST_MISSING));
        Assertions.assertTrue(Assertions.assertThrows(ManifestException.class, () -> ModManifestReader.read(notJar))
                                        .getResult().hasProblem(ProblemCode.ARCHIVE_UNREADABLE));
    }

    @Test
    void parse_should_read_no_notices_when_the_field_is_absent() throws ManifestException {
        Assertions.assertEquals(List.of(), ModManifestReader.parse(VALID_MANIFEST.getBytes(StandardCharsets.UTF_8)).getNotices());
    }

    @Test
    void parse_should_read_an_english_only_notice_for_every_language() throws ManifestException {
        String manifest = createManifestWithNotices("[{\"en\": \"Art: Example Artist, CC BY 4.0.\"}]");
        List<LocalizedText> notices = ModManifestReader.parse(manifest.getBytes(StandardCharsets.UTF_8)).getNotices();

        Assertions.assertEquals(1, notices.size());
        Assertions.assertEquals("Art: Example Artist, CC BY 4.0.", notices.getFirst().get("en"));
        Assertions.assertEquals("Art: Example Artist, CC BY 4.0.", notices.getFirst().get("ko"));
    }

    @Test
    void parse_should_read_english_and_korean_notices_in_listed_order() throws ManifestException {
        String manifest = createManifestWithNotices("""
                                                    [{"en": "Example Game is a trademark of Example Company.", "ko": "Example Game은 Example Company의 상표입니다."},
                                                       {"en": "Music: Example Band.", "ko": "음악: Example Band."}]""");
        List<LocalizedText> notices = ModManifestReader.parse(manifest.getBytes(StandardCharsets.UTF_8)).getNotices();

        Assertions.assertEquals(2, notices.size());
        Assertions.assertEquals("Example Game is a trademark of Example Company.", notices.get(0).get("en"));
        Assertions.assertEquals("Example Game은 Example Company의 상표입니다.", notices.get(0).get("ko"));
        Assertions.assertEquals("음악: Example Band.", notices.get(1).get("ko-KR"));
    }

    @Test
    void parse_should_reject_malformed_notices() {
        Assertions.assertTrue(parseInvalid(createManifestWithNotices("\"Example Game is a trademark.\"")).hasProblem(ProblemCode.FIELD_TYPE));
        Assertions.assertEquals(List.of("notices"), listNoticeSubjects("\"Example Game is a trademark.\""));
        Assertions.assertEquals(List.of("notices[1]"), listNoticeSubjects("[{\"en\": \"Fine.\"}, \"Not localized.\"]"));
        Assertions.assertEquals(List.of("notices[0]", "notices[1]"), listNoticeSubjects("[{}, null]"));
        Assertions.assertEquals(List.of("notices[0].en"), listNoticeSubjects("[{\"en\": \" \"}]"));
        Assertions.assertEquals(List.of("notices[0].English"), listNoticeSubjects("[{\"English\": \"Text.\"}]"));
    }
}
