package org.fogofwarlabs.sc4j.gradle.mod;

import org.gradle.testkit.runner.BuildResult;
import org.gradle.testkit.runner.GradleRunner;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;

/**
 * Tests the mod plugin on a throwaway mod: the mod id it reads from {@code sc4j-mod.json}, the versions it writes into it, the source
 * manifests it refuses, the mod API every mod compiles against, the script host natives of its tests and runs, the Javadoc of its other
 * source sets and the local Beacon.Link node.
 */
final class ModPluginTest {
    private static final @NotNull String MOD_VERSION = "1.2.0-SNAPSHOT";
    private static final @NotNull String SOURCE_MANIFEST = "src/main/resources/sc4j-mod.json";
    private static final @NotNull String BUILT_MANIFEST = "build/resources/main/sc4j-mod.json";
    private static final @NotNull String SETTINGS_SCRIPT = "rootProject.name = 'test-mod'\n";
    private static final @NotNull String BUILD_SCRIPT = """
                                                        plugins {
                                                            id 'org.fogofwarlabs.sc4j.mod'
                                                        }
                                                        
                                                        version = '%s'
                                                        %s
                                                        tasks.register('printJarName') {
                                                            def jarName = tasks.named('jar', Jar).flatMap { task -> task.archiveFileName }
                                                            doLast {
                                                                println('Mod jar: ' + jarName.get())
                                                            }
                                                        }
                                                        
                                                        tasks.register('printCompileModules') {
                                                            def modules = provider {
                                                                configurations.compileClasspath.allDependencies.collect { dependency ->
                                                                    dependency.name
                                                                }.sort()
                                                            }
                                                            doLast {
                                                                println('Compile modules: ' + modules.get().join(' '))
                                                            }
                                                        }
                                                        
                                                        tasks.register('printBeaconLinkNode') {
                                                            def node = provider { tasks.named('runBeaconLinkNode', JavaExec).get().mainClass.get() }
                                                            def modules = provider {
                                                                configurations.sc4jBeaconLinkNode.allDependencies.collect { dependency ->
                                                                    dependency.group + ':' + dependency.name + ':' + dependency.version
                                                                }
                                                            }
                                                            doLast {
                                                                println('Beacon.Link node: ' + node.get() + ' ' + modules.get().join(' '))
                                                            }
                                                        }
                                                        
                                                        tasks.register('printScriptNatives') {
                                                            def property = 'org.fogofwarlabs.sc4j.wasmtime.librarypath'
                                                            def folders = provider {
                                                                [tasks.named('test', Test).get(), tasks.named('run', JavaExec).get()].collect { task ->
                                                                    task.systemProperties[property] + ' ' +
                                                                    task.dependsOn.any { dependency ->
                                                                        dependency instanceof TaskProvider && dependency.name == 'prepareScriptNatives'
                                                                    }
                                                                }
                                                            }
                                                            doLast {
                                                                println('Script natives: ' + folders.get().join(', '))
                                                            }
                                                        }
                                                        """;
    private static final @NotNull String MOD_ID_BLOCK = """
                                                        
                                                        sc4jMod {
                                                            id = '%s'
                                                        }
                                                        """;
    private static final @NotNull String MOD_SOURCE_SET_BLOCK = """
                                                                
                                                                sourceSets {
                                                                    mod
                                                                }
                                                                
                                                                sc4jMod {
                                                                    sourceSets = [project.sourceSets.mod]
                                                                }
                                                                
                                                                tasks.register('printModJavadoc') {
                                                                    def sources = provider {
                                                                        tasks.named('modJavadoc', Javadoc).get().source.files.collect { file ->
                                                                            file.name
                                                                        }
                                                                    }
                                                                    def checked = provider {
                                                                        tasks.named('check').get().dependsOn.any { dependency ->
                                                                            dependency instanceof TaskProvider && dependency.name == 'modJavadoc'
                                                                        }
                                                                    }
                                                                    def folders = provider {
                                                                        ['modJavadoc', 'javadoc'].collect { name ->
                                                                            project.relativePath(tasks.named(name, Javadoc).get().destinationDir)
                                                                                   .replace(File.separator, '/')
                                                                        }
                                                                    }
                                                                    doLast {
                                                                        println('Mod Javadoc: ' + sources.get().join(' ') + ' ' + checked.get() + ' ' +
                                                                                folders.get().join(' '))
                                                                    }
                                                                }
                                                                """;
    private static final @NotNull String MOD_SOURCE_FILE = "src/mod/java/com/example/ModPart.java";
    private static final @NotNull String NODE_STUB_BLOCK = """
                                                           
                                                           sourceSets {
                                                               nodeStub
                                                           }
                                                           
                                                           tasks.named('runBeaconLinkNode', JavaExec) {
                                                               classpath = sourceSets.nodeStub.runtimeClasspath
                                                               mainClass = 'NodeStub'
                                                           }
                                                           """;
    private static final @NotNull String NODE_STUB_FILE = "src/nodeStub/java/NodeStub.java";
    private static final @NotNull String NODE_STUB_SOURCE = """
                                                            public final class NodeStub {
                                                                public static void main(String[] args) {
                                                                    System.out.println("Node args: " + String.join(" ", args));
                                                                }
                                                            }
                                                            """;
    private static final @NotNull String PRINT_JAR_NAME_TASK = "printJarName";
    private static final @NotNull String PRINT_COMPILE_MODULES_TASK = "printCompileModules";
    private static final @NotNull String PRINT_SCRIPT_NATIVES_TASK = "printScriptNatives";
    private static final @NotNull String PRINT_BEACON_LINK_NODE_TASK = "printBeaconLinkNode";
    private static final @NotNull String PRINT_MOD_JAVADOC_TASK = "printModJavadoc";
    private static final @NotNull String RUN_BEACON_LINK_NODE_TASK = "runBeaconLinkNode";
    private static final @NotNull String PROCESS_RESOURCES_TASK = "processResources";

