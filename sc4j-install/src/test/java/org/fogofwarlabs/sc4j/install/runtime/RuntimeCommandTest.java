package org.fogofwarlabs.sc4j.install.runtime;

import org.fogofwarlabs.sc4j.base.system.OperatingSystemUtils;
import org.fogofwarlabs.sc4j.base.work.DirectWorkService;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Tests the command of a runtime: its full command line, its temporary folder, its description and a process started with it.
 */
final class RuntimeCommandTest {
    private static final @NotNull String VARIABLE_NAME = "SC4J_RUNTIME_COMMAND_TEST";

    /**
     * The program the process test starts: prints its arguments, an environment variable and its working folder, one per line.
     */
    static final class EchoProgram {
        public static void main(@NotNull String @NotNull [] arguments) {
            for (String argument : arguments) {
                System.out.println(argument);
            }

            System.out.println(System.getenv(VARIABLE_NAME));
            System.out.println(Path.of("").toAbsolutePath());
            System.exit(arguments.length);
        }
    }

    /**
     * Collects the output and the exit status of a process.
     */
    private static final class RecordingListener implements RuntimeListener {
        private final @NotNull List<@NotNull String> lines;
        private int status;

        private RecordingListener() {
            this.lines  = new ArrayList<>();
            this.status = Integer.MIN_VALUE;
        }

        @Override
        public void onOutput(@NotNull String line) {
            this.lines.add(line);
        }

        @Override
        public void onExit(int status) {
            this.status = status;
        }
    }

    private static @NotNull ClasspathRuntimeProgram createCurrentProgram() {
        List<Path> classPath = new ArrayList<>();

        for (String entry : System.getProperty("java.class.path").split(File.pathSeparator)) {
            classPath.add(Path.of(entry));
        }

        return ClasspathRuntimeProgram.create(RuntimeProgram.getCurrentJavaHome(), OperatingSystemUtils.isCurrentSystemWindows(), List.of(),
                                              classPath, EchoProgram.class.getName());
    }

    @Test
    void to_arguments_should_follow_the_program_arguments_with_the_runtime_arguments(@TempDir @NotNull Path directory) {
        ClasspathRuntimeProgram program = ClasspathRuntimeProgram.create(directory, false, List.of(), List.of(directory), "main.Main");
        RuntimeCommand command = new RuntimeCommand.Builder(program).addJvmOption("-Djava.io.tmpdir=" + directory.resolve("tmp"))
                                                                    .addArguments(List.of("--mod", "my mod.jar"))
                                                                    .putEnvironment(VARIABLE_NAME, "secret")
                                                                    .setWorkingDirectory(directory)
                                                                    .build();
        Path java = RuntimeProgram.getJavaProgram(directory, false);

        Assertions.assertEquals(List.of(java.toString(), "-Djava.io.tmpdir=" + directory.resolve("tmp"), "-cp", directory.toString(), "main.Main",
                                        "--mod", "my mod.jar"),
                                command.toArguments());
        Assertions.assertEquals(directory.resolve("tmp"), command.findTemporaryDirectory());
        Assertions.assertEquals(Map.of(VARIABLE_NAME, "secret"), command.getEnvironment());
        Assertions.assertEquals(directory, command.findWorkingDirectory());
        Assertions.assertTrue(command.describe().endsWith(" main.Main --mod \"my mod.jar\""), command.describe());
        Assertions.assertFalse(command.describe().contains("secret"), "the environment stays off the description");
    }

    @Test
    void find_temporary_directory_should_return_null_without_the_option(@TempDir @NotNull Path directory) {
        ClasspathRuntimeProgram program = ClasspathRuntimeProgram.create(directory, false, List.of(), List.of(), "main.Main");

        Assertions.assertNull(new RuntimeCommand.Builder(program).build().findTemporaryDirectory());
    }

    @Test
    void runtime_process_passes_every_output_line_and_the_exit_status(@TempDir @NotNull Path directory) throws IOException {
        Path temporaryDirectory = directory.resolve("cache").resolve("tmp");
        RuntimeCommand command = new RuntimeCommand.Builder(createCurrentProgram()).addJvmOption("-Djava.io.tmpdir=" + temporaryDirectory)
                                                                                   .addArguments(List.of("first", "second line"))
                                                                                   .putEnvironment(VARIABLE_NAME, "value")
                                                                                   .setWorkingDirectory(directory)
                                                                                   .build();
        RecordingListener listener = new RecordingListener();

        // The direct work service reads the output on this thread, so the start returns after the process ended.
        try (DirectWorkService work = new DirectWorkService()) {
            RuntimeProcess.start(command, work.getRoot(), listener);
        }

        Assertions.assertEquals(List.of("first", "second line", "value"), listener.lines.subList(0, 3));
        Assertions.assertEquals(directory.toRealPath(), Path.of(listener.lines.get(3)).toRealPath());
        Assertions.assertEquals(4, listener.lines.size());
        Assertions.assertEquals(2, listener.status);
        Assertions.assertTrue(Files.isDirectory(temporaryDirectory));
    }
}
