package org.fogofwarlabs.sc4j.launcher.catalog;

import org.fogofwarlabs.sc4j.base.version.Sc4jVersion;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.install.records.InstallationRecords;
import org.fogofwarlabs.sc4j.launcher.i18n.LauncherTexts;
import org.fogofwarlabs.sc4j.launcher.i18n.UiLanguage;
import org.fogofwarlabs.sc4j.launcher.testmod.ClosedMod;
import org.fogofwarlabs.sc4j.launcher.testmod.CodeModUtils;
import org.fogofwarlabs.sc4j.launcher.testmod.DependentMod;
import org.fogofwarlabs.sc4j.launcher.testmod.OpenMod;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesFile;
import org.fogofwarlabs.sc4j.manifest.test.TestJarUtils;
import org.fogofwarlabs.sc4j.manifest.validation.ProblemCode;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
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
 * Tests {@link ModCatalog}: the status and issues of each mod jar of an install, of its required mods, of its saved settings and of its code.
 */
final class ModCatalogTest {
    private static final @NotNull String MANIFEST = """
                                                    {
                                                      "format": 1,
                                                      "id": "%s",
                                                      "name": {"en": "Example", "ko": "예제"},
                                                      "version": "1.0.0",
                                                      "engine": "%s",
                                                      "entry": "org.example.ExampleMod",
                                                      "images": {"icon": "meta/icon.png"},
                                                      "settings": [
                                                        {"key": "folder", "type": "directory", "required": true, "label": {"en": "Folder"}}
                                                      ]
                                                    }
                                                    """;
    private static final @NotNull String LOCALE_MANIFEST = """
                                                           {
                                                             "format": 1,
                                                             "id": "texts",
                                                             "name": {"en": "Texts"},
                                                             "version": "1.0.0",
                                                             "engine": "%s",
                                                             "entry": "org.example.ExampleMod",
                                                             "settings": [
                                                               {"key": "locale", "type": "choice", "required": true, "label": {"en": "Text language"},
                                                                "options": ["enUS", "koKR"], "localeDefault": true}
                                                             ]
                                                           }
                                                           """.formatted(EngineVersion.CURRENT);
    private static final @NotNull String REQUIRING_MANIFEST = """
                                                              {
                                                                "format": 1,
                                                                "id": "%s",
                                                                "name": {"en": "Example"},
                                                                "version": "%s",
                                                                "engine": "%s",
                                                                "entry": "org.example.ExampleMod",
                                                                "requires": [%s]
                                                              }
                                                              """;

    @Test
    void scan_should_report_a_valid_jar_with_valid_settings_as_ready(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = InstallLayout.of(directory);

        writeMod(install, "example.jar", MANIFEST.formatted("example", EngineVersion.CURRENT), true);
        new SettingValuesFile(install.getModLayout("example").getSettingsFile()).write(Map.of("folder", directory.toString()));

        ModEntry entry = ModCatalog.scan(install, InstallationRecords.NONE, Locale.ENGLISH).getEntries().getFirst();

        Assertions.assertEquals(ModStatus.READY, entry.getStatus());
        Assertions.assertEquals(List.of(), entry.getIssues());
        Assertions.assertNotNull(entry.findArchive());
        Assertions.assertEquals("example.jar", entry.getJarName());
    }

    @Test
    void scan_should_report_missing_settings_as_a_warning(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = InstallLayout.of(directory);

        writeMod(install, "example.jar", MANIFEST.formatted("example", EngineVersion.CURRENT), true);

        ModEntry entry = ModCatalog.scan(install, InstallationRecords.NONE, Locale.ENGLISH).getEntries().getFirst();

        Assertions.assertEquals(ModStatus.WARNING, entry.getStatus());
        Assertions.assertTrue(entry.getStatus().isStartable());
        Assertions.assertEquals(ProblemCode.VALUE_REQUIRED, ((SettingsIssue) entry.getIssues().getFirst()).getProblem().getCode());
    }

