package org.fogofwarlabs.sc4j.launcher.launch;

import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.manifest.ModToolEntry;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Tests the command line of a mod tool: the runtime's Java program and launch arguments, the options of the mod's files, the tool's id and
 * arguments, and the program files the install lacks.
 */
final class ToolCommandLineTest {
    private static final @NotNull String LAUNCH_TEXT = """
                                                       -XX:-UsePerfData
                                                       -Djava.io.tmpdir=${APP_HOME}/.cache/tmp
                                                       
                                                       -cp
                                                       ${APP_HOME}/lib/*
                                                       main.Main
                                                       """;
    private static final @NotNull ModToolEntry TOOL = new ModToolEntry("script", null);

    private static @NotNull Path writePrograms(@NotNull InstallLayout install, @NotNull Path javaHome, @NotNull String javaName) throws IOException {
        Path java = javaHome.resolve("bin").resolve(javaName);

        Files.createDirectories(java.getParent());
        Files.writeString(java, "");
        Files.createDirectories(install.getRuntimeDirectory().resolve("lib"));
        Files.createDirectories(install.getRuntimeDirectory().resolve("bin"));
        Files.writeString(install.getRuntimeDirectory().resolve("bin").resolve(RuntimeCommandLine.LAUNCH_FILE), LAUNCH_TEXT);

        return java;
    }

    @Test
    void create_should_start_the_runtime_with_the_files_of_the_mod_and_the_tool(@TempDir @NotNull Path directory) throws IOException {
        Path root = directory.resolve("SC4J Install");
        InstallLayout install = InstallLayout.of(root);
        Path runtime = root.resolve("runtime");
        Path userData = root.resolve("userdata");
        Path jar = root.resolve("mods").resolve("my-mod.jar");
        Path java = writePrograms(install, root.resolve("java"), "java.exe");
        ToolCommandLine commandLine = ToolCommandLine.create(install, "my-mod", jar, TOOL, List.of("check", "my folder"), root.resolve("java"), true);

        Assertions.assertEquals(List.of(java.toString(),
                                        "-XX:-UsePerfData", "-Djava.io.tmpdir=" + runtime + "/.cache/tmp", "-cp", runtime + "/lib/*", "main.Main",
                                        "--install", root.toString(),
                                        "--mod", jar.toString(),
                                        "--settings", userData.resolve("mods").resolve("my-mod").resolve("settings.json").toString(),
                                        "--storage", userData.resolve("mods").resolve("my-mod").toString(),
                                        "--log", userData.resolve("logs").resolve("my-mod").toString(),
                                        "--tool", "script", "--", "check", "my folder"),
                                commandLine.getArguments());
        Assertions.assertNull(commandLine.getMissingProgram());
        Assertions.assertEquals(Path.of(runtime + "/.cache/tmp"), commandLine.getTemporaryDirectory());
    }

    @Test
    void create_should_report_each_missing_program_file(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = InstallLayout.of(directory);
        Path jar = directory.resolve("mods").resolve("my-mod.jar");
        Path javaHome = directory.resolve("java");
        Path java = writePrograms(install, javaHome, "java.exe");
        Path launchFile = install.getRuntimeDirectory().resolve("bin").resolve(RuntimeCommandLine.LAUNCH_FILE);

        Files.delete(launchFile);
        Assertions.assertEquals(launchFile, ToolCommandLine.create(install, "my-mod", jar, TOOL, List.of(), javaHome, true).getMissingProgram());

        Files.delete(java);
        Assertions.assertEquals(java, ToolCommandLine.create(install, "my-mod", jar, TOOL, List.of(), javaHome, true).getMissingProgram());
    }
}
