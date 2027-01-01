package org.fogofwarlabs.sc4j.runtime;

import org.fogofwarlabs.sc4j.install.runtime.RuntimeProgram;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests the program arguments of a process that a Java program starts on Windows. No ANSI code page other than UTF-8 has all characters of the
 * arguments.
 */
@EnabledOnOs(OS.WINDOWS)
final class ProgramArgumentUtilsTest {
    private static final @NotNull String KOREAN = "\uc9c0\ub3c4";
    private static final @NotNull String HINDI = "\u0928\u0915";
    /**
     * A folder whose name matches a wildcard of two characters.
     */
    private static final @NotNull String MATCHING_FOLDER = "xy";

    /**
     * The program that the test starts: prints each restored argument on a line in UTF-8.
     */
    static final class ArgumentProgram {
        public static void main(@NotNull String @NotNull [] arguments) {
            PrintStream output = new PrintStream(new FileOutputStream(FileDescriptor.out), true, StandardCharsets.UTF_8);

            for (String argument : ProgramArgumentUtils.restore(ArgumentProgram.class, arguments)) {
                output.println(argument);
            }
        }
    }

    private static @NotNull List<@NotNull String> runProgram(@NotNull Path directory, @NotNull List<@NotNull String> arguments) throws IOException {
        List<String> command = new ArrayList<>(List.of(RuntimeProgram.getCurrentJavaProgram().toString(), "--enable-native-access=ALL-UNNAMED", "-cp",
                                                       System.getProperty("java.class.path"), ArgumentProgram.class.getName()));

        command.addAll(arguments);

        Process process = new ProcessBuilder(command).directory(directory.toFile()).redirectError(ProcessBuilder.Redirect.INHERIT).start();

        return new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).lines().toList();
    }

    @Test
    void restore_should_return_characters_outside_the_code_page(@TempDir @NotNull Path directory) throws IOException {
        List<String> arguments = List.of("--name", KOREAN, "--mod", "C:\\maps folder\\" + HINDI + ".jar");

        Files.createDirectory(directory.resolve(MATCHING_FOLDER));

        Assertions.assertEquals(arguments, runProgram(directory, arguments));
    }

    @Test
    void restore_should_keep_the_expanded_wildcards_of_other_arguments(@TempDir @NotNull Path directory) throws IOException {
        Files.createDirectory(directory.resolve(MATCHING_FOLDER));

        Assertions.assertEquals(List.of("--name", MATCHING_FOLDER), runProgram(directory, List.of("--name", "x*")));
    }
}
