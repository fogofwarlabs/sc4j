package org.fogofwarlabs.sc4j.install.runtime;

import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Tests the arguments of the installed and class path runtime programs and the program files they lack.
 */
final class RuntimeProgramTest {
    private static final @NotNull String LAUNCH_TEXT = """
                                                       -XX:-UsePerfData
                                                       -Djava.io.tmpdir=${APP_HOME}/.cache/tmp
                                                       
                                                       -cp
                                                       ${APP_HOME}/lib/*
                                                       main.Main
                                                       """;

    private static @NotNull Path writePrograms(@NotNull InstallLayout install, @NotNull Path javaHome, @NotNull String javaName) throws IOException {
        Path java = javaHome.resolve("bin").resolve(javaName);

        Files.createDirectories(java.getParent());
        Files.writeString(java, "");
        Files.createDirectories(install.getRuntimeDirectory().resolve("lib"));
        Files.createDirectories(install.getRuntimeDirectory().resolve("bin"));
        Files.writeString(install.getRuntimeDirectory().resolve("bin").resolve(InstalledRuntimeProgram.LAUNCH_FILE), LAUNCH_TEXT);

        return java;
    }

    @Test
    void installed_program_puts_the_command_options_before_the_launch_file_arguments(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = InstallLayout.of(directory.resolve("SC4J Install"));
        Path runtime = install.getRuntimeDirectory();
        Path java = writePrograms(install, directory.resolve("java"), "java.exe");
        InstalledRuntimeProgram program = InstalledRuntimeProgram.create(install, directory.resolve("java"), true);

        Assertions.assertEquals(List.of(java.toString(), "-Dexample=1",
                                        "-XX:-UsePerfData", "-Djava.io.tmpdir=" + runtime + "/.cache/tmp", "-cp", runtime + "/lib/*", "main.Main"),
                                program.createArguments(List.of("-Dexample=1")));
        Assertions.assertEquals(java, program.getJavaProgram());
        Assertions.assertNull(program.findMissingFile());
    }

    @Test
    void installed_program_uses_the_unix_java_program_outside_windows(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = InstallLayout.of(directory);
        Path java = writePrograms(install, directory.resolve("jdk"), "java");
        InstalledRuntimeProgram program = InstalledRuntimeProgram.create(install, directory.resolve("jdk"), false);

        Assertions.assertEquals(java, program.getJavaProgram());
        Assertions.assertNull(program.findMissingFile());
    }

    @Test
    void installed_program_reports_each_missing_program_file(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = InstallLayout.of(directory);
        Path javaHome = directory.resolve("java");
        Path java = writePrograms(install, javaHome, "java.exe");
        Path launchFile = install.getRuntimeScript(InstalledRuntimeProgram.LAUNCH_FILE);
        Path libraries = install.getRuntimeDirectory().resolve("lib");

        Files.delete(libraries);
        Assertions.assertEquals(libraries, InstalledRuntimeProgram.create(install, javaHome, true).findMissingFile());

        Files.delete(launchFile);
        Assertions.assertEquals(launchFile, InstalledRuntimeProgram.create(install, javaHome, true).findMissingFile());
        Assertions.assertEquals(List.of(java.toString()), InstalledRuntimeProgram.create(install, javaHome, true).createArguments(List.of()));

        Files.delete(java);
        Assertions.assertEquals(java, InstalledRuntimeProgram.create(install, javaHome, true).findMissingFile());
    }

    @Test
    void classpath_program_puts_the_command_options_before_its_own_and_the_class_path(@TempDir @NotNull Path directory) throws IOException {
        Path java = directory.resolve("jdk").resolve("bin").resolve("java");
        Path classes = Files.createDirectories(directory.resolve("classes"));
        Path jar = directory.resolve("library.jar");
        ClasspathRuntimeProgram program = ClasspathRuntimeProgram.create(directory.resolve("jdk"), false, List.of("-Dlibrary.path=natives"),
                                                                         List.of(classes, jar), "main.Main");

        Assertions.assertEquals(List.of(java.toString(), "-Dexample=1", "-Dlibrary.path=natives",
                                        "-cp", classes + File.pathSeparator + jar, "main.Main"),
                                program.createArguments(List.of("-Dexample=1")));
        Assertions.assertEquals(java, program.findMissingFile());

        Files.createDirectories(java.getParent());
        Files.writeString(java, "");
        Assertions.assertEquals(jar, program.findMissingFile());

        Files.writeString(jar, "");
        Assertions.assertNull(program.findMissingFile());
    }
}
