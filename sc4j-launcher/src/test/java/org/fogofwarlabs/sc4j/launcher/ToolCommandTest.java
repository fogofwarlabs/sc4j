package org.fogofwarlabs.sc4j.launcher;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.install.runtime.InstalledRuntimeProgram;
import org.fogofwarlabs.sc4j.install.runtime.RuntimeCommand;
import org.fogofwarlabs.sc4j.launcher.testmod.ClosedMod;
import org.fogofwarlabs.sc4j.launcher.testmod.CodeModUtils;
import org.fogofwarlabs.sc4j.launcher.testmod.OpenMod;
import org.fogofwarlabs.sc4j.manifest.ModToolEntry;
import org.fogofwarlabs.sc4j.manifest.test.TestJarUtils;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
import org.fogofwarlabs.sc4j.runtime.link.RuntimeArguments;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests the launcher command {@code tool} of {@link ToolCommand}: the tool lists of the mods, the refusal of an unknown mod or tool and of a
 * mod with an error, the options before the mod id, the command of a tool, and a tool run in a Java process of its own with its arguments and
 * exit status.
 */
final class ToolCommandTest {
    private static final @NotNull String MANIFEST = """
                                                    {"format": 1, "id": "%s", "name": {"en": "Example"}, "version": "1.0.0", "engine": "%s",
                                                     "entry": "org.example.ExampleMod", "tools": %s}
                                                    """;
    private static final @NotNull String ECHO_TOOLS = """
                                                      [{"id": "echo", "entry": "org.example.EchoTool", "description": {"en": "Writes its arguments."}},
                                                       {"id": "other", "entry": "org.example.OtherTool"}]
                                                      """;
    private static final @NotNull String LAUNCH_TEXT = """
                                                       -XX:-UsePerfData
                                                       -Djava.io.tmpdir=${APP_HOME}/.cache/tmp
                                                       -cp
                                                       ${APP_HOME}/lib/*
                                                       main.Main
                                                       """;
    private static final int TOOL_STATUS = 7;
    private static final int USAGE_STATUS = 2;
    private static final int FAILURE_STATUS = 1;

    /**
     * Stands in for the runtime in a tool's process: writes the tool id and the tool arguments after the output file and the exit status to
     * the file the first tool argument names, and exits with the status of the second.
     */
    public static final class EchoTool {
        /**
         * Runs the stand-in.
         *
         * @param arguments the runtime options, {@code --}, the output file, the exit status and the arguments to write
         * @throws IOException if the file cannot be written
         */
        public static void main(@NotNull String @NotNull [] arguments) throws IOException {
            List<String> options = List.of(arguments);
            List<String> toolArguments = options.subList(options.indexOf("--") + 1, options.size());
            List<String> lines = new ArrayList<>();

            lines.add(options.get(options.indexOf("--tool") + 1));
            lines.addAll(toolArguments.subList(2, toolArguments.size()));
            Files.write(Path.of(toolArguments.get(0)), lines, StandardCharsets.UTF_8);
            System.exit(Integer.parseInt(toolArguments.get(1)));
        }


        private EchoTool() {
        }
    }

    /**
     * Collects what one command printed.
     */
    private static final class Output {
        private final @NotNull ByteArrayOutputStream output;
        private final @NotNull ByteArrayOutputStream errors;

        /**
         * Creates an {@link Output} instance.
         */
        private Output() {
            this.output = new ByteArrayOutputStream();
            this.errors = new ByteArrayOutputStream();
        }

        private int run(@NotNull InstallLayout install, @NotNull List<@NotNull String> arguments, ToolCommand.@NotNull ToolStarter starter) {
            return ToolCommand.run(install, arguments, new PrintStream(this.output, true, StandardCharsets.UTF_8),
                                   new PrintStream(this.errors, true, StandardCharsets.UTF_8), starter);
        }

        private @NotNull String getOutput() {
            return this.output.toString(StandardCharsets.UTF_8);
        }

        private @NotNull String getErrors() {
            return this.errors.toString(StandardCharsets.UTF_8);
        }
    }

    private static void writeMod(@NotNull InstallLayout install, @NotNull String jarName, @NotNull String modId, @NotNull String engine,
                                 @NotNull String tools) throws IOException {
        Files.createDirectories(install.getModsDirectory());
        TestJarUtils.write(install.getModsDirectory().resolve(jarName),
                           TestJarUtils.createEntries(MANIFEST.formatted(modId, engine, tools), EchoTool.class));
    }