    @Test
    void scan_should_check_only_the_settings_the_launcher_form_shows(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = InstallLayout.of(directory);
        String showing = MANIFEST.formatted("showing", EngineVersion.CURRENT)
                                 .replace("\"settings\": [", "\"engineSettings\": [\"uiScale\"], \"settings\": [");
        Map<String, Object> savedValues = Map.of("folder", directory.toString(), "uiScale", 5000L, "musicVolume", 5000L);

        writeMod(install, "hiding.jar", MANIFEST.formatted("hiding", EngineVersion.CURRENT), true);
        writeMod(install, "showing.jar", showing, true);
        new SettingValuesFile(install.getModLayout("hiding").getSettingsFile()).write(savedValues);
        new SettingValuesFile(install.getModLayout("showing").getSettingsFile()).write(savedValues);

        ModCatalog catalog = ModCatalog.scan(install, InstallationRecords.NONE, Locale.ENGLISH);
        ModEntry hidingEntry = catalog.findByJarName("hiding.jar");
        ModEntry showingEntry = catalog.findByJarName("showing.jar");

        Assertions.assertNotNull(hidingEntry);
        Assertions.assertNotNull(showingEntry);
        Assertions.assertEquals(ModStatus.READY, hidingEntry.getStatus(), "an engine setting the form does not show is not checked");
        Assertions.assertEquals(ModStatus.WARNING, showingEntry.getStatus());
        Assertions.assertEquals(List.of("uiScale"),
                                showingEntry.getIssues().stream().map(issue -> ((SettingsIssue) issue).getProblem().getSubject()).toList());
    }

    @Test
    void scan_should_check_a_locale_choice_setting_for_the_display_language(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = InstallLayout.of(directory);

        writeMod(install, "texts.jar", LOCALE_MANIFEST, false);

        ModEntry korean = ModCatalog.scan(install, InstallationRecords.NONE, Locale.KOREA).getEntries().getFirst();
        ModEntry japanese = ModCatalog.scan(install, InstallationRecords.NONE, Locale.JAPAN).getEntries().getFirst();

        Assertions.assertEquals(ModStatus.READY, korean.getStatus(), "the option of the display language is the default");
        Assertions.assertEquals(ModStatus.WARNING, japanese.getStatus(), "no option names the display language and none is declared");
        Assertions.assertEquals(ProblemCode.VALUE_REQUIRED, ((SettingsIssue) japanese.getIssues().getFirst()).getProblem().getCode());
    }

    @Test
    void scan_should_report_a_broken_manifest_as_an_error(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = InstallLayout.of(directory);

        writeMod(install, "broken.jar", "{\"format\": 1, \"id\": ", true);

        ModEntry entry = ModCatalog.scan(install, InstallationRecords.NONE, Locale.ENGLISH).getEntries().getFirst();

        Assertions.assertEquals(ModStatus.ERROR, entry.getStatus());
        Assertions.assertFalse(entry.getStatus().isStartable());
        Assertions.assertNull(entry.findArchive());
        Assertions.assertEquals(ProblemCode.MANIFEST_SYNTAX, ((ManifestIssue) entry.getIssues().getFirst()).getProblem().getCode());
    }

    @Test
    void scan_should_report_an_unsupported_engine_version_as_an_error(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = InstallLayout.of(directory);

        writeMod(install, "future.jar", MANIFEST.formatted("future", "1.0"), true);

        ModEntry entry = ModCatalog.scan(install, InstallationRecords.NONE, Locale.ENGLISH).getEntries().getFirst();

        Assertions.assertEquals(ModStatus.ERROR, entry.getStatus());
        Assertions.assertNotNull(entry.findManifest());
        Assertions.assertEquals(ProblemCode.ENGINE_UNSUPPORTED, ((ManifestIssue) entry.getIssues().getFirst()).getProblem().getCode());
    }