    private static @NotNull Properties readEngineProperties() throws IOException {
        Properties properties = new Properties();

        try (InputStream input = ModExtension.class.getResourceAsStream("engine.properties")) {
            Assertions.assertNotNull(input);
            properties.load(input);
        }

        return properties;
    }

    private static void writeProject(@NotNull Path project, @NotNull String version, @NotNull String manifest) throws IOException {
        writeProject(project, version, null, manifest);
    }

    private static void writeProject(@NotNull Path project, @NotNull String version, @Nullable String modId, @Nullable String manifest) throws IOException {
        Path manifestFile = project.resolve(SOURCE_MANIFEST);
        String modIdBlock = modId == null ? "" : MOD_ID_BLOCK.formatted(modId);

        Files.createDirectories(manifestFile.getParent());
        Files.writeString(project.resolve("settings.gradle"), SETTINGS_SCRIPT, StandardCharsets.UTF_8);
        Files.writeString(project.resolve("build.gradle"), BUILD_SCRIPT.formatted(version, modIdBlock), StandardCharsets.UTF_8);

        if (manifest == null) {
            Files.deleteIfExists(manifestFile);
        } else {
            Files.writeString(manifestFile, manifest, StandardCharsets.UTF_8);
        }
    }

    private static @NotNull GradleRunner createRunner(@NotNull Path project) {
        return createRunner(project, PROCESS_RESOURCES_TASK);
    }

    private static @NotNull GradleRunner createRunner(@NotNull Path project, @NotNull String @NotNull ... tasks) {
        return GradleRunner.create().withProjectDir(project.toFile()).withPluginClasspath().withArguments(tasks);
    }

    @Test
    void engine_api_version_should_be_the_major_and_minor_version_of_the_engine_version() throws IOException {
        Properties engine = readEngineProperties();
        String[] parts = engine.getProperty("version").split("[.-]");

        Assertions.assertEquals(parts[0] + "." + parts[1], engine.getProperty("engineApi"));
    }

    @Test
    void process_resources_should_write_the_project_version_and_the_engine_api_version_after_the_opening_brace(@TempDir @NotNull Path project) throws IOException {
        String engineApi = readEngineProperties().getProperty("engineApi");

        writeProject(project, MOD_VERSION, "{\n  \"format\": 1,\n  \"id\": \"test-mod\"\n}\n");
        createRunner(project).build();

        Assertions.assertEquals("{\n  \"version\": \"" + MOD_VERSION + "\",\n  \"engine\": \"" + engineApi + "\",\n  \"format\": 1,\n" +
                                "  \"id\": \"test-mod\"\n}\n", Files.readString(project.resolve(BUILT_MANIFEST), StandardCharsets.UTF_8));
    }

    @Test
    void process_resources_should_write_the_versions_into_a_manifest_on_one_line(@TempDir @NotNull Path project) throws IOException {
        String engineApi = readEngineProperties().getProperty("engineApi");

        writeProject(project, MOD_VERSION, "{\"format\": 1, \"id\": \"test-mod\"}");
        createRunner(project).build();

        Assertions.assertEquals("{\"version\": \"" + MOD_VERSION + "\", \"engine\": \"" + engineApi + "\", \"format\": 1, \"id\": \"test-mod\"}",
                                Files.readString(project.resolve(BUILT_MANIFEST), StandardCharsets.UTF_8));
    }