    private static void writeRuntime(@NotNull InstallLayout install) throws IOException {
        Files.createDirectories(install.getRuntimeDirectory().resolve("lib"));
        Files.createDirectories(install.getRuntimeDirectory().resolve("bin"));
        Files.writeString(install.getRuntimeDirectory().resolve("bin").resolve(InstalledRuntimeProgram.LAUNCH_FILE), LAUNCH_TEXT);
    }

    private static int refuseStart(@NotNull RuntimeCommand command) {
        throw Exceptions.newAssertionError("No tool may start.");
    }

    @Test
    void create_command_should_start_the_runtime_with_the_files_of_the_mod_and_the_tool(@TempDir @NotNull Path directory) throws IOException {
        Path root = directory.resolve("SC4J Install");
        InstallLayout install = InstallLayout.of(root);
        Path runtime = root.resolve("runtime");
        Path userData = root.resolve("userdata");
        Path jar = root.resolve("mods").resolve("my-mod.jar");
        Path java = root.resolve("java").resolve("bin").resolve("java.exe");

        writeRuntime(install);

        RuntimeCommand command = ToolCommand.createCommand(install, "my-mod", jar, new ModToolEntry("script", "org.example.ScriptTool", null), List.of(),
                                                           List.of("check", "my folder"), root.resolve("java"), true);

        Assertions.assertEquals(List.of(java.toString(),
                                        "-XX:-UsePerfData", "-Djava.io.tmpdir=" + runtime + "/.cache/tmp", "-cp", runtime + "/lib/*", "main.Main",
                                        "--install", root.toString(),
                                        "--mod", jar.toString(),
                                        "--settings", userData.resolve("mods").resolve("my-mod").resolve("settings.json").toString(),
                                        "--storage", userData.resolve("mods").resolve("my-mod").toString(),
                                        "--log", userData.resolve("logs").resolve("my-mod").toString(),
                                        "--tool", "script", "--", "check", "my folder"),
                                command.toArguments());
        Assertions.assertNull(command.findWorkingDirectory());
        Assertions.assertEquals(Path.of(runtime + "/.cache/tmp"), command.findTemporaryDirectory());
    }

    @Test
    void run_should_pass_the_options_before_the_mod_id_and_no_others(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = InstallLayout.of(directory);
        Output ran = new Output();
        List<RuntimeCommand> started = new ArrayList<>();
        List<String> arguments = List.of("--allow", "read-folder=maps", "example", "echo", "--allow", "all");

        writeMod(install, "example.jar", "example", EngineVersion.CURRENT.toString(), ECHO_TOOLS);
        writeRuntime(install);

        ran.run(install, arguments, command -> {
            started.add(command);

            return 0;
        });

        RuntimeArguments passed = RuntimeArguments.parse(started.getFirst().getArguments().toArray(String[]::new));

        Assertions.assertEquals(List.of(Permission.ofReadFolder(Path.of("maps").toAbsolutePath().toString())), passed.getAllowed());
        Assertions.assertFalse(passed.isEverythingAllowed());
        Assertions.assertEquals(List.of("--allow", "all"), passed.getModArguments());
        Assertions.assertFalse(passed.isStartedByMod());
    }

    @Test
    void run_should_refuse_a_wrong_option_and_a_mod_with_closed_code(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = InstallLayout.of(directory);
        Output wrongOption = new Output();
        Output closed = new Output();

        CodeModUtils.writeRuntime(install);
        CodeModUtils.writeMod(install, "open", OpenMod.class);
        CodeModUtils.writeMod(install, "closed", ClosedMod.class);

        Assertions.assertEquals(USAGE_STATUS,
                                wrongOption.run(install, List.of("--allow", "everything", "open", "run"), ToolCommandTest::refuseStart));
        Assertions.assertTrue(wrongOption.getErrors().contains("everything"), wrongOption.getErrors());
        Assertions.assertEquals(FAILURE_STATUS, closed.run(install, List.of("closed", "run"), ToolCommandTest::refuseStart));
        Assertions.assertTrue(closed.getErrors().contains("code.refused"), closed.getErrors());
    }

    @Test
    void run_should_list_the_tools_of_every_mod_or_of_one(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = InstallLayout.of(directory);
        Output all = new Output();
        Output one = new Output();
        Output none = new Output();

        writeMod(install, "example.jar", "example", EngineVersion.CURRENT.toString(), ECHO_TOOLS);
        writeMod(install, "plain.jar", "plain", EngineVersion.CURRENT.toString(), "[]");

        Assertions.assertEquals(0, all.run(install, List.of(), ToolCommandTest::refuseStart));
        Assertions.assertEquals(0, one.run(install, List.of("example"), ToolCommandTest::refuseStart));
        Assertions.assertEquals(0, none.run(install, List.of("plain"), ToolCommandTest::refuseStart));
        Assertions.assertTrue(all.getOutput().contains("example              echo                 Writes its arguments."), all.getOutput());
        Assertions.assertTrue(all.getOutput().contains("example              other" + System.lineSeparator()), all.getOutput());
        Assertions.assertEquals(one.getOutput(), all.getOutput());
        Assertions.assertEquals("The mod plain has no tools.", none.getOutput().strip());
    }