    @Test
    void scan_should_report_a_missing_image_as_an_error(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = InstallLayout.of(directory);

        writeMod(install, "no-icon.jar", MANIFEST.formatted("no-icon", EngineVersion.CURRENT), false);

        ModEntry entry = ModCatalog.scan(install, InstallationRecords.NONE, Locale.ENGLISH).getEntries().getFirst();

        Assertions.assertEquals(ModStatus.ERROR, entry.getStatus());
        Assertions.assertEquals(ProblemCode.IMAGE_MISSING, ((ManifestIssue) entry.getIssues().getFirst()).getProblem().getCode());
    }

    @Test
    void scan_should_list_every_jar_of_a_duplicate_id_as_an_error_naming_the_other_jars(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = InstallLayout.of(directory);

        writeMod(install, "first.jar", MANIFEST.formatted("same", EngineVersion.CURRENT), true);
        writeMod(install, "second.jar", MANIFEST.formatted("same", EngineVersion.CURRENT), true);
        writeMod(install, "other.jar", MANIFEST.formatted("other", EngineVersion.CURRENT), true);

        ModCatalog catalog = ModCatalog.scan(install, InstallationRecords.NONE, Locale.ENGLISH);
        ModEntry first = catalog.findByJarName("first.jar");
        ModEntry second = catalog.findByJarName("second.jar");
        ModEntry other = catalog.findByJarName("other.jar");

        Assertions.assertNotNull(first);
        Assertions.assertNotNull(second);
        Assertions.assertNotNull(other);
        Assertions.assertEquals(3, catalog.getEntries().size());
        Assertions.assertEquals(2, catalog.countStatus(ModStatus.ERROR));
        Assertions.assertEquals(List.of("second.jar"), ((IdConflictIssue) first.getIssues().getFirst()).getOtherJarNames());
        Assertions.assertEquals(List.of("first.jar"), ((IdConflictIssue) second.getIssues().getFirst()).getOtherJarNames());
        Assertions.assertEquals("id.conflict (same): first.jar and second.jar declare the same id", first.getIssues().getFirst().describeDetail());
        Assertions.assertEquals(ModStatus.WARNING, other.getStatus());
    }

    @Test
    void scan_should_report_a_required_mod_that_is_missing_duplicated_or_too_old_as_an_error(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = InstallLayout.of(directory);

        writeMod(install, "base.jar", REQUIRING_MANIFEST.formatted("base", "1.2.0", EngineVersion.CURRENT, ""), false);
        writeMod(install, "twin-a.jar", REQUIRING_MANIFEST.formatted("twin", "1.0.0", EngineVersion.CURRENT, ""), false);
        writeMod(install, "twin-b.jar", REQUIRING_MANIFEST.formatted("twin", "1.0.0", EngineVersion.CURRENT, ""), false);
        writeMod(install, "fitting.jar",
                 REQUIRING_MANIFEST.formatted("fitting", "1.0.0", EngineVersion.CURRENT, "{\"id\": \"base\", \"version\": \"1.1.0\"}"), false);
        writeMod(install, "missing.jar",
                 REQUIRING_MANIFEST.formatted("missing", "1.0.0", EngineVersion.CURRENT, "{\"id\": \"absent\", \"version\": \"1.0.0\"}"), false);
        writeMod(install, "duplicate.jar",
                 REQUIRING_MANIFEST.formatted("duplicate", "1.0.0", EngineVersion.CURRENT, "{\"id\": \"twin\", \"version\": \"1.0.0\"}"), false);
        writeMod(install, "newer.jar",
                 REQUIRING_MANIFEST.formatted("newer", "1.0.0", EngineVersion.CURRENT, "{\"id\": \"base\", \"version\": \"2.0.0\"}"), false);

        ModCatalog catalog = ModCatalog.scan(install, InstallationRecords.NONE, Locale.ENGLISH);
        ModEntry fitting = catalog.findByJarName("fitting.jar");
        RequirementIssue missing = findRequirementIssue(catalog, "missing.jar");
        RequirementIssue duplicate = findRequirementIssue(catalog, "duplicate.jar");
        RequirementIssue newer = findRequirementIssue(catalog, "newer.jar");

        Assertions.assertNotNull(fitting);
        Assertions.assertEquals(ModStatus.READY, fitting.getStatus(), "an installed version that satisfies the requirement");
        Assertions.assertEquals(RequirementIssue.Reason.MISSING, missing.getReason());
        Assertions.assertEquals("absent", missing.getRequirement().getId());
        Assertions.assertEquals("requires.missing: absent 1.0.0 is not installed", missing.describeDetail());
        Assertions.assertEquals(RequirementIssue.Reason.DUPLICATE, duplicate.getReason());
        Assertions.assertEquals(RequirementIssue.Reason.VERSION, newer.getReason());
        Assertions.assertEquals("1.2.0", String.valueOf(newer.findInstalledVersion()));
        Assertions.assertEquals("Needs mod base 2.0.0; 1.2.0 is installed.", newer.describe(LauncherTexts.of(UiLanguage.ENGLISH)));
    }

