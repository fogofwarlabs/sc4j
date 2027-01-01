package org.fogofwarlabs.sc4j.gradle.mod;

import org.gradle.testkit.runner.BuildResult;
import org.gradle.testkit.runner.GradleRunner;
import org.gradle.testkit.runner.TaskOutcome;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * Tests the tasks of the mod plugin that build the mod jar and start the engine, over stubs of it and with the configuration cache: the classes
 * the mod jar must hold, the check of the mod jar before it runs or is installed, and what a run may do.
 */
final class ModCheckTaskTest {
    private static final @NotNull String JAR_TASK = ":jar";
    private static final @NotNull String CHECK_TASK = ":checkMod";
    private static final @NotNull String RUN_TASK = ":run";
    private static final @NotNull String INSTALL_TASK = ":installMod";
    private static final @NotNull String ALLOW_ALL = " --allow all";
    private static final @NotNull String SETTINGS_SCRIPT = """
                                                           rootProject.name = 'test-mod'
                                                           include 'base-mod', 'library'
                                                           """;
    private static final @NotNull String BUILD_SCRIPT = """
                                                        plugins {
                                                            id 'org.fogofwarlabs.sc4j.mod'
                                                        }
                                                        
                                                        allprojects {
                                                            version = '1.0.0'
                                                        
                                                            repositories {
                                                                maven {
                                                                    url = rootProject.file('engine')
                                                                }
                                                            }
                                                        }
                                                        
                                                        sc4jMod {
                                                            install = file('install')
                                                        }
                                                        
                                                        dependencies {
                                                            compileOnly project(':base-mod')
                                                            compileOnly project(':library')
                                                        }
                                                        """;
    private static final @NotNull String BASE_BUILD_SCRIPT = """
                                                             plugins {
                                                                 id 'org.fogofwarlabs.sc4j.mod'
                                                             }
                                                             """;
    private static final @NotNull String LIBRARY_BUILD_SCRIPT = """
                                                                plugins {
                                                                    id 'java-library'
                                                                }
                                                                """;
    private static final @NotNull String TOOLS_MANIFEST = """
                                                          {"format": 1, "id": "test-mod", "entry": "example.Entry",
                                                           "tools": [{"id": "maps", "entry": "example.MapsTool"}, {"id": "report", "entry": "%s"}]}
                                                          """;

