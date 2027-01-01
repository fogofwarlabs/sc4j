package org.fogofwarlabs.sc4j.check;

import org.fogofwarlabs.sc4j.manifest.test.TestJarUtils;
import org.fogofwarlabs.sc4j.manifest.test.TestSourceUtils;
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
import java.util.Map;

/**
 * Tests the command line of the mod check: the exit code, the report and the messages of a mod that passes, one that does not and wrong
 * arguments.
 */
final class ModCheckMainTest {
    private static final int SUCCESS_EXIT = 0;
    private static final int FAILURE_EXIT = 1;
    private static final int USAGE_EXIT = 2;

    private static int run(@NotNull ByteArrayOutputStream errors, @NotNull Object @NotNull ... arguments) {
        String[] texts = new String[arguments.length];

        for (int index = 0; index < arguments.length; index++) {
            texts[index] = arguments[index].toString();
        }

        try (PrintStream stream = new PrintStream(errors, true, StandardCharsets.UTF_8)) {
            return ModCheckMain.run(texts, stream);
        }
    }

    private static @NotNull Path writeMod(@NotNull Path directory, @NotNull String className, @NotNull String source,
                                          @NotNull Path @NotNull ... required) throws IOException {
        Path jar = Files.createDirectories(directory).resolve(className + ".jar");

        TestJarUtils.write(jar, TestSourceUtils.compile(directory.resolve(className), Map.of(className, source), required));

        return jar;
    }

    @Test
    void run_should_write_the_report_and_tell_whether_the_mod_passes(@TempDir @NotNull Path directory) throws IOException {
        String classPath = System.getProperty("java.class.path");
        Path report = directory.resolve("reports").resolve("mod-check.txt");
        Path required = writeMod(directory, "Below", "public class Below { public static int count() { return 1; } }");
        Path good = writeMod(directory, "Good", "public class Good { int count = Below.count(); }", required);
        Path bad = writeMod(directory, "Bad", "public class Bad { Object file = new java.io.File(\"x\"); }");
        ByteArrayOutputStream errors = new ByteArrayOutputStream();

        Assertions.assertEquals(SUCCESS_EXIT, run(errors, classPath, report, good, required));
        Assertions.assertEquals("", Files.readString(report));
        Assertions.assertEquals("", errors.toString(StandardCharsets.UTF_8));

        Assertions.assertEquals(FAILURE_EXIT, run(errors, classPath, report, bad));
        Assertions.assertEquals("code.refused (java.io.File): Use LocalFile. In: Bad", Files.readString(report));
        Assertions.assertEquals(Files.readString(report), errors.toString(StandardCharsets.UTF_8).strip());
    }

    @Test
    void run_should_fail_for_missing_arguments_and_files(@TempDir @NotNull Path directory) {
        ByteArrayOutputStream errors = new ByteArrayOutputStream();

        Assertions.assertEquals(USAGE_EXIT, run(errors, "engine.jar", "report.txt"));
        Assertions.assertEquals(FAILURE_EXIT, run(errors, "engine.jar", directory.resolve("report.txt"), directory.resolve("missing.jar")));
        Assertions.assertTrue(errors.toString(StandardCharsets.UTF_8).contains("missing.jar"));
        Assertions.assertFalse(Files.exists(directory.resolve("report.txt")));
    }
}