    @Test
    void scan_should_return_an_empty_list_without_a_mods_folder(@TempDir @NotNull Path directory) throws IOException {
        Assertions.assertEquals(List.of(), ModCatalog.scan(InstallLayout.of(directory), InstallationRecords.NONE, Locale.ENGLISH).getEntries());
    }

    @Test
    void check_code_should_report_closed_code_as_an_error(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = InstallLayout.of(directory);
        LauncherTexts texts = LauncherTexts.of(UiLanguage.ENGLISH);

        CodeModUtils.writeRuntime(install);
        CodeModUtils.writeMod(install, "open", OpenMod.class);
        CodeModUtils.writeMod(install, "closed", ClosedMod.class);
        CodeModUtils.writeMod(install.getModsDirectory().resolve("dependent.jar"), "dependent", "{\"id\": \"open\", \"version\": \"1.0.0\"}",
                              DependentMod.class);

        ModCatalog catalog = ModCatalog.scan(install, InstallationRecords.NONE, Locale.ENGLISH).checkCode(new ModCodeChecker(install));
        CodeIssue closed = findCodeIssue(catalog, "closed.jar");

        Assertions.assertEquals(ModStatus.READY, Objects.requireNonNull(catalog.findByJarName("open.jar")).getStatus());
        Assertions.assertEquals(ModStatus.READY, Objects.requireNonNull(catalog.findByJarName("dependent.jar")).getStatus());
        Assertions.assertEquals(texts.get("issue.code.refused"), closed.describe(texts));
        Assertions.assertTrue(closed.describeDetail().contains("java.nio.file"), closed.describeDetail());
    }

    @Test
    void check_code_should_return_the_same_catalog_if_every_mod_passed(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = InstallLayout.of(directory);

        CodeModUtils.writeRuntime(install);
        CodeModUtils.writeMod(install, "open", OpenMod.class);

        ModCatalog scanned = ModCatalog.scan(install, InstallationRecords.NONE, Locale.ENGLISH);

        Assertions.assertSame(scanned, scanned.checkCode(new ModCodeChecker(install)));
    }

    @Test
    void check_code_should_report_a_mod_of_another_engine_version_as_an_error(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = InstallLayout.of(directory);
        LauncherTexts texts = LauncherTexts.of(UiLanguage.ENGLISH);

        CodeModUtils.writeRuntime(install, Sc4jVersion.class);
        CodeModUtils.writeMod(install, "open", OpenMod.class);

        ModCatalog catalog = ModCatalog.scan(install, InstallationRecords.NONE, Locale.ENGLISH).checkCode(new ModCodeChecker(install));

        Assertions.assertEquals(texts.get("issue.code.unfit"), findCodeIssue(catalog, "open.jar").describe(texts));
    }