    private static void write(@NotNull Path file, @NotNull String text) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, text, StandardCharsets.UTF_8);
    }

    private static void writeMod(@NotNull Path project, @NotNull String modId) throws IOException {
        write(project.resolve("src/main/java/example/Entry.java"), "package example;\n\npublic final class Entry {\n}\n");
        write(project.resolve("src/main/resources/sc4j-mod.json"), "{\"format\": 1, \"id\": \"" + modId + "\", \"entry\": \"example.Entry\"}");
    }

    private static @NotNull String findLine(@NotNull BuildResult result, @NotNull String prefix) {
        return result.getOutput().lines().filter(line -> line.startsWith(prefix)).findFirst()
                     .orElseGet(() -> Assertions.fail("No line starts with " + prefix + "\n" + result.getOutput())).substring(prefix.length());
    }


    private @NotNull Path project;

    private @NotNull GradleRunner createRunner(@NotNull String @NotNull ... arguments) {
        List<String> all = new ArrayList<>(List.of("--configuration-cache"));

        all.addAll(List.of(arguments));

        return GradleRunner.create().withProjectDir(this.project.toFile()).withPluginClasspath().withArguments(all);
    }

    private @NotNull String getRunOptions() {
        return "--mod " + this.project.resolve("build/libs/test-mod.jar") + " --install " + this.project.resolve("install");
    }

    @BeforeEach
    void writeProject(@TempDir @NotNull Path directory) throws IOException {
        Properties engine = new Properties();

        this.project = directory.toRealPath();

        try (InputStream input = ModExtension.class.getResourceAsStream("engine.properties")) {
            Assertions.assertNotNull(input);
            engine.load(input);
        }

        StubEngineScenario.write(this.project.resolve("engine"), engine);

        write(this.project.resolve("settings.gradle"), SETTINGS_SCRIPT);
        write(this.project.resolve("build.gradle"), BUILD_SCRIPT);
        write(this.project.resolve("base-mod/build.gradle"), BASE_BUILD_SCRIPT);
        write(this.project.resolve("library/build.gradle"), LIBRARY_BUILD_SCRIPT);
        writeMod(this.project, "test-mod");
        writeMod(this.project.resolve("base-mod"), "base-mod");
    }

    @Test
    void jar_should_refuse_a_tool_whose_class_is_not_in_the_mod_jar() throws IOException {
        Path manifest = this.project.resolve("src/main/resources/sc4j-mod.json");

        write(this.project.resolve("src/main/java/example/MapsTool.java"), "package example;\n\npublic final class MapsTool {\n}\n");
        write(manifest, TOOLS_MANIFEST.formatted("example.ReportTool"));
        BuildResult missing = this.createRunner(JAR_TASK).buildAndFail();

        write(manifest, TOOLS_MANIFEST.formatted("example.MapsTool"));
        BuildResult complete = this.createRunner(JAR_TASK).build();

        Assertions.assertTrue(missing.getOutput().contains(" lacks the class example.ReportTool of the tool report of sc4j-mod.json."),
                              missing.getOutput());
        Assertions.assertEquals(TaskOutcome.SUCCESS, complete.task(JAR_TASK).getOutcome());
    }

    @Test
    void check_mod_should_get_the_mod_jar_and_the_required_mods_only() throws IOException {
        BuildResult first = this.createRunner(CHECK_TASK).build();
        BuildResult second = this.createRunner(CHECK_TASK).build();

        Assertions.assertEquals(this.project.resolve("build/libs/test-mod.jar") + " " + this.project.resolve("base-mod/build/libs/base-mod.jar"),
                                findLine(first, StubEngineScenario.CHECK_PREFIX));
        Assertions.assertEquals("", Files.readString(this.project.resolve("build/reports/sc4j/mod-check.txt"), StandardCharsets.UTF_8));
        Assertions.assertEquals(TaskOutcome.UP_TO_DATE, second.task(CHECK_TASK).getOutcome());
        Assertions.assertTrue(second.getOutput().contains("Reusing configuration cache."), second.getOutput());
    }

    @Test
    void a_refused_mod_should_neither_run_nor_be_installed() throws IOException {
        write(this.project.resolve("src/main/resources").resolve(StubEngineScenario.REFUSED_ENTRY), "refused");

        for (String task : List.of(RUN_TASK, INSTALL_TASK)) {
            BuildResult result = this.createRunner(task).buildAndFail();

            Assertions.assertEquals(TaskOutcome.FAILED, result.task(CHECK_TASK).getOutcome());
            Assertions.assertNull(result.task(task), result.getOutput());
        }

        Assertions.assertFalse(Files.exists(this.project.resolve("install")));
        Assertions.assertEquals(TaskOutcome.FAILED, this.createRunner(":check").buildAndFail().task(CHECK_TASK).getOutcome());
    }

    @Test
    void install_mod_should_copy_the_checked_jar() {
        BuildResult result = this.createRunner(INSTALL_TASK).build();

        Assertions.assertEquals(TaskOutcome.SUCCESS, result.task(CHECK_TASK).getOutcome());
        Assertions.assertTrue(Files.isRegularFile(this.project.resolve("install/mods/test-mod.jar")));
    }

    @Test
    void run_should_allow_every_permission_unless_its_args_name_what_is_allowed() {
        String options = this.getRunOptions();

        Assertions.assertEquals(options + ALLOW_ALL, findLine(this.createRunner(RUN_TASK).build(), StubEngineScenario.RUN_PREFIX));
        Assertions.assertEquals(options + ALLOW_ALL + " --task simulate -- --allow network",
                                findLine(this.createRunner(RUN_TASK, "--args=--task simulate -- --allow network").build(), StubEngineScenario.RUN_PREFIX));
        Assertions.assertEquals(options + " --allow network -- a",
                                findLine(this.createRunner(RUN_TASK, "--args=--allow network -- a").build(), StubEngineScenario.RUN_PREFIX));
    }

    @Test
    void run_should_allow_nothing_when_the_property_or_the_extension_says_so() throws IOException {
        Assertions.assertEquals(this.getRunOptions(),
                                findLine(this.createRunner(RUN_TASK, "-Psc4j.allowAll=false").build(), StubEngineScenario.RUN_PREFIX));

        write(this.project.resolve("build.gradle"), BUILD_SCRIPT + "\nsc4jMod.allowAll = false\n");

        Assertions.assertEquals(this.getRunOptions(), findLine(this.createRunner(RUN_TASK).build(), StubEngineScenario.RUN_PREFIX));
        Assertions.assertEquals(this.getRunOptions() + " --allow all",
                                findLine(this.createRunner(RUN_TASK, "--args=--allow all").build(), StubEngineScenario.RUN_PREFIX));
    }
}