    @Test
    void process_resources_should_refuse_a_source_manifest_with_a_version_or_an_engine(@TempDir @NotNull Path project) throws IOException {
        writeProject(project, MOD_VERSION, "{\n  \"format\": 1,\n  \"id\": \"test-mod\",\n  \"version\": \"1.0.0\"\n}\n");
        BuildResult version = createRunner(project).buildAndFail();

        writeProject(project, MOD_VERSION, "{\n  \"format\": 1,\n  \"id\": \"test-mod\",\n  \"engine\": \"0.1\"\n}\n");
        BuildResult engine = createRunner(project).buildAndFail();

        Assertions.assertTrue(version.getOutput().contains("must not have the field \"version\": the mod plugin writes it."), version.getOutput());
        Assertions.assertTrue(engine.getOutput().contains("must not have the field \"engine\": the mod plugin writes it."), engine.getOutput());
    }

    @Test
    void process_resources_should_refuse_a_source_manifest_without_a_format_the_engine_reads(@TempDir @NotNull Path project) throws IOException {
        Properties engine = readEngineProperties();
        int format = Integer.parseInt(engine.getProperty("manifestFormat"));

        writeProject(project, MOD_VERSION, "{\n  \"id\": \"test-mod\"\n}\n");
        BuildResult missing = createRunner(project).buildAndFail();

        writeProject(project, MOD_VERSION, "{\n  \"format\": " + (format + 1) + ",\n  \"id\": \"test-mod\"\n}\n");
        BuildResult other = createRunner(project).buildAndFail();

        Assertions.assertTrue(missing.getOutput().contains("The manifest sc4j-mod.json has no \"format\": set it to " + format + "."),
                              missing.getOutput());
        Assertions.assertTrue(other.getOutput().contains("The manifest sc4j-mod.json has the format " + (format + 1) + "; SC4J " +
                                                         engine.getProperty("version") + " reads format " + format + "."), other.getOutput());
    }

    @Test
    void process_resources_should_refuse_a_mod_project_without_a_version(@TempDir @NotNull Path project) throws IOException {
        writeProject(project, "unspecified", "{\n  \"format\": 1,\n  \"id\": \"test-mod\"\n}\n");
        BuildResult result = createRunner(project).buildAndFail();

        Assertions.assertTrue(result.getOutput().contains("The mod project test-mod has no version"), result.getOutput());
    }

    @Test
    void jar_should_be_named_after_the_id_of_the_source_manifest(@TempDir @NotNull Path project) throws IOException {
        writeProject(project, MOD_VERSION, null, "{\n  \"format\": 1,\n  \"id\": \"other-mod\"\n}\n");
        BuildResult result = createRunner(project, PRINT_JAR_NAME_TASK).build();

        Assertions.assertTrue(result.getOutput().contains("Mod jar: other-mod.jar"), result.getOutput());
    }

    @Test
    void mod_id_should_be_refused_when_it_is_not_the_id_of_the_manifest(@TempDir @NotNull Path project) throws IOException {
        String manifest = "{\n  \"format\": 1,\n  \"id\": \"test-mod\"\n}\n";

        writeProject(project, MOD_VERSION, "test-mod", manifest);
        BuildResult same = createRunner(project, PRINT_JAR_NAME_TASK, PROCESS_RESOURCES_TASK).build();

        writeProject(project, MOD_VERSION, "other-mod", manifest);
        BuildResult other = createRunner(project, PROCESS_RESOURCES_TASK).buildAndFail();

        Assertions.assertTrue(same.getOutput().contains("Mod jar: test-mod.jar"), same.getOutput());
        Assertions.assertTrue(other.getOutput().contains("The manifest sc4j-mod.json has the id test-mod but sc4jMod.id is other-mod."),
                              other.getOutput());
    }

    @Test
    void a_mod_without_a_manifest_or_a_manifest_id_should_fail_the_build(@TempDir @NotNull Path project) throws IOException {
        String manifestWithoutId = "{\n  \"format\": 1\n}\n";

        writeProject(project, MOD_VERSION, null, null);
        BuildResult missing = createRunner(project, PRINT_JAR_NAME_TASK).buildAndFail();

        writeProject(project, MOD_VERSION, null, manifestWithoutId);
        BuildResult withoutId = createRunner(project, PRINT_JAR_NAME_TASK).buildAndFail();

        writeProject(project, MOD_VERSION, "test-mod", manifestWithoutId);
        BuildResult withoutIdButModId = createRunner(project, PROCESS_RESOURCES_TASK).buildAndFail();

        Assertions.assertTrue(missing.getOutput().contains("The mod project test-mod has no manifest sc4j-mod.json in its resources."),
                              missing.getOutput());
        Assertions.assertTrue(withoutId.getOutput().contains("sc4j-mod.json has no \"id\"."), withoutId.getOutput());
        Assertions.assertTrue(withoutIdButModId.getOutput().contains("The manifest sc4j-mod.json has no \"id\"."), withoutIdButModId.getOutput());
    }