    @Test
    void check_code_should_keep_the_issues_and_leave_a_mod_with_an_error_as_it_is(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = InstallLayout.of(directory);

        CodeModUtils.writeRuntime(install);
        CodeModUtils.writeMod(install.getModsDirectory().resolve("first.jar"), "same", "", ClosedMod.class);
        CodeModUtils.writeMod(install.getModsDirectory().resolve("second.jar"), "same", "", ClosedMod.class);
        writeMod(install, "folder.jar", MANIFEST.formatted("example", EngineVersion.CURRENT), true);

        ModCatalog scanned = ModCatalog.scan(install, InstallationRecords.NONE, Locale.ENGLISH);
        ModCatalog checked = scanned.checkCode(new ModCodeChecker(install));

        Assertions.assertSame(scanned.findByJarName("first.jar"), checked.findByJarName("first.jar"));
        Assertions.assertEquals(ModStatus.WARNING, Objects.requireNonNull(checked.findByJarName("folder.jar")).getStatus());
        Assertions.assertEquals(1, Objects.requireNonNull(checked.findByJarName("folder.jar")).getIssues().size());
    }

    @Test
    void check_new_jar_should_refuse_closed_code(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = InstallLayout.of(directory.resolve("install"));
        ModCodeChecker checker = new ModCodeChecker(install);
        Path closed = CodeModUtils.writeMod(directory.resolve("closed.jar"), "example", "", ClosedMod.class);
        Path open = CodeModUtils.writeMod(directory.resolve("open.jar"), "example", "", OpenMod.class);

        CodeModUtils.writeRuntime(install);

        ModCatalog catalog = ModCatalog.scan(install, InstallationRecords.NONE, Locale.ENGLISH);

        Assertions.assertInstanceOf(CodeIssue.class, catalog.checkNewJar(closed, null, checker).getIssues().getFirst());
        Assertions.assertEquals(List.of(), catalog.checkNewJar(open, null, checker).getIssues());
    }

    @Test
    void code_issue_should_describe_the_first_problems_only() {
        ValidationResult.Builder problems = new ValidationResult.Builder();

        for (String name : List.of("A", "B", "C", "D", "E")) {
            problems.add(ProblemCode.CODE_REFUSED, name, "Closed.");
        }

        Assertions.assertEquals("code.refused (A): Closed.; code.refused (B): Closed.; code.refused (C): Closed.; 2 more",
                                new CodeIssue(problems.build()).describeDetail());
    }

    /**
     * Finds the only issue of a listed jar, a problem of its code that makes the jar an error.
     */
    private static @NotNull CodeIssue findCodeIssue(@NotNull ModCatalog catalog, @NotNull String jarName) {
        ModEntry entry = catalog.findByJarName(jarName);

        Assertions.assertNotNull(entry, jarName);
        Assertions.assertEquals(ModStatus.ERROR, entry.getStatus(), jarName);
        Assertions.assertEquals(1, entry.getIssues().size(), jarName);

        return Assertions.assertInstanceOf(CodeIssue.class, entry.getIssues().getFirst(), jarName);
    }

    /**
     * Finds the only issue of a listed jar, a requirement issue that makes the jar an error.
     */
    private static @NotNull RequirementIssue findRequirementIssue(@NotNull ModCatalog catalog, @NotNull String jarName) {
        ModEntry entry = catalog.findByJarName(jarName);

        Assertions.assertNotNull(entry, jarName);
        Assertions.assertEquals(ModStatus.ERROR, entry.getStatus(), jarName);
        Assertions.assertEquals(1, entry.getIssues().size(), jarName);

        return Assertions.assertInstanceOf(RequirementIssue.class, entry.getIssues().getFirst(), jarName);
    }

    private static void writeMod(@NotNull InstallLayout install, @NotNull String jarName, @NotNull String manifest, boolean withIcon) throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();

        entries.put(TestJarUtils.MANIFEST_ENTRY, manifest.getBytes(StandardCharsets.UTF_8));

        if (withIcon) {
            entries.put("meta/icon.png", TestJarUtils.PNG_CONTENTS);
        }

        Files.createDirectories(install.getModsDirectory());
        TestJarUtils.write(install.getModsDirectory().resolve(jarName), entries);
    }
}