    @Test
    void run_should_refuse_an_unknown_mod_or_tool_and_a_mod_with_an_error(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = InstallLayout.of(directory);
        Output unknownMod = new Output();
        Output unknownTool = new Output();
        Output broken = new Output();
        Output brokenList = new Output();

        writeMod(install, "example.jar", "example", EngineVersion.CURRENT.toString(), ECHO_TOOLS);
        writeMod(install, "future.jar", "future", "99.0", "[{\"id\": \"echo\"}]");

        Assertions.assertEquals(USAGE_STATUS, unknownMod.run(install, List.of("missing", "echo"), ToolCommandTest::refuseStart));
        Assertions.assertEquals(USAGE_STATUS, unknownTool.run(install, List.of("example", "missing"), ToolCommandTest::refuseStart));
        Assertions.assertEquals(FAILURE_STATUS, broken.run(install, List.of("future", "echo"), ToolCommandTest::refuseStart));
        Assertions.assertEquals(FAILURE_STATUS, brokenList.run(install, List.of("future"), ToolCommandTest::refuseStart));
        Assertions.assertTrue(unknownMod.getErrors().startsWith("No mod missing is installed in "), unknownMod.getErrors());
        Assertions.assertTrue(unknownTool.getErrors().startsWith("The mod example has no tool missing."), unknownTool.getErrors());
        Assertions.assertTrue(unknownTool.getErrors().contains("example              echo"), unknownTool.getErrors());
        Assertions.assertTrue(broken.getErrors().contains("engine.unsupported"), broken.getErrors());
        Assertions.assertEquals(broken.getErrors(), brokenList.getErrors());
    }

    @Test
    void run_should_pass_the_tool_arguments_and_return_the_tool_status(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = InstallLayout.of(directory);
        Output missingRuntime = new Output();
        Output ran = new Output();
        List<RuntimeCommand> started = new ArrayList<>();

        writeMod(install, "example.jar", "example", EngineVersion.CURRENT.toString(), ECHO_TOOLS);

        Assertions.assertEquals(FAILURE_STATUS, missingRuntime.run(install, List.of("example", "echo"), ToolCommandTest::refuseStart));
        Assertions.assertTrue(missingRuntime.getErrors().startsWith("SC4J files are incomplete:"), missingRuntime.getErrors());

        writeRuntime(install);

        Assertions.assertEquals(TOOL_STATUS, ran.run(install, List.of("example", "echo", "check", "--all"), command -> {
            started.add(command);

            return TOOL_STATUS;
        }));

        List<String> arguments = started.getFirst().toArguments();
        int toolIndex = arguments.indexOf("--tool");

        Assertions.assertEquals(1, started.size());
        Assertions.assertEquals(List.of("--tool", "echo", "--", "check", "--all"), arguments.subList(toolIndex, arguments.size()));
        Assertions.assertEquals(install.getModsDirectory().resolve("example.jar").toString(), arguments.get(arguments.indexOf("--mod") + 1));
    }

    @Test
    void start_process_should_run_the_runtime_of_the_tool_and_forward_its_status(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = InstallLayout.of(directory.resolve("install"));
        Path result = directory.resolve("result.txt");
        Output ran = new Output();

        writeRuntime(install);
        Files.writeString(install.getRuntimeDirectory().resolve("bin").resolve(InstalledRuntimeProgram.LAUNCH_FILE),
                          String.join("\n", "-Djava.io.tmpdir=${APP_HOME}/.cache/tmp", "-cp", System.getProperty("java.class.path"),
                                      EchoTool.class.getName()));
        writeMod(install, "example.jar", "example", EngineVersion.CURRENT.toString(), ECHO_TOOLS);

        int status = ran.run(install, List.of("example", "echo", result.toString(), Integer.toString(TOOL_STATUS), "first", "with space"),
                             ToolCommand::startProcess);

        Assertions.assertEquals(TOOL_STATUS, status, ran.getErrors());
        Assertions.assertEquals(List.of("echo", "first", "with space"), Files.readAllLines(result, StandardCharsets.UTF_8));
        Assertions.assertTrue(Files.isDirectory(install.getRuntimeDirectory().resolve(".cache").resolve("tmp")));
    }
}