    @Test
    void every_mod_should_compile_against_the_mod_api(@TempDir @NotNull Path project) throws IOException {
        List<String> modApi = Arrays.stream(readEngineProperties().getProperty("modApi").split(",")).sorted().toList();
        BuildResult result;

        writeProject(project, MOD_VERSION, "{\n  \"format\": 1,\n  \"id\": \"test-mod\"\n}\n");
        result = createRunner(project, PRINT_COMPILE_MODULES_TASK).build();

        Assertions.assertTrue(modApi.contains("sc4j-engine"), modApi.toString());
        Assertions.assertTrue(result.getOutput().contains("Compile modules: " + String.join(" ", modApi)), result.getOutput());
    }

    @Test
    void run_and_test_should_load_the_script_host_natives_that_prepare_script_natives_stages(@TempDir @NotNull Path project) throws IOException {
        BuildResult result;

        writeProject(project, MOD_VERSION, "{\n  \"format\": 1,\n  \"id\": \"test-mod\"\n}\n");
        result = createRunner(project, PRINT_SCRIPT_NATIVES_TASK).build();

        String folder = project.toRealPath().resolve("build/sc4j-run/script-natives").toString();

        Assertions.assertTrue(result.getOutput().contains("Script natives: " + folder + " true, " + folder + " true"), result.getOutput());
    }

    @Test
    void a_mod_source_set_other_than_main_should_get_a_javadoc_task_that_check_runs(@TempDir @NotNull Path project) throws IOException {
        Path sourceFile = project.resolve(MOD_SOURCE_FILE);
        BuildResult result;

        writeProject(project, MOD_VERSION, "{\n  \"format\": 1,\n  \"id\": \"test-mod\"\n}\n");
        Files.writeString(project.resolve("build.gradle"), MOD_SOURCE_SET_BLOCK, StandardCharsets.UTF_8, StandardOpenOption.APPEND);
        Files.createDirectories(sourceFile.getParent());
        Files.writeString(sourceFile, "package com.example;\n\n/** A part of the mod. */\npublic final class ModPart {\n}\n", StandardCharsets.UTF_8);
        result = createRunner(project, PRINT_MOD_JAVADOC_TASK).build();

        Assertions.assertTrue(result.getOutput().contains("Mod Javadoc: ModPart.java true build/docs/modJavadoc build/docs/javadoc"),
                              result.getOutput());
    }

    @Test
    void run_beacon_link_node_should_run_the_node_of_the_plugin_engine_version(@TempDir @NotNull Path project) throws IOException {
        Properties engine = readEngineProperties();
        BuildResult result;

        writeProject(project, MOD_VERSION, "{\n  \"format\": 1,\n  \"id\": \"test-mod\"\n}\n");
        result = createRunner(project, PRINT_BEACON_LINK_NODE_TASK).build();

        Assertions.assertTrue(result.getOutput().contains("Beacon.Link node: org.fogofwarlabs.sc4j.beaconlink.node.NodeMain " +
                                                          engine.getProperty("group") + ":sc4j-beaconlink-node:" + engine.getProperty("version")),
                              result.getOutput());
    }

    @Test
    void run_beacon_link_node_should_pass_the_default_state_and_bind_unless_its_args_name_them(@TempDir @NotNull Path project) throws IOException {
        Path stubFile = project.resolve(NODE_STUB_FILE);
        String state;
        BuildResult defaults;
        BuildResult bind;

        writeProject(project, MOD_VERSION, "{\n  \"format\": 1,\n  \"id\": \"test-mod\"\n}\n");
        Files.writeString(project.resolve("build.gradle"), NODE_STUB_BLOCK, StandardCharsets.UTF_8, StandardOpenOption.APPEND);
        Files.createDirectories(stubFile.getParent());
        Files.writeString(stubFile, NODE_STUB_SOURCE, StandardCharsets.UTF_8);
        state    = project.toRealPath().resolve("build").resolve("sc4j-run").resolve("beaconlink-node").toString();
        defaults = createRunner(project, RUN_BEACON_LINK_NODE_TASK).build();
        bind     = createRunner(project, RUN_BEACON_LINK_NODE_TASK, "--args=--bind 127.0.0.1:9000").build();

        Assertions.assertTrue(defaults.getOutput().contains("Node args: --state " + state + " --bind 127.0.0.1:7455"), defaults.getOutput());
        Assertions.assertTrue(bind.getOutput().contains("Node args: --state " + state + " --bind 127.0.0.1:9000"), bind.getOutput());
        Assertions.assertFalse(bind.getOutput().contains("127.0.0.1:7455"), bind.getOutput());
    }
}
